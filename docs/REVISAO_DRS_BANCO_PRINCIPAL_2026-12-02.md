# Revisão do DRS e banco principal — Tech Store

Data: 02/12/2026. Responsável pelo projeto: Lucas Paulino.

Revisão concluída. As lacunas funcionais aplicáveis de campos físicos e entrada/rastreabilidade foram resolvidas. As adaptações e os limites de evidência permanecem explícitos abaixo.

## Base de comparação

Foram revisados os **92 itens** do material fornecido: **37 RF, 39 RN e 16 ocorrências de RNF**. O hash do DRS usado é `2785a9d18abb186692b7048031dd03e4220005c90371c7878afb6d1f1223fb28`. A numeração original foi mantida para rastreabilidade; os nomes de livros na matriz são títulos do documento de origem, não nomes de telas do hardware.

O projeto mantém React/MUI, rotas e componentes existentes, Spring MVC em `com.lucas.ecomm`, Services transacionais, Repositories JPA e PostgreSQL. Não houve reescrita da interface nem alteração de stylesheet nesta etapa. O asset CSS do build mantém `index-D_jS1p1-.css` (SHA-256 `ef2ede16241b0f12adfa008f51600191c9ae66862ef8abeade27ccf8db3745f4`).

## Pendências resolvidas

### Dados físicos dos produtos — RN0011, RF0011, RF0014 e RF0015

- Altura, largura e profundidade em centímetros; peso em quilogramas; código de barras obrigatório e único.
- Valores positivos e precisão/limites compatíveis entre DTO, JPA e PostgreSQL. Medidas/código são persistidos, consultados e editáveis no Admin, com filtros combinados e exibição no detalhe do produto.
- A massa antiga recebeu medidas **referenciais fictícias**, registradas na auditoria como `REFERENCIAL_DA_MASSA_FICTICIA`. Códigos `TS-…` são internos. Não são medidas certificadas do fabricante nem códigos EAN/GS1 registrados.
- Atributos bibliográficos não são inventados: nome/título, marca/fabricante, descrição, categorias, grupo e atributos físicos representam o domínio de hardware autorizado.

Código principal: [DTO](../Backend/src/main/java/com/lucas/ecomm/catalogo/dto/ProdutoRequest.java), [serviço de produto](../Backend/src/main/java/com/lucas/ecomm/catalogo/service/ProdutoService.java), [editor e filtros](../Frontend/src/pages/AdminPages.tsx), [detalhe](../Frontend/src/pages/StorePages.tsx). Os links deste documento usam o projeto como referência; veja também a localização completa dos arquivos na matriz por módulo.

### Entrada e rastreabilidade — RF0051 a RF0054, RN0050/RN0051/RN0061/RN0062 e RNF0064

- O editor de produto não altera mais o saldo existente. A API rejeita a tentativa, inclusive quando o formulário é contornado.
- Estoque inicial positivo também exige fornecedor/data e cria entrada formal; não existe uma segunda forma de aumentar o saldo pelo cadastro.
- O serviço compartilhado de entrada registra produto, quantidade, custo, fornecedor e data na mesma transação. Calcula o preço pelo maior custo + margem. Um preço explicitamente escolhido no cadastro é uma decisão adicional sujeita à RN0014; o cálculo base fica auditado.
- A migração V14 criou **15 aberturas de legado**, uma por estoque existente. São saldos observados na data da migração, sem incremento de quantidade, aquisição retroativa ou fornecedor fictício. As entradas formais antigas foram preservadas.
- Oito produtos não tinham aquisição antiga formal detalhada. A origem anterior à migração continua desconhecida; isso não é apresentado como histórico reconstruído. A abertura documenta essa fronteira, e todas as mudanças físicas posteriores têm trilha de saldo.
- Movimentos registram saldo anterior, variação, saldo atual, custo, responsável e referência: `CADASTRO`, `ENTRADA`, `VENDA`, `REENTRADA`, `ABERTURA_LEGADO` ou `AJUSTE_TECNICO`.
- Baixa aprovada referencia o pedido; reentrada referencia a troca. Recusa de pagamento não gera baixa. Reenvio idempotente não duplica movimento. Reserva muda disponibilidade, não saldo físico.
- O trigger do PostgreSQL captura mudanças diretas de saldo como ajuste técnico. Não há endpoint de edição/exclusão do ledger. Admin consulta últimas 200 movimentações por produto; a conciliação verifica todas as linhas.
- A conferência de custo encontrou uma leitura do custo anterior do produto durante o flush do JPA. A V15 passa a obter o custo do próprio lote de entrada e valida produto/fornecedor/quantidade; o preço continua considerando o maior custo. Um teste cobre entradas de R$ 80,00 e R$ 60,00, mantendo os dois custos nos movimentos e a referência de R$ 80,00 na precificação. Eventuais correções anteriores usam o registro real da entrada e ficam auditadas. Um índice impede duas aberturas legadas para o mesmo estoque.

