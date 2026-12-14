const fs = require('node:fs/promises')
const path = require('node:path')
const { randomUUID } = require('node:crypto')
const { execFile } = require('node:child_process')
const { promisify } = require('node:util')

const root = path.resolve(__dirname, '..')
const frontend = path.join(root, 'Frontend')
const cypress = require(path.join(frontend, 'node_modules/cypress'))
const runId = randomUUID()
const python = process.env.TECHSTORE_PYTHON || 'python'
const manager = path.join(__dirname, 'gerenciar-fixtures-principal.py')
const work = path.join(root, '.codex-tmp/testes-principal', runId)
const output = path.join(root, 'outputs/revisao-drs-principal-20261202', runId)
const index = process.argv.indexOf('--spec')
const spec = index >= 0 ? process.argv[index + 1] : undefined

async function manage(mode) {
  const { stdout } = await promisify(execFile)(python, [manager, mode, '--run-id', runId], {
    cwd: root, timeout: 150000, windowsHide: true, env: { ...process.env, PYTHONIOENCODING: 'utf-8' }, maxBuffer: 5 * 1024 * 1024,
  })
  return JSON.parse(stdout.trim())
}

async function main() {
  await fs.mkdir(output, { recursive: true })
  await fs.mkdir(work, { recursive: true })
  await fs.writeFile(path.join(work, 'extras.json'), JSON.stringify({ clientes: [], produtos: [], categorias: [], fornecedores: [], execucoesAnalise: [] }))
  const environments = []
  for (const url of ['http://127.0.0.1:8080/actuator/info', 'http://localhost:5173/actuator/info']) {
    const deadline = Date.now() + 90000
    let info
    while (!info) {
      try {
        const response = await fetch(url, { signal: AbortSignal.timeout(3000) })
        if (!response.ok) throw new Error('HTTP ' + response.status)
        info = await response.json()
      } catch (error) {
        if (Date.now() >= deadline) throw error
        await new Promise(resolve => setTimeout(resolve, 1000))
      }
    }
    if (info.app?.schema !== 'public' || info.app?.ambiente !== 'local')
      throw new Error('A instância normal não confirmou public/local: ' + url)
    environments.push({ url, app: info.app })
  }
  const baseline = await manage('snapshot')
  console.log('Execução no schema public: ' + runId)
  await fs.writeFile(path.join(output, 'ambiente.json'), JSON.stringify({ runId, environments, baseline }, null, 2))
  process.env.TECHSTORE_TEST_RUN_ID = runId
  process.chdir(frontend)
  let summary
  try {
    const result = await cypress.run({
      project: frontend, configFile: path.join(frontend, 'cypress.principal.config.ts'), browser: 'edge',
      headed: process.argv.includes('--headed'), ...(spec ? { spec } : {}),
      config: { video: false, trashAssetsBeforeRuns: false, screenshotsFolder: path.join(frontend, 'cypress/screenshots/principal', runId) },
    })
    summary = 'totalTests' in result ? {
      runId, schema: 'public', ambiente: 'local', data: new Date().toISOString(), testes: result.totalTests,
      aprovados: result.totalPassed, falhas: result.totalFailed, pendentes: result.totalPending + result.totalSkipped,
      specs: result.runs.map(run => ({ arquivo: run.spec.relative.replaceAll('\\', '/'), testes: run.stats.tests,
        aprovados: run.stats.passes, falhas: run.stats.failures,
        pendentes: run.tests.filter(test => !['passed', 'failed'].includes(test.state)).length,
        duracaoMs: run.stats.duration, resultados: run.tests.map(test => ({ nome: test.title.join(' / '), estado: test.state, erro: test.displayError || null })) })),
    } : { runId, schema: 'public', falhas: 1, erro: result.message }
    await fs.writeFile(path.join(output, 'cypress.json'), JSON.stringify(summary, null, 2))
  } finally {
    process.chdir(root)
    const integrity = await manage('inspect')
    await fs.writeFile(path.join(output, 'integridade-antes-limpeza.json'), JSON.stringify(integrity, null, 2))
    const cleanup = await manage('cleanup')
    await fs.writeFile(path.join(output, 'limpeza.json'), JSON.stringify(cleanup, null, 2))
  }
  console.log(JSON.stringify({ output, testes: summary.testes, aprovados: summary.aprovados, falhas: summary.falhas, pendentes: summary.pendentes }))
  process.exitCode = summary.falhas || summary.pendentes ? 1 : 0
}

main().catch(async error => {
  console.error(error)
  await fs.mkdir(output, { recursive: true })
  await fs.writeFile(path.join(output, 'erro.json'), JSON.stringify({ runId, erro: error.message, detalhe: error.stderr }, null, 2))
  process.exitCode = 1
})
