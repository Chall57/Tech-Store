import { prepararChat, validarTreinamento, type BaseChat } from '../../support/chat'

describe('Chatbot 04 — versão ajustada e evidências de treinamento', () => {
  let base: BaseChat
  before(() => prepararChat().then(data => { base = data }))
  it('[RNF0044 — item 3] confere o modelo ativo, vendas, feedback, passos e alteração dos pesos LoRA', () => validarTreinamento(base))
})
