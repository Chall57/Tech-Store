import { createReadStream } from 'node:fs'
import { stat } from 'node:fs/promises'
import { createServer, request } from 'node:http'
import { extname, isAbsolute, relative, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const pasta = fileURLToPath(new URL('../Frontend/dist/', import.meta.url))
const portaWeb = Number(process.env.TECHSTORE_WEB_PORT || 4173)
const portaApi = Number(process.env.TECHSTORE_API_PORT || 8080)
const tipos = {
  '.html': 'text/html; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8', '.json': 'application/json', '.svg': 'image/svg+xml',
  '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.webp': 'image/webp',
  '.woff': 'font/woff', '.woff2': 'font/woff2', '.ico': 'image/x-icon',
}

const index = resolve(pasta, 'index.html')
if (!(await stat(index).catch(() => null))?.isFile()) {
  throw new Error('Frontend/dist/index.html ausente. Execute npm run build no Frontend.')
}

function encaminhar(entrada, saida) {
  const headers = { ...entrada.headers, host: `127.0.0.1:${portaApi}` }
  delete headers.connection
  const proxy = request({ hostname: '127.0.0.1', port: portaApi, method: entrada.method, path: entrada.url,
    headers, timeout: 180_000 }, resposta => {
    saida.writeHead(resposta.statusCode, resposta.headers)
    resposta.pipe(saida)
  })
  proxy.on('timeout', () => proxy.destroy(new Error('Tempo limite da API')))
  proxy.on('error', () => {
    if (saida.headersSent) return saida.destroy()
    saida.writeHead(502, { 'content-type': 'application/json; charset=utf-8' })
    saida.end(JSON.stringify({ message: 'API indisponível. Verifique o backend.' }))
  })
  entrada.on('aborted', () => proxy.destroy())
  entrada.pipe(proxy)
}

createServer(async (entrada, saida) => {
  try {
    const url = new URL(entrada.url, 'http://127.0.0.1')
    if (/^\/(api|actuator)(\/|$)/.test(url.pathname)) return encaminhar(entrada, saida)
    if (!['GET', 'HEAD'].includes(entrada.method)) {
      saida.writeHead(405, { allow: 'GET, HEAD' }).end()
      return
    }
    const caminho = decodeURIComponent(url.pathname)
    let arquivo = resolve(pasta, '.' + caminho)
    const interno = relative(pasta, arquivo)
    if (interno.startsWith('..') || isAbsolute(interno) || caminho.includes('\\')) {
      saida.writeHead(400).end()
      return
    }
    let dados = await stat(arquivo).catch(() => null)
    if (!dados?.isFile()) {
      if (extname(arquivo)) {
        saida.writeHead(404).end()
        return
      }
      arquivo = index
      dados = await stat(arquivo)
    }
    const tipo = tipos[extname(arquivo)] || 'application/octet-stream'
    saida.writeHead(200, { 'content-type': tipo, 'content-length': dados.size,
      'cache-control': arquivo === index ? 'no-cache' : 'public, max-age=300' })
    if (entrada.method === 'HEAD') return saida.end()
    createReadStream(arquivo).on('error', () => saida.destroy()).pipe(saida)
  } catch {
    if (saida.headersSent) saida.destroy()
    else saida.writeHead(400).end()
  }
}).listen(portaWeb, '127.0.0.1', () => console.log(`Tech Store em http://127.0.0.1:${portaWeb}`))