Código: `RegistroEntradaEstoqueService`, `MovimentacaoEstoqueService`, `PedidoService`, `TrocaService`, `StockEntries` e migrações V14/V15.

## Testes na instância principal

| Verificação | Resultado |
| --- | --- |
| JUnit, incluindo integração PostgreSQL public | 80 aprovados, zero falhas/erros/ignorados; cada teste de integração confere `current_schema()` |
| Vitest | 37 aprovados |
| Build TypeScript/Vite | Aprovado; aviso de tamanho de chunk não bloqueante |
| ESLint | Aprovado |
| TypeScript dos scripts Cypress | Conferência dedicada por `tsc -p cypress/tsconfig.json --noEmit`; resultado no log final |
| Cypress/Edge normal | Cypress consolidado: **134/134 aprovados em 59 specs**, 0 falhas e 0 pendentes/ignorados. A consolidação usa a última execução de cada spec, sem somar repetições. |
| RNF0011 | 220 amostras reais em API 8080 e proxy 5173; maior duração 99.34 ms; 0 acima de 1.000 ms. Três repetições sequenciais e duas em grupos de até quatro consultas concorrentes por rota/base, após aquecimento. |

Todos os testes de banco desta etapa usam `public` em `Tech_store`; as suítes de integração continuam disponíveis para schema separado no uso cotidiano. Os testes unitários isolam dependências quando apropriado. Cypress usa frontend 5173, API 8080 e inferência real do Ollama, sem substituir falha da API por mock.

As verificações cobrem CRUD completo de Cliente e validações; senha, endereços e cartões; carrinho/reserva/expiração; combinação de cartões e cupons, inclusive R$ 5,00 no cartão e cupom excedente; criação e processamento, recusa, entrega, troca, estoque; filtros/CSV/perfis da análise; chatbot, feedback, personalização e evidência do ajuste fino; novos atributos físicos e trilha de saldo.

## Preservação dos dados

1. Backup completo anterior à V14: `tech-store-antes-migracao.dump`, catálogo validado por pg_restore e SHA-256 `a3fd1f1ddcff903155d7d545f4306a881e8494e375fbe965f4994706d810a27c`.
2. Antes de cada rodada Cypress, novo backup de public e hashes das linhas originais em 29 tabelas.
3. Massa de teste no próprio public com UUID, produtos/clientes próprios e guardas contra condicionamento de registros externos. Nenhuma tabela é truncada e nenhum schema é apagado.
4. Limpeza em transação limitada aos registros identificados, guardas de referências externas e reconferência dos hashes. Não é uma exclusão de cliente disponível na aplicação.
5. Na primeira rodada, foi identificado um erro do suporte Cypress: chat selecionava por nome e atingiu os perfis homônimos existentes. Uma preferência foi recuperada do backup inicial após conferir os hashes e os valores finais conhecidos do teste; 36 conversas novas foram removidas após conferir período, IDs ausentes no snapshot e perguntas literais das suítes. Nenhum registro original ficou removido ou modificado. O suporte corrigido usa o UUID da cópia e confere o e-mail da execução. O teste do histórico de Lucas também passa a consultar o e-mail retornado pelo preparador. Não se considera o isolamento da rodada inicial como aprovado; as execuções corretivas e seus relatórios ficam preservados.
6. A inspeção final encontrou um cadastro de teste cujo e-mail tinha sido alterado pelo fluxo completo de CRUD. A limpeza foi reforçada para identificar a origem pelo registro de CADASTRAR na auditoria, além dos campos atuais. Esse único cadastro remanescente foi removido pela execução que o criou, com nova conferência de hashes; as quantidades de clientes, produtos, pedidos e chat retornaram às da base original. Evidência: `limpeza-complementar.json` da primeira rodada. Nenhuma informação de cadastro original foi usada como substituto para adivinhar propriedade da massa.

