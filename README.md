# Tech Store

E-commerce local de hardware com catálogo, conta do cliente, compras simuladas, administração e análise de vendas.

## Stack e pré-requisitos

| Parte | Versões usadas |
| --- | --- |
| Frontend | React 19.2.8, TypeScript 6.0.3, Material UI 9.4.0, Vite 8.2.1 e ECharts 6.1.0 |
| Backend | Java 25, Spring Boot 4.1.0, Spring MVC e Spring Data JPA |
| Banco | PostgreSQL 18 com migrações Flyway |
| Testes | Cypress 16.3.0, Vitest 4.1.11 e JUnit |

No Windows, instale **PowerShell 7**, **JDK 25**, **Node.js 24 com npm**, **PostgreSQL 18** e **Python 3.14**. Deixe `java`, `node`, `python` e os utilitários do PostgreSQL no PATH. O caminho padrão desses utilitários é `C:\Program Files\PostgreSQL\18\bin`. O wrapper baixa o Maven 3.9.16 e a primeira instalação de dependências usa internet. Para o Cypress, instale também o **Microsoft Edge**.

## Executar no Windows

Abra os terminais na raiz, onde estão `Backend` e `Frontend`.

### 1. Configurar o banco

Inicie o PostgreSQL na porta **5432**. Se o banco `Tech_store` já existe, comece pela cópia do `.env`.

~~~powershell
pwsh -NoProfile -File .\banco\01-criar-banco.ps1
if (!(Test-Path -LiteralPath .env)) { Copy-Item .env.example .env }
[Convert]::ToHexString([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
notepad .env
~~~

O `createdb` solicita a senha do PostgreSQL. No `.env`, preencha `DB_PASSWORD` com essa senha e `CARD_TOKEN_KEY` com a chave gerada. O exemplo usa o banco `Tech_store` e o usuário `postgres`.

### 2. Iniciar a API

**Terminal 1**

~~~powershell
cd Backend
.\mvnw.cmd spring-boot:run
~~~

A API usa a porta **8080**. Na primeira execução, o Flyway cria as tabelas no banco.

### 3. Carregar os dados e iniciar a loja

**Terminal 2**. Continue com a carga após a saúde da API retornar `UP`.

~~~powershell
(Invoke-RestMethod http://127.0.0.1:8080/actuator/health).status
python .\banco\02-carga-demonstracao.py
cd Frontend
npm.cmd ci
npm.cmd run dev -- --host localhost --strictPort
~~~

Abra a loja na porta **5173** e escolha um perfil. A carga inclui catálogo, perfis fictícios e 71 pedidos de janeiro de 2025 a novembro de 2026. Em caso de **502**, confira primeiro a saúde da API na porta 8080. [Abrir a Tech Store](http://localhost:5173/perfis)

## Cypress na instalação normal

Com a loja em **5173** e a API em **8080**, abra um terceiro terminal na raiz. A regressão usa o schema `public` do banco local. A suíte completa usa o Ollama com o modelo da seção abaixo.

~~~powershell
cd Frontend
npx.cmd cypress install
$env:TECHSTORE_PYTHON = (Get-Command python.exe -CommandType Application | Select-Object -First 1).Source
npm.cmd run test:e2e:principal
~~~

Para rodar apenas o CRUD de cliente e acompanhar o navegador, execute neste mesmo terminal.

~~~powershell
npm.cmd run test:e2e:principal -- --headed --spec 'cypress/e2e/CRUD Cliente/00-cliente-crud-completo.cy.ts'
~~~

Os testes ficam em `Frontend/cypress/e2e` e as ações reutilizáveis em `Frontend/cypress/support`.

Para verificar a instalação com a base recém-carregada e o chatbot ativo, rode a suíte de instalação na pasta `Frontend`.

~~~powershell
npm.cmd run test:e2e:pacote -- --spec cypress/pacote/instalacao.cy.ts --config baseUrl=http://localhost:5173
~~~

## Chatbot e pacote de entrega

Para ativar o assistente, instale e abra o **Ollama** na porta **11434**. O `.env.example` seleciona `techstore-llama3.2:v2`. Com a API em execução, importe a partir da raiz o arquivo `TechStore_Modelo_Chat_v2.zip` que fica em `Tech_Store/modelo` no pacote da entrega.

~~~powershell
python .\training\importar_modelo.py 'C:\caminho\TechStore_Modelo_Chat_v2.zip' --registrar-preparacao
ollama list
~~~

## Versão compilada

Com o PostgreSQL ativo, encerre a API e o Vite. A partir da raiz, gere o JAR e o frontend.

~~~powershell
cd Backend
.\mvnw.cmd -DskipTests package
cd ..\Frontend
npm.cmd run build
~~~

Volte à raiz e execute um comando por terminal.

~~~powershell
java -jar Backend/target/ecommerce-backend-0.0.1-SNAPSHOT.jar
~~~

~~~powershell
node deploy/servidor-web.mjs
~~~

A loja compilada usa a porta **4173** e encaminha as chamadas à API na porta **8080**. [Abrir a versão compilada](http://127.0.0.1:4173)

Os detalhes da implementação e da validação estão nos documentos do projeto. [Revisão do DRS e testes no banco principal](docs/REVISAO_DRS_BANCO_PRINCIPAL_2026-12-02.md) · [Chatbot e ajuste fino](docs/CHATBOT_CICLO_V2.md)
