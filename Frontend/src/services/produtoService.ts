import { api, body } from './api'
export type Dominio = { id: string; nome: string }
export type Produto = {
  id: string; nome: string; marca: string; descricao: string; imagem: string
  preco: number; custo: number; ativo: boolean; grupoPrecificacaoId: string
  categorias: Dominio[]; quantidade: number; reservado: number
  justificativaStatus?: string; categoriaStatus?: string
  alturaCm: number; larguraCm: number; profundidadeCm: number; pesoKg: number; codigoBarras: string
}
export type ProdutoInput = Omit<Produto, 'id' | 'categorias' | 'reservado'> & {
  categorias: string[]; autorizarAbaixoMargem?: boolean; responsavelAutorizacao?: string; justificativaPreco?: string
  estoqueInicial?: { fornecedorId: string; dataEntrada: string }
}
export type FiltrosProduto = Partial<Record<'id' | 'nome' | 'marca' | 'descricao' | 'codigoBarras' | 'alturaCm' | 'larguraCm' | 'profundidadeCm' | 'pesoKg' | 'categoriaId' | 'grupoPrecificacaoId' | 'ativo', string>>
export const produtoService = {
  listar: (filtros: FiltrosProduto = {}) => {
    const query = new URLSearchParams(Object.entries(filtros).filter(([, value]) => value.trim()).map(([key, value]) => [key, value.trim()])).toString()
    return api<Produto[]>('/produtos' + (query ? '?' + query : ''))
  },
  consultar: (id: string) => api<Produto>('/produtos/' + id),
  salvar: (data: ProdutoInput, id?: string) => api<Produto>('/produtos' + (id ? '/' + id : ''), { method: id ? 'PUT' : 'POST', body: body(data) }),
  dominios: () => api<{ categorias: Dominio[]; grupos: Dominio[] }>('/dominios/catalogo'),
}
