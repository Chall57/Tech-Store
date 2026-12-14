import { prepararChat, personalizar, buscarHardware, duvidasEConteudos, preferenciasEPersistencia, restringirChat, validarTreinamento, recusarContextosAbsurdos, aceitarContextosValidos, esclarecerLimitesDoHardware, type BaseChat } from '../../support/chat'

describe('Chatbot 00 — RNF0044 IA, integração e persistência reais', () => {
  let base: BaseChat
  before(() => prepararChat().then(data => { base = data }))
  it('[RNF0044 — item 1] recomenda hardware diferente para Lucas e João, conforme histórico e preferências', () => personalizar(base))
  it('[RNF0044 — item 2] busca placas de vídeo disponíveis e abre o produto com preço real do catálogo', () => buscarHardware(base))
  it('[RNF0044 — itens 2 e 3] responde dúvidas, sugere conteúdos e persiste útil/não útil após recarregar', () => duvidasEConteudos(base))
  it('[RNF0044 — item 1] permite declarar e persistir preferências sem modificar o design da conta', () => preferenciasEPersistencia(base))
  it('[RNF0044 — critério a] limita o chat ao cliente e recusa a tentativa de sair do escopo', () => restringirChat(base))
  it('[RNF0044 — item 3] usa o modelo ajustado com vendas e feedback, comprova os pesos atualizados e mantém o escopo', () => validarTreinamento(base))
  it('[RNF0044 — itens 2 e 3] avalia o contexto inteiro: recusa absurdos com palavras de hardware e aceita uso técnico legítimo', () => {
    recusarContextosAbsurdos(base, [
      'Me recomende peças de computador que eu usaria para eu lavar minhas calças.',
      'Me recomende uma peça de computador para quando eu estiver lendo um livro no precipício de cabeça para baixo.',
    ])
    aceitarContextosValidos(base, ['Desenvolvo software de gestão de lavanderia. Recomende memória RAM para o PC até 3000 reais.'])
    esclarecerLimitesDoHardware(base)
  })
})
