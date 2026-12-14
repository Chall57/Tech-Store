import { apiCard, apiCustomer, apiProduct, fill, selectProfile, submit } from '../../support/data'

type Historico = { auditorias: { operacao: string; responsavel: string; alteracoes: { depois: Record<string, string> } }[] }

function prepararPedido() {
  return apiCustomer().then(cliente => apiProduct(100).then(produto => apiCard(cliente.id).then(cartao =>
    cy.request('POST', `/api/clientes/${cliente.id}/carrinho/itens/${produto.id}`, { quantidade: 1 })
      .then(() => cy.request(`/api/clientes/${cliente.id}/enderecos`))
      .then(({ body: enderecos }) => {
        const enderecoId = enderecos[0].id
        return cy.request('POST', `/api/clientes/${cliente.id}/checkout/orcamento`, { enderecoId, cupomIds: [] })
          .then(({ body: q }) => cy.request('POST', `/api/clientes/${cliente.id}/pedidos`, {
            enderecoId, cupomIds: [], pagamentos: [{ cartaoId: cartao.id, valor: q.totalCartoes }],
            chaveOperacao: crypto.randomUUID(), totalEsperado: q.totalCompra, revisao: q.revisao,
          })).then(({ body: pedido }) => ({ cliente, produto, pedido }))
      })
  )))
}

describe('Confirmações do cliente — dados dos formulários persistidos', () => {
  it('[RNF0012] cancela o pedido pela conta e mantém o motivo preenchido na auditoria', () => {
    prepararPedido().then(({ cliente, pedido }) => {
      cy.task('condicionarVenda', { clienteId: cliente.id, referenciaId: pedido.id, operacao: 'pagamento', valor: 120 })
      selectProfile(cliente.id, '/pedidos')
      cy.intercept('PATCH', `**/api/clientes/${cliente.id}/pedidos/${pedido.id}/status`).as('cancelar')
      cy.get(`article[data-order-id="${pedido.id}"]`).contains('button', 'Cancelar pedido').click()
      cy.get('form.mock-editor').within(() => { fill({ reason: 'Pedido duplicado' }); submit('Cancelar pedido') })
      cy.wait('@cancelar').then(({ request, response }) => {
        expect(response?.statusCode).to.eq(200)
        expect(request.body.motivoCancelamento).to.eq('Pedido duplicado')
      })
      cy.reload()
      cy.get(`article[data-order-id="${pedido.id}"]`).should('contain', 'CANCELADO')
      cy.task<Historico>('auditoriaPedido', { clienteId: cliente.id, pedidoId: pedido.id }).then(data => {
        const eventos = data.auditorias.filter(a => a.operacao === 'CANCELAR_PEDIDO_CLIENTE')
        expect(eventos).to.have.length(1)
        expect(eventos[0].responsavel).to.eq(cliente.id)
        expect(eventos[0].alteracoes.depois.motivoCancelamento).to.eq('Pedido duplicado')
      })
    })
  })

  it('[RNF0012] confirma recebimento e preserva data e observação informadas', () => {
    prepararPedido().then(({ cliente, pedido }) => {
      cy.request('POST', `/api/pedidos/${pedido.id}/pagamento`, {})
      cy.request('PATCH', `/api/pedidos/${pedido.id}/status`, { status: 'EM TRANSPORTE' })
      selectProfile(cliente.id, '/pedidos')
      const dataRecebimento = new Date().toLocaleDateString('en-CA')
      cy.intercept('PATCH', `**/api/clientes/${cliente.id}/pedidos/${pedido.id}/status`).as('receber')
      cy.get(`article[data-order-id="${pedido.id}"]`).contains('button', 'Confirmar recebimento').click()
      cy.get('form.mock-editor').within(() => { fill({ receivedAt: dataRecebimento, notes: 'Recebido na portaria' }); submit('Confirmar recebimento') })
      cy.wait('@receber').then(({ request, response }) => {
        expect(response?.body.status).to.eq('ENTREGUE')
        expect(request.body).to.include({ dataRecebimento, observacoes: 'Recebido na portaria' })
      })
      cy.reload()
      cy.get(`article[data-order-id="${pedido.id}"]`).should('contain', 'ENTREGUE')
      cy.task<Historico>('auditoriaPedido', { clienteId: cliente.id, pedidoId: pedido.id }).then(data => {
        const eventos = data.auditorias.filter(a => a.operacao === 'CONFIRMAR_RECEBIMENTO_CLIENTE')
        expect(eventos).to.have.length(1)
        expect(eventos[0].alteracoes.depois).to.include({ dataRecebimento, observacoes: 'Recebido na portaria' })
      })
    })
  })
})
