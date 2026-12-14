import { apiProduct, fill, selectProfile, submit } from '../../support/data'

describe('RF0015 — consulta de hardware por campos isolados e combinados', () => {
  it('consulta por código e combina nome, marca, categoria, grupo e situação usando a API real', () => {
    apiProduct().then(produto => {
      selectProfile('ADMIN', '/admin/produtos')
      cy.intercept('GET', '**/api/produtos?*').as('filtrarProdutos')
      const form = 'form[aria-label="Filtros de produtos"]'
      cy.get(form).within(() => { fill({ id: produto.id }); submit('Consultar produtos') })
      cy.wait('@filtrarProdutos').its('response.body').should('have.length', 1)
      cy.get('tr[data-record-id]').should('have.length', 1).and('have.attr', 'data-record-id', produto.id)
      // RF0015 — Reconsulta os dados com os mesmos filtros.
      cy.request({ method: 'PUT', url: '/api/produtos/' + produto.id, headers: { 'X-Perfil': 'ADMIN' }, body: {
        ...produto, categorias: produto.categorias.map((categoria: { id: string }) => categoria.id), preco: 175,
      } })
      cy.get(form).within(() => submit('Consultar produtos'))
      cy.wait('@filtrarProdutos').its('response.statusCode').should('eq', 200)
      cy.get('tr[data-record-id]').should('contain', (175).toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' }))
      cy.get(form).within(() => {
        fill({ nome: produto.nome, marca: produto.marca, descricao: produto.descricao })
        cy.get('[name="categoriaId"]').select(produto.categorias[0].id)
        cy.get('[name="grupoPrecificacaoId"]').select(produto.grupoPrecificacaoId)
        cy.get('[name="ativo"]').select('true'); submit('Consultar produtos')
      })
      cy.wait('@filtrarProdutos').its('response.body').should('have.length', 1)
      cy.get('tr[data-record-id]').should('have.length', 1).and('contain', produto.nome)
      cy.screenshot('admin-filtros-produtos', { capture: 'viewport' })
      cy.get(form).within(() => { fill({ marca: 'Marca inexistente para este produto' }); submit('Consultar produtos') })
      cy.wait('@filtrarProdutos').its('response.body').should('have.length', 0)
      cy.contains('Nenhum registro encontrado.').should('be.visible')
      cy.get(form).within(() => { fill({ id: 'codigo-invalido' }); submit('Consultar produtos') })
      cy.wait('@filtrarProdutos').its('response.statusCode').should('eq', 400)
      cy.contains('[role="alert"]', 'Código de produto, categoria ou grupo inválido.').should('be.visible')
      cy.get(form).contains('button', 'Limpar filtros').click()
      cy.get('tr[data-record-id="' + produto.id + '"]').should('exist')
    })
  })
  it('[RN0013][RN0014][RNF0012] bloqueia preço abaixo da margem e permite autorização explícita da gerência', () => {
    apiProduct().then(produto => {
      selectProfile('ADMIN', '/admin/produtos')
      cy.get('tr[data-record-id="' + produto.id + '"]').contains('button', 'Editar').click()
      const form = 'form[aria-label="Editar produto"]'
      cy.get(form).within(() => { fill({ preco: '10' }); submit() })
      cy.get(form).contains('[role="alert"]', 'Preço abaixo da margem mínima').should('be.visible')
      cy.get(form).within(() => {
        cy.get('[name="autorizacaoPreco"]').check()
        fill({ responsavelPreco: 'Gerência Tech Store', justificativaPreco: 'Liquidação autorizada para demonstração' })
        submit()
      })
      cy.get(form).should('not.exist')
      cy.request('/api/produtos/' + produto.id).its('body.preco').should('eq', 10)
      cy.reload()
      cy.get('tr[data-record-id="' + produto.id + '"]').should('contain', 'R$ 10,00')
    })
  })
})
