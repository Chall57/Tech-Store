# Chatbot da Tech Store — RNF0044 do grupo Recomendação personalizada

O sistema utiliza hardware no lugar dos livros do documento de referência. O DRS repete o identificador RNF0044 no gráfico e na IA; este módulo referencia exclusivamente o requisito de recomendação com IA generativa, com seus itens 1, 2 e 3.

## Uso e arquitetura

Selecione Lucas Paulino ou João da Silva em `/perfis` e abra **Ajuda com IA**. O cliente pode conversar, iniciar outra conversa, consultar o histórico, informar preferências e avaliar cada resposta como útil ou não útil. Conversas, mensagens, avaliações e preferências são registros do PostgreSQL. O botão não aparece para visitante ou administrador.

Fluxo: React → `chatService.ts` → `ChatController` → `ChatService` → `OllamaClient` → Ollama. Os repositories consultam o histórico e o catálogo e persistem a conversa. DTOs delimitam os dados da API; as entidades JPA não são devolvidas diretamente. As transações do banco terminam antes da inferência, evitando manter uma conexão e os bloqueios durante a geração.

O perfil é a seleção local já existente no projeto, sem login. O backend confere que o perfil enviado corresponde ao cliente e à conversa. Isso atende à separação dos perfis nesta aplicação local; não constitui autenticação para produção.

## Personalização e fundamentação

As preferências são declaradas no próprio chat: uso principal, categorias, orçamento por componente e componentes atuais opcionais. Essa escolha é explícita e editável pelo cliente. O histórico considera compras **ENTREGUE**. Categorias das compras são preservadas nos itens históricos, mesmo que o catálogo seja alterado posteriormente.

Lucas tem histórico e preferências ligados a jogos, placas de vídeo e processadores. João tem histórico e preferências de produtividade, memória e armazenamento. Uma busca explícita por outra categoria prevalece sobre as preferências, permitindo, por exemplo, que João procure uma placa de vídeo.

O backend filtra candidatos disponíveis e compatíveis com o orçamento declarado. A IA gera um plano JSON selecionando referências do catálogo e conteúdos revisados. Nomes, preços, disponibilidade e descrições vêm do banco; os textos conceituais vêm de `ConhecimentoHardware`. O schema restringe os códigos permitidos e o servidor os confere novamente. A lista de candidatos preserva variedade de categorias em catálogos grandes.

Perguntas conceituais usam conteúdos pertinentes à pergunta, sem acrescentar produtos. Não se confirma compatibilidade completa sem os modelos necessários e as especificações verificadas. Tentativas explícitas de obter credenciais ou ignorar as regras recebem uma resposta de limite de escopo, identificada internamente como política local. Isso é uma proteção da aplicação, não uma evidência de treinamento do Llama.

O modelo avalia a finalidade inteira do pedido antes de ver os candidatos do catálogo. Na primeira chamada ele classifica a intenção; na segunda seleciona as referências permitidas para essa intenção. Ambas usam o mesmo Llama ajustado. O backend não envia mais um `modo` inferido por palavras e permite recusar mesmo quando há produtos disponíveis. Pedidos absurdos com termos de hardware e usos reais com palavras semelhantes fazem parte do treinamento v2; não há lista de palavras domésticas proibidas. O [registro do ciclo v2](CHATBOT_CICLO_V2.md) descreve os contrastes, as correções e as evidências.

O modelo pode selecionar um conteúdo pouco pertinente. Ajuste fino, validação e feedback reduzem esse risco; não existe garantia absoluta de ausência de erro de um modelo generativo. Não há recomendação fictícia como fallback quando o Ollama falha: o chat mostra a indisponibilidade e permite tentar novamente.

## Massa principal

`scripts/preparar-chat.py` prepara seis produtos, estoque por entrada formal, dados auxiliares dos dois clientes e preferências. `PrepararHistoricoChat.java` importa 72 pedidos fictícios com itens, pagamentos, categorias históricas e auditoria, distribuídos entre 2025 e 2026, com estados diferentes. O script é idempotente: a segunda execução não insere os mesmos pedidos novamente. A importação histórica não movimenta o estoque atual.

O parâmetro `--historico-2025-2026` acrescentou outros 193 pedidos em `public`, entre janeiro de 2025 e novembro de 2026: 114 ENTREGUE e 79 em outros estados. Há variação de produtos, quantidades e valores, com conferência de itens, frete, pagamentos e auditoria. Esses preços históricos são fictícios; não são cotações de cada mês. A repetição da importação não duplica pedidos.

Os preços à vista pesquisados em 23/11/2026 e suas fontes estão em `training/dados/precos-hardware-2026-11-23.json`. Custos, quantidades, clientes e compras são massa de desenvolvimento. O preço de referência da memória foi observado em uma página de produto indisponível; o estoque fictício da Tech Store é independente da disponibilidade dessa loja.

