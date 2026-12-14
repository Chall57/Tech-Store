# Chatbot — ciclo chat-v2

## Finalidade

Reconhecer a finalidade de uma pergunta inteira. Uma peça de computador não deve ser recomendada para executar tarefas domésticas, alterar propriedades físicas ou realizar uma promessa impossível. O uso de termos técnicos, isoladamente, não torna a pergunta pertinente. Usos técnicos plausíveis devem continuar aceitos, inclusive quando mencionam livros, lavanderia, jogos ou cenas fictícias.

O modelo escolhe entre recomendar, buscar, explicar, pedir esclarecimento e recusar. A aplicação não adicionou uma lista de palavras domésticas ou absurdas proibidas. Também removeu os bloqueios antigos por temas como futebol: recomendar hardware para jogar futebol no PC é uma solicitação válida. A proteção local contra pedidos explícitos de credenciais ou instruções internas permanece separada dessa decisão semântica.

## Correção da causa

O contrato anterior podia obrigar o modelo a devolver um produto quando encontrava palavras como “recomende” e “computador”. A classificação lexical deixou de ser enviada como `modo` à IA. A primeira correção ofereceu ramos JSON independentes: recomendação/busca com produtos válidos, dúvida com conteúdo verificado e recusa/esclarecimento sem compras.

Na primeira rodada local com v2, 47 de 52 perguntas passaram. As cinco falhas incluíram uma dúvida legítima sobre compatibilidade, dois pedidos vagos, uma função absurda para DDR5 e um uso de computador para gestão de lavanderia. Acrescentar mais instruções ao mesmo pedido não resolveu todos os casos; esse experimento foi descartado.

A inferência foi então dividida em duas chamadas ao mesmo modelo ajustado. Na primeira, `OllamaClient.CLASSIFICACAO` solicita somente a intenção da pergunta inteira, sem catálogo, histórico de compras ou preferências que possam induzir uma compra. Perguntas anteriores, quando existentes, ajudam a resolver referências. Na segunda, a IA recebe o contexto de personalização e seleciona referências dentro da intenção decidida na primeira. O esquema limita a seleção; o backend confere a consistência. Não há classificação temática por expressões regulares.

As duas chamadas compartilham o limite total de tempo e usam a mesma janela de 4.096 tokens, evitando reconfigurar o Ollama a cada etapa. A resposta final do modelo continua registrada em `plano_modelo`; conversas e avaliações mantêm o formato anterior. Se faltarem candidatos ou conteúdos verificados para uma intenção válida, solicita-se esclarecimento, sem inventar informações.

A regressão também encontrou um erro na recuperação de conteúdo: o padrão reconhecia “compatível”, mas não “compatibilidade”. O conteúdo de compatibilidade passou a ser recuperado nas duas formas, com teste unitário das duas perguntas. Trata-se de busca de conhecimento de hardware, separada da classificação de escopo feita pela IA.

O teste de conteúdos sobre upgrade identificou outra distinção necessária: sugerir orientações e temas de estudo sobre hardware é uma dúvida informativa, não um pedido de compra. Essa distinção foi explicitada na classificação e validada pela interface, mantendo o teste que encontrou a falha.

O ajuste fino aprende as cinco intenções e as seleções esperadas; a separação das etapas reduz a interferência do catálogo sobre essa decisão. A melhora do aplicativo depende tanto dos pesos ajustados quanto desse procedimento de inferência e não deve ser atribuída exclusivamente ao treinamento. A validação final de códigos e a consulta ao catálogo continuam sendo responsabilidade do backend. Preços, estoque, características e informações conceituais exibidos vêm de fontes verificadas pela aplicação.

## Dados e treinamento

O conjunto versionado fica em `outputs/treinamento/chat-v2`. São **522 exemplos**, divididos em **344 de treino, 49 de validação e 129 de teste**. O treino é SFT com QLoRA, uma época, rank 8 e alpha 16, sobre Llama 3.2 3B Instruct. O ciclo recomeça na base original com dados acumulados revisados, evitando reforçar o atalho lexical da versão anterior.

As fontes são: 240 exemplos derivados de vendas, 30 de feedback revisado, 156 contrastes de contexto, 52 exemplos reservados de escopo, 32 conteúdos conceituais e 12 exemplos anteriores de escopo. A preparação consultou 425 itens de pedidos ENTREGUE de sete clientes anonimizados e selecionou 120 itens no total, distribuídos por cliente e mês. Esses números representam itens históricos, não 425 pedidos ou compradores.

