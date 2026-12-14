import { defineConfig } from 'cypress'
import { criarCypressConfig } from './cypress.config.ts'

const config = criarCypressConfig(false, true)

export default defineConfig({
  ...config,
  e2e: {
    ...config.e2e,
    baseUrl: 'http://127.0.0.1:4173',
    specPattern: [
      'cypress/pacote/instalacao.cy.ts',
      'cypress/e2e/CRUD Cliente/00-cliente-crud-completo.cy.ts',
      'cypress/e2e/gestao-vendas/00-venda-completa.cy.ts',
    ],
  },
  video: false,
  screenshotsFolder: 'cypress/screenshots/pacote',
})
