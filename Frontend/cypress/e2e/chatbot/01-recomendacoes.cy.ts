import { prepararChat, personalizar, buscarHardware, type BaseChat } from '../../support/chat'
describe('Chatbot 01 — recomendações e busca', () => {
  let base: BaseChat
  before(() => prepararChat().then(data => { base = data }))
  it('[RNF0044 — item 1] personaliza as recomendações dos dois clientes', () => personalizar(base))
  it('[RNF0044 — item 2] busca hardware no catálogo respeitando o orçamento', () => buscarHardware(base))
})
