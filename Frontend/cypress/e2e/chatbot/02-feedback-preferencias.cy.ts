import { prepararChat, duvidasEConteudos, preferenciasEPersistencia, type BaseChat } from '../../support/chat'
describe('Chatbot 02 — conversas, feedback e preferências', () => {
  let base: BaseChat
  before(() => prepararChat().then(data => { base = data }))
  it('[RNF0044 — itens 2 e 3] responde dúvidas e registra avaliações persistentes', () => duvidasEConteudos(base))
  it('[RNF0044 — item 1] mantém as preferências após recarregar a página', () => preferenciasEPersistencia(base))
})
