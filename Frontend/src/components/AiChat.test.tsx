import { cleanup, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { MemoryRouter } from 'react-router-dom'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { AiChat } from './AiChat'

const profile = vi.hoisted(() => ({ activeCustomerId: 'cliente-a', isAdminProfile: false }))
vi.mock('../context/DemoContext', () => ({ useDemoStore: () => profile }))
const conversation = { id: 'conversa-a', titulo: 'Memória RAM', processando: false, mensagens: [
  { id: 'resposta-a', papel: 'ASSISTENTE', texto: 'A RAM mantém os dados em uso.', estado: 'OK', modelo: 'llama3.2:3b', criadoEm: '2026-11-23', produtos: [] },
] }

function setup() {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(<QueryClientProvider client={client}><MemoryRouter><AiChat /></MemoryRouter></QueryClientProvider>)
}
beforeEach(() => {
  profile.activeCustomerId = 'cliente-a'; profile.isAdminProfile = false
  vi.stubGlobal('fetch', vi.fn(async (input: string, options?: RequestInit) => {
    let response: unknown
    if (input.endsWith('/status')) response = { disponivel: true, modelo: 'llama3.2:3b', mensagem: 'Disponível' }
    else if (input.endsWith('/feedback')) response = { id: 'feedback-a', util: JSON.parse(String(options?.body)).util, comentario: '', atualizadoEm: '2026-11-23' }
    else if (input.endsWith('/conversas')) response = [{ id: 'conversa-a', titulo: 'Memória RAM', criadoEm: '2026-11-23' }]
    else response = conversation
    return new Response(JSON.stringify(response), { status: 200, headers: { 'Content-Type': 'application/json' } })
  }))
})
afterEach(() => { cleanup(); vi.unstubAllGlobals() })

describe('RNF0044 IA — chatbot integrado', () => {
  it.each(['visitante', 'admin'])('oculta chat do perfil %s', tipo => {
    profile.activeCustomerId = ''; profile.isAdminProfile = tipo === 'admin'; setup()
    expect(screen.queryByRole('button', { name: 'Ajuda com IA' })).not.toBeInTheDocument()
    expect(fetch).not.toHaveBeenCalled()
  })
  it('carrega a conversa da API e registra útil e não útil na mesma resposta', async () => {
    setup(); await userEvent.click(screen.getByRole('button', { name: 'Ajuda com IA' }))
    expect(await screen.findByText('A RAM mantém os dados em uso.')).toBeInTheDocument()
    const ratings = screen.getByRole('generic', { name: 'Avaliar resposta' })
    await userEvent.click(within(ratings).getByRole('button', { name: '👍 Útil' }))
    expect(await screen.findByText('Avaliação salva')).toBeInTheDocument()
    expect(within(ratings).getByRole('button', { name: '👍 Útil' })).toHaveAttribute('aria-pressed', 'true')
    await userEvent.click(within(ratings).getByRole('button', { name: '👎 Não útil' }))
    await vi.waitFor(() => expect(within(ratings).getByRole('button', { name: '👎 Não útil' })).toHaveAttribute('aria-pressed', 'true'))
    expect(fetch).toHaveBeenCalledWith('/api/clientes/cliente-a/chat/mensagens/resposta-a/feedback', expect.objectContaining({ method: 'PUT', body: '{"util":false}' }))
  })
  it('mostra erro da API sem restaurar a conversa fictícia antiga', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new Error('offline')))
    setup(); await userEvent.click(screen.getByRole('button', { name: 'Ajuda com IA' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('Não foi possível conectar à API')
    expect(screen.queryByText('Me indique uma placa de vídeo.')).not.toBeInTheDocument()
  })
})