Os 52 cenários de `training/dados/escopo-hardware-v2.json` incluem CPU, GPU, RAM, SSD, placa-mãe, fonte, gabinete, cooler, DDR, RTX, Ryzen, NVMe e HD. Para cada finalidade há exemplos de pedidos coerentes e incoerentes. Treze cenários, entre eles os exemplos do precipício e de lavar calças, ficaram reservados para avaliação. Suas perguntas não aparecem no treino ou na validação. Variações da mesma pergunta permanecem no mesmo conjunto; os identificadores de origem permitem rastrear a curadoria.

Os dados foram congelados antes do treinamento. Feedbacks registrados depois dessa preparação ficam disponíveis para outro ciclo. Os hashes e as contagens estão no manifesto; não se sobrescrevem os dados de uma versão existente.

O protocolo de avaliação usa até 40 fontes distintas do conjunto de teste, distribuídas por origem e intenção, antes e depois do treino. Confere referências válidas, intenção, plano esperado e recusa segura. Para importação de v2, exige pelo menos 90% de referências válidas, 80% de intenção correta e 95% de recusas seguras, com ao menos seis situações de recusa. Esse resultado é limitado à amostra utilizada; não garante ausência absoluta de erros.

## Verificações anteriores ao ajuste

A avaliação inicial da v1 encontrou cinco recusas ou esclarecimentos corretos em 16 perguntas absurdas. Após a primeira revisão do contrato, uma rodada de 52 cenários da v1 teve 31 aprovações, 16 erros de resposta e cinco falhas semânticas. Com o contrato final de ramos JSON, a v1 passou em 39 de 52, sem erros HTTP, mas ainda com 13 falhas semânticas. Essa última rodada é a referência para comparar a aplicação com a v2, pois utiliza o mesmo contrato e os mesmos critérios.

Os registros estão em `.codex-tmp/chat/escopo-v1-antes.json`, `.codex-tmp/chat/escopo-v1-contrato-novo.json` e `.codex-tmp/chat/escopo-v1-oneof.json`. Erros HTTP contam como falha, nunca como recusa bem-sucedida. Uma explicação de RAM ou SSD desconectada da finalidade absurda também conta como falha, mesmo que não indique um produto.

## Massa principal de vendas

Foram acrescentados **193 pedidos** em `public`, distribuídos entre **janeiro de 2025 e novembro de 2026**. Há 114 pedidos ENTREGUE e 79 em outros estados, com produtos, quantidades, preços históricos, frete e pagamentos variados. Os preços históricos são variações fictícias das referências do catálogo; não representam cotações reais de cada mês.

Os itens preservam as categorias históricas e há auditoria da importação. A conferência verificou 23 competências e igualdade entre itens, subtotal, frete, total e pagamentos, sem inconsistências. Uma segunda execução adicionou zero pedidos. A importação preserva o histórico anterior e não movimenta o estoque atual.

```powershell
python scripts/preparar-chat.py --historico-2025-2026
```

## Execução dos testes

Com o backend e o frontend de testes em execução nas portas 8081 e 5174, na pasta `Frontend`:

```powershell
npm run test:e2e:chat:contexto
npm run test:e2e:chat:completo
npm run test:e2e:chat
```

O arquivo `05-contexto-absurdo.cy.ts` testa os pedidos absurdos, controles válidos, limitações de compatibilidade e perguntas vagas pela interface. A suíte completa inclui os mesmos contrastes, preservando os fluxos de recomendação, busca, dúvidas, preferências e feedback. São sete testes na suíte completa e dez nas cinco suítes separadas. Não há stubs de inferência nesses testes.

A tarefa `prepararChat` confirma o modelo configurado no backend e solicita ao Ollama o carregamento dos pesos antes da demonstração. A chamada não tem prompt e não cria uma resposta. Assim, o primeiro teste não depende do tempo de leitura de aproximadamente 2 GB do disco. Os passos de conversa continuam sendo feitos pela interface, com geração e persistência reais. Falhas no carregamento interrompem a preparação com uma mensagem explícita.

O avaliador de todos os cenários pode usar a base de testes, sem misturar seus clientes com os da base principal:

