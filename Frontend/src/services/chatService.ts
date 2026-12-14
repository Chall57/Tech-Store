import { api, body } from './api'

export type ChatProduto = { id: string; nome: string; descricao: string; preco: number; disponivel: number; categorias: string[]; imagem?: string; motivo: string }
export type ChatFeedback = { id: string; util: boolean; comentario: string; atualizadoEm: string }
export type ChatMensagem = { id: string; papel: 'CLIENTE' | 'ASSISTENTE'; texto: string; estado: 'OK' | 'PENDENTE' | 'ERRO'; modelo?: string; criadoEm: string; produtos: ChatProduto[]; feedback?: ChatFeedback; duracaoMs?: number }
export type ChatConversa = { id: string; titulo: string; mensagens: ChatMensagem[]; processando: boolean }
export type ChatResumo = { id: string; titulo: string; criadoEm: string }
export type ChatPreferencias = { finalidade: 'GERAL' | 'JOGOS' | 'PRODUTIVIDADE' | 'CRIACAO'; orcamento: number | null; categorias: string[]; componentes: string }
const route = (cliente: string) => `/clientes/${cliente}/chat`
export const chatService = {
  status: (cliente: string, signal?: AbortSignal) => api<{ disponivel: boolean; modelo: string; mensagem: string }>(`${route(cliente)}/status`, { signal }),
  listar: (cliente: string, signal?: AbortSignal) => api<ChatResumo[]>(`${route(cliente)}/conversas`, { signal }),
  criar: (cliente: string) => api<ChatConversa>(`${route(cliente)}/conversas`, { method: 'POST' }),
  consultar: (cliente: string, conversa: string, signal?: AbortSignal) => api<ChatConversa>(`${route(cliente)}/conversas/${conversa}`, { signal }),
  enviar: (cliente: string, conversa: string, texto: string, chaveOperacao: string) => api<ChatConversa>(`${route(cliente)}/conversas/${conversa}/mensagens`, {
    method: 'POST', body: body({ texto, chaveOperacao }), signal: AbortSignal.timeout(180000),
  }),
  avaliar: (cliente: string, mensagem: string, util: boolean) => api<ChatFeedback>(`${route(cliente)}/mensagens/${mensagem}/feedback`, { method: 'PUT', body: body({ util }) }),
  preferencias: (cliente: string, signal?: AbortSignal) => api<ChatPreferencias>(`${route(cliente)}/preferencias`, { signal }),
  salvarPreferencias: (cliente: string, data: ChatPreferencias) => api<ChatPreferencias>(`${route(cliente)}/preferencias`, { method: 'PUT', body: body(data) }),
}