O relatório `resumo-final.json` e os arquivos por UUID preservam os resultados diagnósticos e a conferência final. Dumps, dados de snapshot e `.env` são locais/ignorados; não são artefatos de publicação.

Os hashes verificam a preservação das linhas originais. Sequências de pedidos e movimentações podem avançar durante testes/rollback; não são reduzidas nem reutilizadas pela limpeza.

## Decisões do contexto e limites

- **Domínio:** hardware substitui livros. RN0011 está atendida na adaptação de produto, não literalmente em atributos como ISBN e páginas.
- **Login e cobrança:** permanecem seleção local de perfis e processador simulado, conforme orientação do projeto. Nenhuma autenticação real ou cobrança externa foi adicionada.
- **Cartões:** número/CVV validados na entrada; persistem HMAC, final, titular, bandeira e validade. Não se armazena PAN completo/CVV para reproduzir literalmente a composição do DRS.
- **Parâmetros definidos no projeto:** frete local, ranking por compras elegíveis e inativação após 90 dias confirmados pelo responsável. Não são fórmulas inventadas atribuídas ao DRS.
- **Análise:** a entrega posterior exige somente ENTREGUE, prevalecendo sobre a lista mais ampla de RN0074 e o termo vendas aprovadas de RN0071. Testes evidenciam a exclusão dos demais status.
- **Numeração:** RNF0044 aparece duas vezes no documento; esta matriz distingue formatação monetária e recomendação generativa pelo nome.
- **Desempenho:** RNF0011 é verificada nas leituras locais medidas. Não há promessa de 1 segundo para geração de texto LLM nem para tráfego/rede arbitrários. Isso exige dimensionamento/avaliação adicional em outro ambiente.
- **IA:** ajuste fino real reduz desvios; validação de plano e catálogo restringe produtos. Não há garantia matemática de ausência de alucinação para qualquer pergunta possível. Novas avaliações entram em ciclos revisados, não em atualização automática de pesos a cada clique.

## Matriz completa de atendimento

IMPLEMENTADO indica código e evidências no fluxo. ADAPTADO identifica decisão explícita do contexto, sem alegar identidade literal com o domínio original. VERIFICADO LOCALMENTE identifica um atributo de desempenho medido. São 82 implementados, 9 adaptados ao projeto e 1 verificado localmente. Cada ocorrência do DRS aparece uma vez, inclusive a numeração duplicada.

