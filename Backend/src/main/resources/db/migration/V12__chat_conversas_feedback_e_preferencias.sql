-- RNF0044 (IA)
CREATE TABLE chat_conversas (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), criado_em timestamptz NOT NULL DEFAULT now(),
 atualizado_em timestamptz NOT NULL DEFAULT now(), versao bigint NOT NULL DEFAULT 0,
 cliente_id uuid NOT NULL REFERENCES clientes(id), titulo varchar(100) NOT NULL,
 processando boolean NOT NULL DEFAULT false, processamento_inicio timestamptz
);
CREATE INDEX idx_chat_conversas_cliente ON chat_conversas(cliente_id, criado_em DESC);
CREATE TABLE chat_mensagens (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), criado_em timestamptz NOT NULL DEFAULT now(),
 atualizado_em timestamptz NOT NULL DEFAULT now(), versao bigint NOT NULL DEFAULT 0,
 conversa_id uuid NOT NULL REFERENCES chat_conversas(id), papel varchar(20) NOT NULL CHECK(papel IN ('CLIENTE','ASSISTENTE')),
 texto varchar(6000) NOT NULL, contexto text, plano text, modelo varchar(150),
 estado varchar(20) NOT NULL DEFAULT 'OK' CHECK(estado IN ('OK','PENDENTE','ERRO')),
 chave_operacao uuid, resposta_a uuid UNIQUE REFERENCES chat_mensagens(id), duracao_ms bigint,
 UNIQUE(conversa_id, chave_operacao), CHECK((papel='CLIENTE' AND chave_operacao IS NOT NULL) OR papel='ASSISTENTE')
);
CREATE INDEX idx_chat_mensagens_conversa ON chat_mensagens(conversa_id, criado_em, id);
CREATE TABLE chat_feedbacks (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), criado_em timestamptz NOT NULL DEFAULT now(),
 atualizado_em timestamptz NOT NULL DEFAULT now(), versao bigint NOT NULL DEFAULT 0,
 mensagem_id uuid NOT NULL UNIQUE REFERENCES chat_mensagens(id),
 util boolean NOT NULL, comentario varchar(500) NOT NULL DEFAULT '',
 revisado boolean NOT NULL DEFAULT false, correcao text
);
CREATE TABLE chat_preferencias (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), criado_em timestamptz NOT NULL DEFAULT now(),
 atualizado_em timestamptz NOT NULL DEFAULT now(), versao bigint NOT NULL DEFAULT 0,
 cliente_id uuid NOT NULL UNIQUE REFERENCES clientes(id),
 finalidade varchar(30) NOT NULL DEFAULT 'GERAL' CHECK(finalidade IN ('GERAL','JOGOS','PRODUTIVIDADE','CRIACAO')),
 orcamento numeric(12,2) CHECK(orcamento > 0), categorias text NOT NULL DEFAULT '[]',
 componentes varchar(500) NOT NULL DEFAULT ''
);
CREATE TABLE chat_treinamentos (
 id uuid PRIMARY KEY DEFAULT gen_random_uuid(), criado_em timestamptz NOT NULL DEFAULT now(),
 versao varchar(80) NOT NULL UNIQUE, modelo_base varchar(150) NOT NULL, modelo_resultado varchar(150),
 estado varchar(30) NOT NULL CHECK(estado IN ('PREPARADO','TREINADO','VALIDADO','REJEITADO')),
 dataset_sha256 varchar(64) NOT NULL, exemplos_vendas integer NOT NULL DEFAULT 0,
 exemplos_feedback integer NOT NULL DEFAULT 0, configuracao text NOT NULL DEFAULT '{}',
 metricas text NOT NULL DEFAULT '{}', artefato_sha256 varchar(64)
);
