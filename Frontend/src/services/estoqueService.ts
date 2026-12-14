import { api, body } from './api'
export type EntradaEstoque = { id: string; produtoId: string; produto: string; fornecedorId: string; fornecedor: string; quantidade: number; custoUnitario: number; dataEntrada: string }
export type MovimentacaoEstoque = { id: string; sequencia: number; produtoId: string; produto: string; tipo: string; quantidade: number; saldoAnterior: number; saldoAtual: number; referenciaId: string | null; entradaId: string | null; fornecedor: string | null; custoUnitario: number; responsavel: string; observacao: string | null; registradoEm: string }
export const estoqueService = {
  fornecedores: () => api<{ id: string; nome: string }[]>('/fornecedores'),
  cadastrarFornecedor: (nome: string) => api<{ id: string; nome: string }>('/fornecedores', { method: 'POST', body: body({ nome }) }),
  entradas: () => api<EntradaEstoque[]>('/estoque/entradas'),
  movimentacoes: (produtoId: string) => api<MovimentacaoEstoque[]>('/estoque/movimentacoes' + (produtoId ? '?produtoId=' + encodeURIComponent(produtoId) : '')),
  entrar: (data: Omit<EntradaEstoque, 'id' | 'produto' | 'fornecedor'>) => api<EntradaEstoque>('/estoque/entradas', { method: 'POST', body: body(data) }),
}
