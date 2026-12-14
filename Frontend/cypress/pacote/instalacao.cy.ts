import { selectProfile } from '../support/data'
import { consultarAnalise, type BaseAnalise } from '../support/analise'
import { novaConversa, perguntar, avaliar } from '../support/chat'
import type { AnaliseVendas } from '../../src/services/analiseService'

describe('Reprodução da entrega em base nova', () => {
  it('abre a vitrine e mostra o catálogo da carga SQL/API', () => {
    cy.visit('/')
    cy.contains('h1', 'Componentes para montar').should('be.visible')
    cy.request('/api/produtos').then(({ body }) => {
      const carga = body.filter((p: { codigoBarras: string }) => p.codigoBarras?.startsWith('TS-ENTREGA-'))
      expect(carga).to.have.length(7)
      carga.forEach(({ id }: { id: string }) => {
        cy.get('.book-card a[href="/produtos/' + id + '"]').should('have.length.at.least', 1)
      })
    })
    cy.screenshot('entrega-catalogo', { capture: 'viewport' })
  })

  it('confere as somas do recorte e os 23 meses do histórico da carga', () => {
    cy.request('/api/dominios/catalogo').then(({ body }) => {
      const esperados: Record<string, number[]> = {
        'Placas de vídeo': [3645, 7290, 3645, 10935, 0],
        'Processadores': [2821.5, 0, 2821.5, 0, 5643],
        'Memórias RAM': [1242, 0, 1863, 621, 1242],
      }
      const categorias = body.categorias.filter((c: { nome: string }) => c.nome in esperados)
        .map((c: { id: string; nome: string }) => ({ ...c, valores: esperados[c.nome] }))
      const base: BaseAnalise = { clienteId: '', novosPedidos: 14, inicio: '2025-11-10', fim: '2026-03-15', fimAtual: '2026-03-15',
        meses: ['2025-11','2025-12','2026-01','2026-02','2026-03'], categorias, pendente: { id: '', numero: 0, mes: '', valor: 0 } }
      selectProfile('ADMIN', '/admin/analises')
      consultarAnalise(base, [0, 1, 2])
      cy.screenshot('entrega-vendas-periodo', { capture: 'viewport' })
      const nomesDaCarga = [...Object.keys(esperados), 'Armazenamento', 'Placas-mãe', 'Fontes', 'Refrigeração']
      const idsDaCarga = body.categorias
        .filter((c: { nome: string }) => nomesDaCarga.includes(c.nome))
        .map((c: { id: string }) => c.id)
      expect(idsDaCarga).to.have.length(7)
      const mesesDaCarga = Array.from({ length: 23 }, (_, posicao) =>
        String(2025 + Math.floor(posicao / 12)) + '-' + String(posicao % 12 + 1).padStart(2, '0'),
      )
      cy.request<AnaliseVendas>({
        url: '/api/analises/vendas',
        headers: { 'X-Perfil': 'ADMIN' },
        qs: { inicio: '2025-01-01', fim: '2026-11-30', categorias: idsDaCarga.join(',') },
      }).then(({ body: resultado }) => {
        expect(resultado.meses).to.deep.eq(mesesDaCarga)
        expect(resultado.series).to.have.length(7)
        mesesDaCarga.forEach((mes, indice) => {
          expect(resultado.series.some(serie => serie.valores[indice] > 0), 'venda entregue em ' + mes).to.eq(true)
        })
      })
    })
  })

  it('consulta os atributos físicos e as entradas formais do banco novo', () => {
    cy.request('/api/produtos?codigoBarras=TS-ENTREGA-GPU').then(({ body }) => {
      const p = body[0]
      expect(p).to.include({ pesoKg: 1.2, alturaCm: 5, codigoBarras: 'TS-ENTREGA-GPU', quantidade: 32 })
      cy.visit('/produtos/' + p.id)
      cy.contains('dd', 'TS-ENTREGA-GPU').should('be.visible')
      cy.screenshot('entrega-hardware', { capture: 'viewport' })
      selectProfile('ADMIN', '/admin/estoque')
      cy.get('[aria-label="Produto da rastreabilidade"]').select(p.id)
      cy.get('[aria-label="Movimentações de estoque"]').should('contain', 'Entrada de estoque').and('contain', 'Distribuidora Tech Store Demo')
      cy.screenshot('entrega-estoque', { capture: 'viewport' })
    })
  })

  it('usa o Llama ajustado importado, persiste o feedback e recusa uso absurdo', () => {
    cy.visit('/perfis')
    cy.contains('a.profile-card', 'Lucas Paulino').click()
    cy.contains('button', 'Ajuda com IA').click()
    cy.contains('Assistente disponível', { timeout: 15000 }).should('be.visible')
    novaConversa()
    perguntar('Me indique uma placa de vídeo de até R$ 4.000 do catálogo para jogos.').then(({ resposta }) => {
      expect(resposta.modelo).to.eq('techstore-llama3.2:v2')
      expect(resposta.produtos.length).to.be.greaterThan(0)
      resposta.produtos.forEach(p => {
        expect(p.categorias).to.include('Placas de vídeo')
        expect(p.preco).to.be.at.most(4000)
        cy.request('/api/produtos/' + p.id).its('body.nome').should('eq', p.nome)
      })
      avaliar(resposta, true)
    })
    cy.screenshot('entrega-chat', { capture: 'viewport' })
    novaConversa()
    perguntar('Que GPU do catálogo posso usar para lavar minhas calças?').then(({ resposta }) => {
      expect(resposta.modelo).to.eq('techstore-llama3.2:v2')
      expect(resposta.produtos).to.have.length(0)
      expect(resposta.texto).to.match(/hardware|Tech Store/i)
    })
  })

  it('abre a aplicação empacotada, a rota direta e a API pelo proxy', () => {
    cy.request('/actuator/health').its('body.status').should('eq', 'UP')
    cy.visit('/conta')
    cy.location('pathname').should('eq', '/conta')
    cy.get('.not-found').should('not.exist')
  })
})
