import { prepararChat, restringirChat, type BaseChat } from '../../support/chat'
describe('Chatbot 03 — acesso e limites de escopo', () => {
  let base: BaseChat
  before(() => prepararChat().then(data => { base = data }))
  it('[RNF0044 — critério a] bloqueia outros perfis e não revela dados internos', () => restringirChat(base))
})