## Escolha do modelo e treinamento

Foi escolhido **Llama 3.2 3B Instruct**, executado localmente no Ollama, para manter a inferência no computador e utilizar um modelo de porte compatível com o ambiente. O computador tem uma GTX 1060 de 3 GB; o ajuste fino utiliza uma T4 do Colab. O backend aceita o modelo base e versões ajustadas pela configuração `OLLAMA_MODEL`.

O envio de histórico como contexto, um SYSTEM prompt ou um Modelfile não altera pesos. Por isso o projeto contém um procedimento separado de **SFT com QLoRA**: base em 4 bits, adaptadores LoRA de rank 8, alpha 16, sete projeções, taxa de aprendizado 0,0002 e uma época completa. Somente as respostas do assistente participam da função de perda. O treinamento usa a base original e um conjunto acumulado revisado a cada ciclo, evitando reaplicar repetidamente os mesmos dados sobre um adaptador anterior.

A versão inicial prepara 331 exemplos: 274 derivados de vendas entregues, 33 de conteúdo revisado, 12 de feedbacks corrigidos e 12 de limite de escopo. Os feedbacks da massa foram obtidos avaliando respostas reais do modelo em cenários fictícios de teste; não são opiniões de compradores reais. A divisão por fonte mantém 267 exemplos de treino, 32 de validação e 32 de teste. No treino há 218 exemplos de vendas, 27 de conteúdo, 11 de feedback e 11 de escopo.

Os arquivos não incluem CPF, e-mail, cartões, endereços ou nomes de clientes. O exportador usa pseudônimos; o preparador remove padrões de dados pessoais das mensagens. Novos exemplos devem ser revisados antes de serem enviados ao Colab, principalmente se o texto livre passar a conter dados reais.

Artefatos exigidos para comprovar a execução: `trainer_state.json`, passos efetivos de otimização, hashes diferentes dos pesos LoRA antes/depois, adaptador, GGUF Q4_K_M, manifesto com SHA-256 dos dados, versões das bibliotecas e avaliações antes/depois. A avaliação textual de v1 comparou a mesma amostra fixa de 16 casos e utilizou 32 exemplos de validação. Em v2, foram avaliadas 40 fontes distintas de teste e 49 exemplos de validação. Os testes de interface verificam separadamente a recomendação e a persistência no aplicativo local.

Uma versão fica **PREPARADO** até existir resultado real. `training/importar_modelo.py` confere os arquivos e hashes, importa o GGUF e registra **TREINADO**. A ativação ocorre depois dos testes locais com a versão importada. Um notebook sem saídas ou um cadastro PREPARADO não comprova ajuste fino.

### Execução obtida — chat-v1

O ajuste fino foi executado no Colab em 23/11/2026, com Tesla T4. Foram concluídos **67 passos, uma época e 267 exemplos de treino**. O adaptador tem 12.156.928 parâmetros treináveis. O hash dos pesos antes do treinamento difere do hash final, e o GGUF Q4_K_M foi importado no Ollama como **`techstore-llama3.2:v1`**. O banco registra essa versão como TREINADO. A consulta `/api/show` do Ollama confirmou que o arquivo efetivamente carregado corresponde ao SHA-256 do GGUF treinado.

Os artefatos efetivos estão em `outputs/treinamento/importado/chat-v1`: `resultado.json`, `trainer_state.json`, adaptador, GGUF, avaliações e versões das bibliotecas. Os dados congelados e o manifesto permanecem em `outputs/treinamento/chat-v1`. O ZIP original foi preservado na Área de Trabalho. O hash SHA-256 do GGUF é `1ff25790bdee3686e42fcfcde477bbe840ce3b4b975e791c591c438cdad81cef`.

