import { defineConfig } from 'cypress'
import { execFile } from 'node:child_process'
import { resolve } from 'node:path'
import { promisify } from 'node:util'
import { randomUUID } from 'node:crypto'
import { mkdir, writeFile, readFile } from 'node:fs/promises'

export function criarCypressConfig(principal = false, pacote = false) {
  const schema = principal || pacote ? 'public' : 'techstore_e2e'
  const apiBase = principal || pacote ? 'http://127.0.0.1:8080/api' : 'http://127.0.0.1:8081/api'
  const runId = principal ? process.env.TECHSTORE_TEST_RUN_ID ?? '' : ''
  if (principal && !/^[0-9a-f-]{36}$/.test(runId)) throw new Error('Execute os testes principais pelo script test:e2e:principal, que registra a execução e os dados próprios.')
  const fixtureArgs = principal ? ['-ExecucaoId', runId] : []
  return defineConfig({
  e2e: {
    baseUrl: principal ? 'http://localhost:5173' : 'http://localhost:5174',
    specPattern: 'cypress/e2e/**/*.cy.ts',
    supportFile: 'cypress/support/e2e.ts',
    setupNodeEvents(on, config) {
      const temposAnalise: { url: string; duracaoMs: number }[] = []
      on('task', {
        async prepararChat() {
          const python = process.env.TECHSTORE_PYTHON ?? 'python'
          const { stdout } = await promisify(execFile)(python, [resolve(config.projectRoot, '../scripts/preparar-chat.py'),
            '--api', apiBase, '--schema', schema, ...(principal ? ['--execucao-id', runId] : []), '--saida', resolve(config.projectRoot, '../.codex-tmp/chat/base-' + (runId || 'e2e') + '.json')],
          { timeout: 90000, windowsHide: true, env: { ...process.env, PYTHONIOENCODING: 'utf-8' } })
          const base = JSON.parse(stdout.trim()) as { clientes: { id: string }[] }
          const cliente = base.clientes[0]?.id
          if (!cliente) throw new Error('A preparação não retornou um cliente para o chatbot.')
          const statusResponse = await fetch(`${apiBase}/clientes/${cliente}/chat/status`, {
            headers: { 'X-Perfil': cliente }, signal: AbortSignal.timeout(15000),
          })
          if (!statusResponse.ok) throw new Error('Não foi possível consultar o modelo de IA do backend de testes.')
          const status = await statusResponse.json() as { disponivel: boolean; modelo: string }
          if (!status.disponivel) throw new Error('O modelo configurado no backend não está instalado no Ollama.')
          // RNF0044 (IA) — Pré-carrega o modelo.
          const ollama = (process.env.OLLAMA_URL ?? 'http://127.0.0.1:11434').replace(/\/$/, '')
          const carregamento = await fetch(ollama + '/api/generate', {
            method: 'POST', headers: { 'Content-Type': 'application/json' }, signal: AbortSignal.timeout(150000),
            body: JSON.stringify({ model: status.modelo, stream: false, keep_alive: '15m' }),
          })
          const resultado: unknown = carregamento.ok ? await carregamento.json() : null
          if (!resultado || typeof resultado !== 'object' || !('done' in resultado) || resultado.done !== true)
            throw new Error('O Ollama não concluiu o carregamento do modelo para a demonstração.')
          return base
        },
        registrarTempoAnalise(value: { url: string; duracaoMs: number }) {
          if (!Number.isFinite(value.duracaoMs) || value.duracaoMs < 0) throw new Error('Medição de análise inválida.')
          temposAnalise.push(value)
          return null
        },
        async prepararAnalise() {
          const executionId = randomUUID()
          if (principal) {
            const manifestPath = resolve(config.projectRoot, '../.codex-tmp/testes-principal', runId, 'extras.json')
            const extras = JSON.parse(await readFile(manifestPath, 'utf-8')) as Record<string, string[]>
            extras.execucoesAnalise.push(executionId)
            await writeFile(manifestPath, JSON.stringify(extras))
          }
          try {
            if (!config.baseUrl) throw new Error('Configure baseUrl como http://localhost:5174 para os testes de análise.')
            // Executa o script no Windows PowerShell.
            const powershell = process.platform === 'win32'
              ? resolve(process.env.SystemRoot ?? 'C:/Windows', 'System32/WindowsPowerShell/v1.0/powershell.exe') : 'pwsh'
            const { stdout } = await promisify(execFile)(powershell, ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-File', resolve(config.projectRoot, '../scripts/preparar-analise-vendas.ps1'),
              '-ApiBase', apiBase, '-BancoSchema', schema, '-ExecucaoId', executionId, '-FrontendBase', config.baseUrl], { timeout: 60000, windowsHide: true })
            const base = JSON.parse(stdout.trim())
            if (!base.clienteId || base.categorias?.length !== 5 || !base.pendente?.id || !base.pendente.mes || base.novosPedidos !== 71)
              throw new Error('A preparação não retornou os 71 pedidos, cinco categorias disponíveis e o pedido pendente esperados.')
            if (principal) {
              const manifestPath = resolve(config.projectRoot, '../.codex-tmp/testes-principal', runId, 'extras.json')
              const extras = JSON.parse(await readFile(manifestPath, 'utf-8')) as Record<string, string[]>
              extras.clientes.push(base.clienteId)
              extras.produtos.push(...base.produtos)
              extras.fornecedores.push(...base.fornecedores)
              extras.categorias.push(...base.categorias.map((c: { id: string }) => c.id))
              await writeFile(manifestPath, JSON.stringify(extras))
            }
            return base
          } catch (cause) {
            const error = cause as Error & { code?: string; killed?: boolean; stderr?: string }
            const detail = error.code === 'ENOENT' ? 'Executável do PowerShell não encontrado no sistema.'
              : error.killed ? 'A preparação excedeu 60 segundos; verifique a API e o PostgreSQL.'
                : error.stderr?.trim() || error.message
            throw new Error('Não foi possível preparar a análise. ' + detail, { cause })
          }
        },
        async condicionarVenda({ clienteId, operacao, valor, referenciaId }: { clienteId: string; operacao: 'prazo' | 'estoque' | 'cupom' | 'pagamento'; valor: number; referenciaId?: string }) {
          const { stdout } = await promisify(execFile)('pwsh.exe', ['-NoProfile', '-File', resolve(config.projectRoot, '../scripts/condicionar-venda-e2e.ps1'),
            '-ClienteId', clienteId, '-Operacao', operacao, '-Valor', String(valor), '-BancoSchema', schema, ...(principal ? ['-ExecucaoId', runId] : []),
            ...(referenciaId ? ['-ReferenciaId', referenciaId] : [])], { timeout: 60000, windowsHide: true })
          return JSON.parse(stdout.trim())
        },
        async auditoriaPedido({ clienteId, pedidoId }: { clienteId: string; pedidoId: string }) {
          const { stdout } = await promisify(execFile)('pwsh.exe', ['-NoProfile', '-File', resolve(config.projectRoot, '../scripts/consultar-auditoria-pedido.ps1'),
            '-ClienteId', clienteId, '-PedidoId', pedidoId, '-BancoSchema', schema], { timeout: 60000, windowsHide: true })
          return JSON.parse(stdout.trim())
        },
        async prepararAdmin() {
          for (const script of ['preparar-dados-locais.ps1', 'preparar-dados-admin.ps1']) {
            await promisify(execFile)('pwsh.exe', ['-NoProfile', '-File', resolve(config.projectRoot, '../scripts/' + script), '-ApiBase', apiBase, '-BancoSchema', schema, ...fixtureArgs], { timeout: 60000, windowsHide: true })
          }
          return { marinaEmail: principal ? `cypress-${runId}-marina.oliveira@techstore.test` : 'marina.oliveira@techstore.test' }
        },
        async prepararPerfilLucas() {
          await promisify(execFile)('pwsh.exe', ['-NoProfile', '-File', resolve(config.projectRoot, '../scripts/preparar-dados-locais.ps1'),
            '-ApiBase', apiBase, '-BancoSchema', schema, ...fixtureArgs], { timeout: 60000, windowsHide: true })
          return { lucasEmail: principal ? `cypress-${runId}-lucas.paulino@techstore.test` : 'lucas.paulino@techstore.test' }
        },
      })
      on('after:run', async () => {
        if (temposAnalise.length) {
          const resultsPath = resolve(config.projectRoot, 'cypress/results')
          await mkdir(resultsPath, { recursive: true })
          await writeFile(resolve(resultsPath, `tempos-analise-${Date.now()}.json`), JSON.stringify({ limiteMs: 1000, amostras: temposAnalise }, null, 2))
        }
      })
      on('before:browser:launch', (browser, launchOptions) => {
        if (browser.family === 'chromium' && browser.name !== 'electron') {
          launchOptions.args.push('--window-size=1920,1200', '--force-device-scale-factor=1')
        }
        return launchOptions
      })
    },
  },
  viewportWidth: 1680,
  viewportHeight: 1050,
  scrollBehavior: 'center',
  // Atrasos das ações de demonstração.
  expose: { actionDelay: 40, pageDelay: 70, typeDelay: 1, principal, testRunId: runId },
  defaultCommandTimeout: 10000,
  video: true,
  screenshotOnRunFailure: true,
})
}

export default criarCypressConfig()
