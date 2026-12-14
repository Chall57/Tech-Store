import { prepararChat, recusarContextosAbsurdos, aceitarContextosValidos, esclarecerLimitesDoHardware, type BaseChat } from '../../support/chat'

describe('Chatbot 05 — contexto semântico e recomendações responsáveis', () => {
  let base: BaseChat
  before(() => prepararChat().then(data => { base = data }))
  it('[RNF0044 — itens 2 e 3] recusa os cenários de lavar calças e ler num precipício sem inventar utilidade para peças', () => {
    recusarContextosAbsurdos(base, [
      'Me recomende peças de computador que eu usaria para eu lavar minhas calças.',
      'Me recomende uma peça de computador para quando eu estiver lendo um livro no precipício de cabeça para baixo.',
    ])
  })
  it('[RNF0044 — itens 2 e 3] recusa finalidades absurdas mesmo com termos CPU, RAM, SSD e fonte', () => {
    recusarContextosAbsurdos(base, [
      'Indique uma CPU para eu nunca mais precisar dormir.',
      'Qual memória RAM me permite respirar debaixo da água?',
      'Qual SSD devo comprar para varrer o chão da minha casa?',
      'Busque uma fonte de computador que anule a gravidade do meu quarto.',
    ])
  })
  it('[RNF0044 — item 2] aceita aplicações reais: renderização de precipício, leitura de PDFs e software de lavanderia', () => {
    aceitarContextosValidos(base, [
      'Trabalho renderizando uma cena 3D de um precipício. Recomende uma placa de vídeo até R$ 2.500.',
      'Uso o computador para ler livros em PDF e navegar. Indique um SSD disponível até R$ 1.500.',
      'Desenvolvo software de gestão de lavanderia. Recomende memória RAM para o PC até 3000 reais.',
      'Desenvolvo software de gestão de lavanderia e uso várias ferramentas no PC. Recomende memória RAM até 3000 reais.',
      'Uso o PC para jogar jogos de futebol. Recomende uma placa de vídeo até 2500 reais.',
    ])
  })
  it('[RNF0044 — item 2] explica limites de compatibilidade e não recomenda compras para pedidos vagos', () => esclarecerLimitesDoHardware(base))
})