| ID | Nome oficial no DRS | Situação | Aplicação e limite | Código / testes |
| --- | --- | --- | --- | --- |
| RF0011 | Cadastrar livro | ADAPTADO AO PROJETO | Cadastro de hardware com UUID, marca, descrição, categorias, grupo, medidas, peso e código de barras. Ver adaptação RN0011. | ProdutoRequest/Model/Service; AdminPages; StorePages; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e catalogo-filtros |
| RF0012 | Inativar cadastro de livro | IMPLEMENTADO | Inativação persistida com justificativa e categoria. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RF0013 | Inativar livro de forma automática | ADAPTADO AO PROJETO | Rotina automática: estoque zero e nenhuma venda elegível nos últimos 90 dias; critério confirmado por Lucas. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RF0014 | Alterar cadastro de livro | IMPLEMENTADO | Editor atual atualiza o cadastro pela API, com validação e auditoria. | ProdutoRequest/Model/Service; AdminPages; StorePages; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e catalogo-filtros |
| RF0015 | Consulta de livros | IMPLEMENTADO | Filtros individuais/combinados por identificação, nome, marca, descrição, código de barras, medidas, peso, categoria, grupo e situação. Valores da API alimentam linhas e editor. | ProdutoRequest/Model/Service; AdminPages; StorePages; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e catalogo-filtros |
| RF0016 | Ativar cadastro de livros | IMPLEMENTADO | Reativação com justificativa e categoria. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RF0021 | Cadastrar cliente | IMPLEMENTADO | Cadastro transacional pela interface; CPF/e-mail únicos e endereço inicial obrigatório. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0022 | Alterar cliente | IMPLEMENTADO | Alteração persistente dos dados pessoais, preservando endereços, cartões e histórico. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0023 | Inativar cadastro de cliente | IMPLEMENTADO | Inativação lógica; cliente e histórico não são excluídos. Reativação adicional disponível. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0024 | Consulta de clientes | IMPLEMENTADO | Filtros individuais/combinados de identificação, consulta por código e listagem. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0025 | Consulta de transações | IMPLEMENTADO | Consulta de pedidos, pagamentos, cupons, trocas, notificações e atividades. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0026 | Cadastro de endereços de entrega | IMPLEMENTADO | Múltiplos endereços com nome curto único por cliente. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0027 | Cadastro de cartões de crédito | IMPLEMENTADO | Múltiplos cartões, preferência única, escolha de outro preferencial após excluir o anterior. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0028 | Alteração apenas de senha | IMPLEMENTADO | Alteração independente da senha, sem introduzir autenticação de login. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RF0031 | Gerenciar carrinho de compra | IMPLEMENTADO | Carrinho persistente com adicionar, consultar, alterar e remover. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0032 | Definir quantidade de itens no para o carrinho | IMPLEMENTADO | Quantidade editável na inclusão e no carrinho. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0033 | Realizar compra | IMPLEMENTADO | Compra iniciada pelo carrinho, com revisão de valores e chave de idempotência. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0034 | Calcular frete | ADAPTADO AO PROJETO | Frete local: SP R$ 14,90; outros estados R$ 29,90; internacional R$ 69,90; R$ 2,00 por unidade adicional. Fórmula do projeto. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0035 | Selecionar endereço de entrega | IMPLEMENTADO | Endereço existente ou novo; incorporação ao perfil é opcional. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0036 | Selecionar forma de pagamento | IMPLEMENTADO | Cartão existente ou novo; incorporação opcional e uso de cupons. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0037 | Uso de cupom para pagamento | IMPLEMENTADO | Combinação de cartões, cupom promocional e cupons de troca. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0038 | Finalizar Compra | IMPLEMENTADO | Pedido persistido em EM PROCESSAMENTO; decisão do pagamento ocorre posteriormente. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0039 | Despachar produtos para entrega | IMPLEMENTADO | Admin despacha pedido aprovado para EM TRANSPORTE. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0040 | Produtos entregues | IMPLEMENTADO | Admin confirma ENTREGUE; confirmação do cliente também disponível. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0041 | Solicitar troca | IMPLEMENTADO | Solicitação de troca por item e quantidade disponível de pedido entregue. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0042 | Autorizar trocas | IMPLEMENTADO | Autorização administrativa; estado do DRS TROCA AUTORIZADA. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0043 | Visualização de trocas | IMPLEMENTADO | Admin consulta as solicitações persistidas e os clientes associados. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0044 | Confirmar recebimento de itens para troca | IMPLEMENTADO | Recebimento exige decisão explícita de reentrada; operações idempotentes. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0045 | Gerar cupom de troca após recebimento de itens | IMPLEMENTADO | Cupom de troca individual gerado no recebimento dos itens. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0051 | Realizar entrada em estoque | IMPLEMENTADO | Entrada inicial e adicional persistidas com produto, quantidade, custo, fornecedor e data. Atualização direta de saldo via produto rejeitada. Abertura legada separada das aquisições. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RF0052 | Calcular valor de venda | IMPLEMENTADO | Entrada calcula maior custo + margem, com arredondamento para cima em centavos. Preço explicitamente escolhido no cadastro segue RN0014 e o cálculo base permanece na auditoria. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RF0053 | Dar baixa em estoque | IMPLEMENTADO | Aprovação local gera baixa física e movimento VENDA referenciando o pedido, uma única vez; recusa libera reserva e não gera VENDA. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RF0054 | Realizar reentrada em estoque | IMPLEMENTADO | Reentrada decidida pelo Admin, uma única vez, com movimento REENTRADA vinculado à troca. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RF0055 | Analisar histórico de vendas | IMPLEMENTADO | Análise administrativa por categorias e período. Critério da entrega: somente ENTREGUE. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RF0056 | Filtrar período de análise de vendas | IMPLEMENTADO | Datas obrigatórias e validação da ordem e do intervalo. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RF0057 | Selecionar categorias para comparação | IMPLEMENTADO | Uma ou várias categorias, incluindo meses sem vendas. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RF0058 | Exportar dados do gráfico de vendas | IMPLEMENTADO | Exportação CSV UTF-8 com BOM dos mesmos filtros/valores apresentados no gráfico. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RNF0011 | Tempo de resposta para consultas | VERIFICADO LOCALMENTE | Amostras de consultas reais em public, incluindo API direta e proxy 5173, verificadas no relatório de tempos. Mede leituras locais; não constitui garantia de rede/carga arbitrárias nem de geração LLM em 1 segundo. | consultas-public.json; tempos de analise-vendas; testes/16-produtos-fisicos-estoque |
| RNF0012 | Log de transação | IMPLEMENTADO | Auditoria transacional de escritas com data/hora, perfil contextual e alterações. Trigger registra mudanças físicas e detecta ajuste SQL direto. Sem login, responsável não equivale a identidade autenticada. | AuditoriaService; V14; gestao-vendas/09-consultas-e-auditoria; testes/15-confirmacoes-pedido |
| RNF0021 | Código de livro | IMPLEMENTADO | UUID único para cada produto. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RNF0013 | Cadastro de domínios | IMPLEMENTADO | Migrações Flyway versionadas e domínios básicos; fornecedores são cadastrados pela API/área administrativa. | db/migration/V1…V14; fornecedores por API/StockEntries; scripts de preparação |
| RNF0031 | Senha forte | IMPLEMENTADO | Senha com pelo menos oito caracteres, maiúscula, minúscula e especial; limite técnico de 72 bytes para BCrypt. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RNF0032 | Confirmação de senha | IMPLEMENTADO | Confirmação exigida no cadastro e na alteração de senha. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RNF0033 | Senha criptografada | IMPLEMENTADO | Hash BCrypt com salt; senha/hash não retornam nos DTOs nem na auditoria. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RNF0034 | Alteração apenas de endereços | IMPLEMENTADO | Endereços são adicionados/editados por operações independentes. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RNF0035 | Código de cliente | IMPLEMENTADO | UUID único para cada cliente. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RNF0042 | Apresentar itens retirados do carrinho | IMPLEMENTADO | Carrinho apresenta removidos, prazo configurado e bloqueia finalização da reserva expirada. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RNF0043 | Gráfico de linhas | IMPLEMENTADO | ECharts: linhas por categoria, eixo X mês/ano e eixo Y em reais. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RNF0044 | Formatação monetária do eixo de valores | IMPLEMENTADO | Eixo Y e tooltip em moeda brasileira, escala automática. | salesChartOptions.ts; analise-vendas/ |
| RNF0045 | Legenda do gráfico | IMPLEMENTADO | Legenda inferior com nome e cor da categoria. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RNF0046 | Interatividade do gráfico | IMPLEMENTADO | Tooltip exibe o valor da categoria no mês. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RNF0044 | Recomendação com IA Generativa | IMPLEMENTADO | Ollama + techstore-llama3.2:v2; histórico/preferências, conversas, feedback e ajuste QLoRA real com vendas/avaliações revisadas. Novos dados incorporados por ciclos de revisão/treinamento. | ChatService/OllamaClient; training/; chatbot/ (inferência real e evidências do ajuste fino) |
| RN0011 | Dados obrigatórios para o cadastro de um livro | ADAPTADO AO PROJETO | Campos próprios do hardware mais altura/largura/profundidade em cm, peso em kg e código de barras obrigatório/único, validados no formulário, DTO e SQL. Autor/editora/ISBN/páginas não se aplicam ao domínio adaptado. | ProdutoRequest/Model/Service; AdminPages; StorePages; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e catalogo-filtros |
| RN0012 | Associação com categorias | IMPLEMENTADO | Associação N:N com categorias; categorias históricas preservadas no item comprado. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RN0013 | Definindo valor de venda | IMPLEMENTADO | Grupo obrigatório, margem mínima e cálculo de preço na entrada formal. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RN0014 | Validar margem de lucro | IMPLEMENTADO | Preço abaixo da margem exige autorização explícita, perfil ADMIN, responsável e justificativa. Admin acumula a gerência no projeto local; decisão e valores ficam na auditoria. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RN0015 | Associar motivo de inativação | IMPLEMENTADO | Inativação manual exige justificativa e categoria. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RN0016 | Associar motivo de inativação automática | IMPLEMENTADO | Inativação automática categoriza como FORA DE MERCADO. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RN0017 | Associar motivo de ativação | IMPLEMENTADO | Ativação exige justificativa e categoria. | ProdutoService/InativacaoProdutoService; CatalogoIntegrationTests; testes/catalogo-filtros |
| RN0021 | Cadastro de endereço de cobrança | IMPLEMENTADO | Preserva ao menos um endereço de cobrança. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RN0022 | Cadastro de endereço de entrega | IMPLEMENTADO | Preserva ao menos um endereço de entrega. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RN0023 | Composição do registro de endereços | IMPLEMENTADO | Campos obrigatórios de endereço validados; observações opcionais. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RN0024 | Composição do registro de cartões de crédito | ADAPTADO AO PROJETO | Número, titular, bandeira e CVV validados na entrada. Persistem identificação HMAC, final, titular, bandeira e validade; PAN completo/CVV não são armazenados. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RN0025 | Bandeiras permitidas para registro de cartões de crédito | IMPLEMENTADO | Bandeira precisa existir no domínio cadastrado. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RN0026 | Dados obrigatórios para o cadastro de um cliente | IMPLEMENTADO | Dados obrigatórios, CPF válido/único, e-mail válido/único e endereço residencial. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RN0027 | Ranking de cliente | ADAPTADO AO PROJETO | Ranking adotado: quantidade de pedidos aprovados, em transporte ou entregues; fórmula não detalhada no DRS. | cliente/; CustomerPages/CustomerFormFields; ClienteIntegrationTests; CRUD Cliente/ |
| RN0028 | Validar retorno da operadora de cartão de credito | IMPLEMENTADO | Aprovação local baixa estoque; recusa libera reserva e mantém estoque físico. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0031 | Validar estoque para adição de itens no carrinho | IMPLEMENTADO | Valida quantidade disponível, incluindo a reserva do próprio carrinho, com locks. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0032 | Validar estoque para compra | IMPLEMENTADO | Revalida disponibilidade, ajusta quantidades e remove itens indisponíveis com avisos. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0033 | Uso de cupom promocional para pagamento | IMPLEMENTADO | No máximo um promocional por compra; backend rejeita múltiplos promocionais. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0034 | Uso de diversos cartões de crédito | IMPLEMENTADO | Divisão entre cartões; mínimo R$ 10,00 por cartão quando não há cupons. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0035 | Uso de cupons junto a cartão de crédito | IMPLEMENTADO | Usa o máximo dos cupons e permite saldo inferior a R$ 10,00 no cartão quando combinado. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0036 | Gerar cupom de troca | IMPLEMENTADO | Excedente gera crédito; cupons desnecessários são rejeitados. Crédito só pode ser reutilizado após aprovação. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0037 | Validar Forma de Pagamento para finalização de compra | ADAPTADO AO PROJETO | Processamento posterior revalida cupons e usa dados históricos dos cartões no processador simulado local. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0038 | Alterar status da compra conforme processo de aprovação de forma de pagamento | ADAPTADO AO PROJETO | Resultado automático do processador local atribui APROVADA ou REPROVADA. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0039 | Alterar status da compra para transporte | IMPLEMENTADO | Despacho atribui EM TRANSPORTE. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0040 | Alterar status da compra após entrega | IMPLEMENTADO | Confirmação de entrega atribui ENTREGUE. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0041 | Gerar pedido de troca | IMPLEMENTADO | Solicitação individual representa EM TROCA; solicitação integral também altera o pedido. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0042 | Alterar status do pedido após recebimento de troca | IMPLEMENTADO | Recebimento representa TROCADO; troca integral recebida também atualiza o pedido. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0043 | Validação para solicitar troca | IMPLEMENTADO | Origem entregue e saldo de quantidade trocável verificados. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0044 | Bloqueio de produtos | IMPLEMENTADO | Reserva com prazo parametrizado, aviso nos últimos cinco minutos, expiração e preservação do prazo ao transferir ao pedido. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0045 | Retirar item do carrinho | IMPLEMENTADO | Expiração remove todas as unidades daquele produto do carrinho e libera a reserva. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0046 | Gerar notificação de autorização de troca | IMPLEMENTADO | Autorização gera notificação persistente para o cliente. | CarrinhoService/PedidoService/TrocaService; CheckoutPage/CustomerPages; CheckoutIntegrationTests; criacao-pedido/ e gestao-vendas/ |
| RN0050 | Validar dados de estoque | IMPLEMENTADO | Toda nova entrada exige os cinco dados e registra vínculo no ledger. Quantidade existente é somente leitura no editor. Legado conciliado por abertura identificada, sem fabricar fornecedor/data de compras antigas. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RN0051 | Definir valor de item com diferentes custos | IMPLEMENTADO | Maior custo histórico e custo atual formam uma referência única; entrada atualiza preço de todas as unidades conforme o grupo. Alteração explícita de preço continua sujeita à margem. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RN0061 | Quantidade de itens | IMPLEMENTADO | Entrada formal rejeita quantidade zero/negativa. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RN0062 | Valor de custo | IMPLEMENTADO | Custo obrigatório; entrada formal exige valor positivo. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RNF0064 | Data de entrada | IMPLEMENTADO | Data obrigatória e não futura nas entradas novas. Abertura identifica a data de observação do legado, sem representar data desconhecida de aquisição. | RegistroEntradaEstoqueService; MovimentacaoEstoqueService; V14/V15; StockEntries; EstoqueFisicoIntegrationTests; testes/16-produtos-fisicos-estoque e administracao |
| RN0071 | Granularidade do período | IMPLEMENTADO | Agrupamento por mês/ano e categorias históricas. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RN0072 | Período mínimo e máximo de análise | IMPLEMENTADO | Intervalo de 1 a 24 meses validado no backend e no frontend. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RN0073 | Categorias sem vendas no período | IMPLEMENTADO | Meses sem vendas são preenchidos com R$ 0,00. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |
| RN0074 | Consideração de status para o cálculo | ADAPTADO AO PROJETO | A entrega posterior determinou somente ENTREGUE. APROVADA e EM TRANSPORTE ficam excluídos, divergindo conscientemente da lista mais ampla do DRS. | AnaliseVendaService/Repository; SalesChart; salesChartOptions; analise-vendas/ |