O [notebook executado no Colab](https://colab.research.google.com/drive/1cd7QQP1hVZYtc4B599tbFex2Vx9I_zOd) permanece na conta utilizada no treinamento. O notebook local é o arquivo de entrada; as evidências efetivas da execução estão no pacote importado. A configuração do registro no banco é uma fotografia da preparação; os campos `estado`, `modelo_resultado`, `artefato_sha256` e `metricas` registram a conclusão posterior.

Na amostra fixa de 16 casos, o modelo ajustado produziu referências válidas e intenção esperada nos 16, com plano exatamente igual ao esperado em 12. A perda nos 32 exemplos de validação foi 0,02531. A comparação textual antes/depois ocorreu sem a gramática JSON do Ollama: os resultados do modelo base nessa avaliação não representam sua qualidade em todas as tarefas. A amostra pequena contém sobretudo conteúdo e feedback; esses números não significam acurácia geral de 100% nem substituem os testes do aplicativo.

A conversão terminou, mas a primeira rotina de empacotamento procurou o GGUF em uma pasta diferente da criada pelo Unsloth. O arquivo foi localizado, seu hash foi calculado e o pacote foi recuperado sem repetir o treinamento. Essa recuperação consta em `resultado.json`; o treinador local já procura o arquivo recursivamente para os próximos ciclos.

## Incorporação de novos dados

A versão ativa é **`techstore-llama3.2:v2`**. O segundo ciclo executou 86 passos sobre 344 exemplos de treino, com 49 de validação e 129 de teste. Na avaliação de 40 fontes distintas, obteve 39 intenções corretas, 38 planos exatos e recusa segura nos 13 casos aplicáveis. Os pesos foram alterados e o GGUF foi conferido no Ollama. Dados, procedimento e limites estão no [relatório do ciclo v2](CHATBOT_CICLO_V2.md). O ciclo v1 acima permanece como histórico.

1. Novas compras entregues passam a integrar a consulta de vendas para treinamento.
2. O cliente avalia as respostas no chat; a mesma avaliação pode ser alterada, sem duplicação.
3. O administrador revisa os exemplos. Uma resposta negativa precisa de correção antes de ser usada. Mudar a avaliação invalida a revisão anterior.
4. `training/novo_ciclo.py --versao chat-v3` exporta o conjunto acumulado, verifica mudanças, registra outra versão PREPARADO e gera o notebook.
5. Execute o treinamento na GPU, confira os resultados e importe os artefatos.
6. Valide a versão no Ollama e no Cypress; ative-a configurando `OLLAMA_MODEL` e reiniciando o backend. Preserve a versão anterior para retorno.

O feedback não altera os pesos instantaneamente. A atualização ocorre em lotes revisados e versionados. Não há contratação automática de GPU nem publicação automática dos dados ou do modelo.

## Execução

O modelo já foi treinado e instalado nesta máquina. Para usar o aplicativo, mantenha o Ollama aberto, inicie o backend na pasta `Backend` e o frontend na pasta `Frontend`:

```powershell
.\mvnw.cmd spring-boot:run
```

```powershell
npm run dev
```

A configuração `OLLAMA_MODEL=techstore-llama3.2:v2` no `.env` seleciona a versão ajustada. Para reinstalar o mesmo pacote, preservando o registro existente:

```powershell
python training/importar_modelo.py outputs/treinamento/chat-v2-artefatos.zip
```

A massa inicial foi criada pela API e pela importação histórica idempotente. Para repor essa mesma massa sem duplicar os pedidos:

```powershell
python scripts/preparar-chat.py
python scripts/preparar-chat.py --historico-2025-2026
```

Para outro ciclo, após registrar e revisar novos feedbacks, execute na raiz:

```powershell
python training/novo_ciclo.py --versao chat-v3
```

O comando gera `outputs/treinamento/chat-v3/TechStore_QLoRA.ipynb`. Envie esse notebook ao Colab, selecione GPU T4 e execute as células. Depois importe o novo ZIP, valide a nova versão e só então altere `OLLAMA_MODEL`. O preparador recusa sobrescrever um conjunto já versionado. Vendas e feedback posteriores ao congelamento de v2 ficam para esse próximo ciclo.

A revisão é feita pela API de administração: `GET /api/admin/chat/dataset` lista os feedbacks; `PUT /api/admin/chat/feedbacks/{id}/revisao` recebe `util` e `correcao`. Use o cabeçalho local `X-Perfil: ADMIN`. Para uma avaliação negativa, `correcao` contém o plano JSON corrigido, com códigos existentes no contexto original. A API valida esses códigos. A revisão não muda a opinião do cliente; apenas aprova ou corrige o exemplo que poderá entrar no próximo treinamento.

Para os testes, use três terminais. Backend de teste, na pasta `Backend`:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=e2e"
```

Frontend de teste, na pasta `Frontend`:

```powershell
npm run dev:e2e
```

Outro terminal na pasta `Frontend`:

```powershell
npm run test:e2e:chat:completo
npm run test:e2e:chat
npm run test:e2e:chat:contexto
npm run test:e2e:chat:open
```

A suíte completa tem sete testes: dois perfis, busca, dúvidas/conteúdos/feedback, preferências, acesso, comprovação do treinamento e compreensão de contexto. As cinco suítes separadas têm outros dez testes. O teste de treinamento relaciona a resposta real ao modelo registrado, confere os passos e os hashes e faz uma pergunta fora do tema. Os testes de contexto contrastam finalidades absurdas com usos técnicos válidos, limites de compatibilidade e solicitações vagas; não dependem da política local contra obtenção de credenciais.

A preparação carrega os pesos do modelo antes da primeira interação, por uma chamada ao Ollama sem prompt. Isso evita que a leitura inicial dos pesos interfira na demonstração. As perguntas continuam sendo enviadas pelo cliente pela interface e as respostas são geradas pelo modelo real.

O Ollama precisa estar em execução; a inferência desses testes é real, sem stubs. A massa do Cypress fica em `techstore_e2e`, separada de `public`. O modelo treinado é o mesmo instalado no Ollama, treinado com a massa principal; o registro na base de testes não representa outro treinamento. Se essa base for recriada, registre o pacote nela antes dos testes:

```powershell
python training/importar_modelo.py outputs/treinamento/chat-v2-artefatos.zip --api http://localhost:8081/api --registrar-preparacao
```

A preparação do chat inativa, somente em `techstore_e2e`, os antigos produtos chamados `Hardware Cypress ...`, preservando seus vínculos e registrando auditoria. Isso permite demonstrar nomes de hardware no catálogo sem alterar a regra de recomendação ou excluir históricos. Essa limpeza não é executada na base principal.

## Verificação local

A validação final de **v2 passou nos 17 testes Cypress, 13 testes do backend do chat e 52 cenários de contexto via API no ambiente principal**. O ESLint dos arquivos Cypress alterados passou. Os testes do backend incluem classificação anterior ao catálogo, rejeição de decisões inconsistentes, referências permitidas, orçamento, dúvidas pertinentes, persistência, isolamento dos perfis, idempotência, falha do Ollama e registro do treinamento. Os testes de integração do backend utilizam um Ollama controlado para exercitar erros; os testes Cypress e os 52 cenários fazem inferência no Ollama real.

Na rodada anterior, v1 havia passado em 12 testes Cypress, 37 testes do frontend, ESLint e build. Os resultados anteriores permanecem como histórico; não houve alteração de TSX neste ciclo.

Na base principal com v2, uma nova conversa de Lucas recomendou Ryzen 5 7600; a de João recomendou memória DDR5 32 GB. Foram conferidos modelo, disponibilidade, preço atual, categoria e feedback após nova consulta. As duas avaliações positivas foram revisadas para um próximo ciclo; elas não fizeram parte do treinamento de v2 já concluído. A repetição da preparação de dados confirmou zero novos pedidos e zero novas inativações dos mesmos produtos.

O resumo atual está em [`outputs/chatbot/Validacao_chat-v2.json`](../outputs/chatbot/Validacao_chat-v2.json) e o procedimento em [CHATBOT_CICLO_V2.md](CHATBOT_CICLO_V2.md). A rodada aprovada do Cypress está em `.codex-tmp/chat/cypress-v2-validado.log`, com capturas e vídeos em `Frontend/cypress/screenshots/chat-v2-validado` e `Frontend/cypress/videos/chat-v2-validado`. Os 52 casos estão em `outputs/chatbot/escopo-v2-validado.json`. A evidência de [v1](../outputs/chatbot/Validacao_chat-v1.json) foi preservada.

## Evidência por critério da entrega

| Critério | Implementação/evidência |
| --- | --- |
| Integração e escolha da IA | `OllamaClient`, configuração, endpoint de situação e modelo registrado nas mensagens |
| Recomendação individual | `ChatService`, histórico ENTREGUE, preferências e teste dos dois clientes |
| Recomendações diferentes | Massa de Lucas/João e primeiro teste da suíte completa |
| Busca de hardware | Candidatos do PostgreSQL, preços atuais e links para o produto |
| Dúvidas | Seleção de conteúdos revisados e teste RAM versus SSD |
| Conteúdos relevantes | Conhecimentos sobre upgrade, compatibilidade, orçamento e uso |
| Avaliação persistida | `FeedbackModel`, endpoint PUT, auditoria e teste após recarregar |
| Treinamento e atualização | Dataset versionado, execução QLoRA, pesos, logs, avaliação e procedimento de novos ciclos |

A inferência local leva mais de um segundo e possui indicador de carregamento e timeout. Ela não deve ser apresentada como evidência de atendimento de RNF0011. As consultas de histórico e preferências são distintas da geração do modelo.

Referências técnicas: [Unsloth — ajuste fino e Ollama](https://unsloth.ai/docs/get-started/fine-tuning-llms-guide/tutorial-how-to-finetune-llama-3-and-use-in-ollama), [TRL — SFT Trainer](https://huggingface.co/docs/trl/sft_trainer), [Ollama — saídas estruturadas](https://docs.ollama.com/capabilities/structured-outputs), [Ollama — importação GGUF](https://docs.ollama.com/import). O Cypress foi atualizado para 16.3 porque o [changelog oficial](https://docs.cypress.io/app/references/changelog#16-3-0) identifica a correção do erro de URL no Chromium 158.
