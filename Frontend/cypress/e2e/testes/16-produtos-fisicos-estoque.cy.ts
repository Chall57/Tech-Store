import { apiCustomer, apiProduct, dadosFisicos, fill, fornecedorFixture, selectProfile, submit } from '../../support/data'
import type { Produto } from '../../../src/services/produtoService'
import type { MovimentacaoEstoque } from '../../../src/services/estoqueService'

describe('Hardware e estoque — campos físicos e rastreabilidade', () => {
  it('[RF0011][RF0014][RN0011] cadastra, valida, altera e consulta medidas, peso e código de barras', () => {
    const fisicos = dadosFisicos()
    selectProfile('ADMIN', '/admin/produtos')
    cy.contains('button', 'Cadastrar produto').click()
    cy.intercept('POST', '**/api/produtos').as('cadastrarHardware')
    cy.get('form[aria-label="Cadastrar produto"]').within(() => {
      fill({ nome: 'GeForce RTX 5060 8 GB', marca: 'NVIDIA', descricao: 'Placa de vídeo com cadastro físico completo',
        preco: '150', custo: '50', quantidade: '0', grupo: 'Padrão', codigoBarras: fisicos.codigoBarras,
        alturaCm: '5', larguraCm: '13', profundidadeCm: '30', pesoKg: '1.2' })
      cy.contains('label', 'Placas de vídeo').find('input[type="checkbox"]').check()
      submit()
    })
    cy.wait('@cadastrarHardware').then(({ response }) => {
      expect(response?.statusCode).to.eq(201)
      const produto = response!.body as Produto
      cy.get(`tr[data-record-id="${produto.id}"]`).contains('button', 'Editar').click()
      cy.get('form[aria-label="Editar produto"]').within(() => {
        cy.get('[name="quantidade"]').should('have.attr', 'readonly')
        fill({ pesoKg: '0' }); submit()
        cy.contains('[role="alert"]', 'Dimensões e peso devem ser maiores que zero.').should('be.visible')
        fill({ alturaCm: '5.25', pesoKg: '1.35' }); submit()
      })
      cy.get('form[aria-label="Editar produto"]').should('not.exist')
      cy.request<Produto>('/api/produtos/' + produto.id).then(({ body }) => {
        expect(body).to.include({ alturaCm: 5.25, pesoKg: 1.35, codigoBarras: fisicos.codigoBarras })
      })
      cy.intercept('GET', '**/api/produtos?*').as('filtrarCamposFisicos')
      cy.get('form[aria-label="Filtros de produtos"]').within(() => {
        fill({ codigoBarras: fisicos.codigoBarras, alturaCm: '5.25', larguraCm: '13', profundidadeCm: '30', pesoKg: '1.35' })
        submit('Consultar produtos')
      })
      cy.wait('@filtrarCamposFisicos').then(({ response }) => {
        expect(response?.statusCode).to.eq(200)
        expect((response!.body as Produto[]).map(p => p.id)).to.deep.eq([produto.id])
      })
      cy.get('tr[data-record-id]').should('have.length', 1).and('have.attr', 'data-record-id', produto.id)
      apiCustomer().then(cliente => {
        selectProfile(cliente.id, '/produtos/' + produto.id)
        cy.contains('dt', 'Código de barras').next('dd').should('have.text', fisicos.codigoBarras)
        cy.contains('dt', 'Peso').next('dd').should('contain', '1,35 kg')
        cy.contains('dt', 'Altura × largura × profundidade').next('dd').should('contain', '5,25 × 13 × 30 cm')
        cy.screenshot('hardware-dados-fisicos', { capture: 'viewport' })
      })
    })
  })

  it('[RF0051][RF0052][RN0050][RNF0012] registra entrada inicial e adicional com fornecedor e trilha de saldo', () => {
    apiProduct().then(produto => fornecedorFixture().then(fornecedor => {
      cy.request({ method: 'PUT', url: '/api/produtos/' + produto.id, body: { ...produto, categorias: produto.categorias.map(c => c.id), quantidade: 11 }, failOnStatusCode: false })
        .its('status').should('eq', 400)
      selectProfile('ADMIN', '/admin/estoque')
      cy.contains('button', 'Registrar entrada').click()
      cy.get('form[aria-label="Registrar entrada de estoque"]').within(() => {
        cy.get('[name="produto"]').select(produto.id + ' — ' + produto.nome)
        cy.get('[name="fornecedor"]').select(fornecedor.id + ' — ' + fornecedor.nome)
        fill({ quantidade: '2', custo: '80', data: new Date().toLocaleDateString('en-CA') }); submit()
      })
      cy.get('form[aria-label="Registrar entrada de estoque"]').should('not.exist')
      cy.get('[aria-label="Produto da rastreabilidade"]').select(produto.id)
      cy.get('table[aria-label="Movimentações de estoque"]').should('contain', fornecedor.nome).and('contain', 'Entrada de estoque')
      cy.request<MovimentacaoEstoque[]>('/api/estoque/movimentacoes?produtoId=' + produto.id).then(({ body }) => {
        const entradas = body.filter(m => m.tipo === 'ENTRADA')
        expect(entradas).to.have.length(2)
        entradas.forEach(m => { expect(m.entradaId).to.be.a('string'); expect(m.fornecedor).to.eq(fornecedor.nome) })
        expect(body.reduce((sum, m) => sum + m.quantidade, 0)).to.eq(12)
        expect(body[0].saldoAnterior).to.eq(10); expect(body[0].saldoAtual).to.eq(12)
        expect(body[0].custoUnitario, 'custo do lote, independente do flush do produto').to.eq(80)
      })
      cy.request<Produto>('/api/produtos/' + produto.id).its('body').should('include', { quantidade: 12, preco: 108 })
      cy.screenshot('estoque-rastreabilidade-entrada', { capture: 'viewport' })
    }))
  })

  it('[RN0050][RNF0011][RNF0012] consulta a abertura identificada do saldo legado e concilia com o estoque atual', () => {
    cy.request<Produto[]>('/api/produtos').then(({ body }) => {
      const produto = body.find(p => p.codigoBarras.startsWith('TS-') && !p.codigoBarras.startsWith('TS-CYP-'))!
      expect(produto, 'produto anterior às fixtures').not.to.equal(undefined)
      cy.request<MovimentacaoEstoque[]>('/api/estoque/movimentacoes?produtoId=' + produto.id).then(({ body: movimentos, duration }) => {
        const abertura = movimentos.filter(m => m.tipo === 'ABERTURA_LEGADO')
        expect(abertura).to.have.length(1)
        expect(abertura[0].responsavel).to.eq('MIGRACAO_V14')
        expect(abertura[0].entradaId).to.eq(null); expect(abertura[0].fornecedor).to.eq(null)
        expect(movimentos.reduce((sum, m) => sum + m.quantidade, 0)).to.eq(produto.quantidade)
        expect(duration, 'consulta real no schema configurado').to.be.at.most(1000)
      })
      selectProfile('ADMIN', '/admin/estoque')
      cy.get('[aria-label="Produto da rastreabilidade"]').select(produto.id)
      cy.get('table[aria-label="Movimentações de estoque"]').should('contain', 'Abertura do legado').and('contain', 'MIGRACAO_V14')
      cy.screenshot('estoque-abertura-legado', { capture: 'viewport' })
    })
  })
})