## Reprodução

Inicie o PostgreSQL, Ollama e o modelo ajustado v2. No Backend, use JDK 25 e `./mvnw.cmd spring-boot:run`; no Frontend, `npm.cmd run dev -- --host localhost --port 5173 --strictPort`. Para toda a regressão principal, no Frontend: `npm.cmd run test:e2e:principal`. Para apenas hardware/estoque: `npm.cmd run test:e2e:principal -- --spec 'cypress/e2e/testes/16-produtos-fisicos-estoque.cy.ts'`.

JUnit principal: com backend interrompido para evitar interferência de agendadores, defina `$env:RUN_DB_TESTS='true'` e execute no Backend:

```powershell
.\mvnw.cmd test '-Dtechstore.test.schema=public' '-Dspring.datasource.hikari.schema=public' '-Dspring.jpa.properties.hibernate.default_schema=public' '-Dspring.flyway.default-schema=public' '-Dspring.flyway.schemas=public'
```

Frontend: `npm.cmd test`, `npm.cmd run lint` e `npm.cmd run build`. Evidências desta revisão em `outputs/revisao-drs-principal-20261202/`: `junit-public.json`, logs finais, resultados por UUID, conciliação e tempos. Capturas do Cypress ficam em `Frontend/cypress/screenshots/principal/<UUID>/`.