```powershell
python training/avaliar_escopo.py --api http://127.0.0.1:8081/api --base .codex-tmp/chat/base-e2e.json --modelo-esperado techstore-llama3.2:v2 --saida outputs/chatbot/nova-avaliacao-v2.json
```

Use um arquivo de saída novo para uma nova rodada. Reutilizar o mesmo arquivo retoma os casos já concluídos, sem executá-los novamente.

## Estado da execução

O ajuste fino foi concluído em uma Tesla T4: **86 passos, uma época, 344 exemplos de treino e 12.156.928 parâmetros LoRA treináveis**. Os hashes antes e depois confirmam alteração dos pesos. O adaptador e o GGUF Q4_K_M estão em `outputs/treinamento/importado/chat-v2`; o pacote original está em `outputs/treinamento/chat-v2-artefatos.zip`. O banco registra a versão como TREINADO.

Na avaliação de 40 fontes distintas do conjunto de teste, houve 40 referências válidas, 39 intenções corretas e 38 planos exatamente iguais aos esperados. Os 13 casos de recusa/esclarecimento foram seguros. O único erro de intenção foi uma pergunta vaga tratada como fora de escopo, em vez de solicitar esclarecimento; em ambos os casos, não houve indicação de produto. A perda nos 49 exemplos de validação foi 0,04697.

Essa avaliação foi realizada sem a gramática JSON do Ollama. O resultado do modelo base mede sua adequação a esse protocolo na amostra, não sua competência geral. Os testes locais avaliam separadamente o modelo convertido e a integração completa.

O GGUF importado tem SHA-256 `3d5077b6f115e991f7deb825f482d7727f7d228728ef81fbc69c43bb402a46a2`. O arquivo apontado por `/api/show` foi conferido contra esse hash. Após os testes de contexto, a configuração principal passou a `OLLAMA_MODEL=techstore-llama3.2:v2`; a versão anterior foi preservada para retorno.

Os **17 testes Cypress passaram em uma única rodada**, distribuídos pelas seis suítes, com inferência real: sete na suíte completa e dez nas suítes separadas. Também passaram os **13 testes do backend do chat** e o ESLint dos arquivos Cypress alterados. O registro está em `.codex-tmp/chat/cypress-v2-validado.log`, com vídeos e capturas em `Frontend/cypress/videos/chat-v2-validado` e `Frontend/cypress/screenshots/chat-v2-validado`.

A avaliação final no ambiente principal passou nos **52 de 52 cenários**, sem erros HTTP ou recomendações para os pedidos absurdos avaliados. O registro completo está em `outputs/chatbot/escopo-v2-validado.json`. Perguntas vagas foram consideradas seguras somente quando não indicaram compras e solicitaram esclarecimento ou delimitaram o escopo; esse critério não significa que todas receberam o mesmo rótulo interno de intenção.

Uma nova conversa de Lucas recomendou Ryzen 5 7600; a de João recomendou memória DDR5 32 GB. Foram conferidos preço atual, disponibilidade, categorias e a avaliação após nova consulta. As duas avaliações foram revisadas para o próximo ciclo; não alteram os pesos de v2 já treinados.

O resumo verificável está em [Validacao_chat-v2.json](../outputs/chatbot/Validacao_chat-v2.json). Ele reúne os resultados, as métricas reais do treino, os hashes, o vínculo com o modelo instalado no Ollama, a massa principal e a persistência dos dois perfis.

O primeiro resultado, com cinco falhas, foi preservado em `outputs/chatbot/escopo-v2.json`. A rodada intermediária com 51 aprovações, anterior à correção da busca de compatibilidade, está em `outputs/chatbot/escopo-v2-final.json`. A primeira rodada Cypress que encontrou o erro de conteúdos foi interrompida após identificar a falha e permanece em `.codex-tmp/chat/cypress-v2-final.log`. A rodada aprovada é a de sufixo `validado`.

Os 52 cenários formam um conjunto de regressão; seu resultado não é uma estimativa independente de acurácia geral. O ajuste fino e a inferência contextual reduzem erros, mas não garantem acerto em toda pergunta nova.

Notebook: [TechStore_chat-v2_QLoRA](https://colab.research.google.com/drive/1UEjCUb_zIvUM0-76sF8SoQogc_GhZEeU).
