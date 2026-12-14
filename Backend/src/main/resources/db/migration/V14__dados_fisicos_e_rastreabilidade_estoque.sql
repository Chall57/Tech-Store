ALTER TABLE produtos
    ADD COLUMN altura_cm numeric(10,2),
    ADD COLUMN largura_cm numeric(10,2),
    ADD COLUMN profundidade_cm numeric(10,2),
    ADD COLUMN peso_kg numeric(10,3),
    ADD COLUMN codigo_barras varchar(64);

-- Dados referenciais da massa fictícia legada, não medidas certificadas do fabricante.
WITH referencias AS (
    SELECT id,
      CASE WHEN lower(nome) ~ 'geforce|radeon|rtx|rx [0-9]' THEN ARRAY[5,13,30,1.200]::numeric[]
           WHEN lower(nome) ~ 'memória|memoria|ddr' THEN ARRAY[3.5,13.5,0.8,0.050]::numeric[]
           WHEN lower(nome) ~ 'ryzen|core i|processador' THEN ARRAY[0.6,4,4,0.050]::numeric[]
           WHEN lower(nome) ~ 'placa.mãe|b650|b550' THEN ARRAY[3.5,24.4,24.4,0.800]::numeric[]
           WHEN lower(nome) ~ 'ssd|nvme' THEN ARRAY[0.3,2.2,8,0.010]::numeric[]
           WHEN lower(nome) ~ 'fonte' THEN ARRAY[8.6,15,14,1.800]::numeric[]
           ELSE ARRAY[5,15,20,0.500]::numeric[] END AS medidas
    FROM produtos
)
UPDATE produtos p SET altura_cm=r.medidas[1], largura_cm=r.medidas[2],
    profundidade_cm=r.medidas[3], peso_kg=r.medidas[4], codigo_barras='TS-'||replace(p.id::text,'-','')
FROM referencias r WHERE r.id=p.id;

ALTER TABLE produtos
    ALTER COLUMN altura_cm SET NOT NULL, ALTER COLUMN largura_cm SET NOT NULL,
    ALTER COLUMN profundidade_cm SET NOT NULL, ALTER COLUMN peso_kg SET NOT NULL,
    ALTER COLUMN codigo_barras SET NOT NULL,
    ADD CONSTRAINT ck_produtos_medidas_positivas CHECK (altura_cm>0 AND largura_cm>0 AND profundidade_cm>0 AND peso_kg>0),
    ADD CONSTRAINT ck_produtos_codigo_barras CHECK (length(btrim(codigo_barras))>0),
    ADD CONSTRAINT uk_produtos_codigo_barras UNIQUE(codigo_barras);

INSERT INTO auditorias(id,responsavel,operacao,entidade,alteracoes,criado_em,atualizado_em)
SELECT gen_random_uuid(),'MIGRACAO_V14','COMPLETAR_DADOS_FISICOS','Produto:'||id,
    jsonb_build_object('antes',jsonb_build_object(), 'depois',jsonb_build_object(
      'origem','REFERENCIAL_DA_MASSA_FICTICIA','alturaCm',altura_cm,'larguraCm',largura_cm,
      'profundidadeCm',profundidade_cm,'pesoKg',peso_kg,'codigoBarras',codigo_barras,
      'observacao','Código interno e medidas referenciais para revisão cadastral; não são certificação do fabricante.'))::text,
    now(),now() FROM produtos;

CREATE TABLE movimentacoes_estoque (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    sequencia bigint GENERATED ALWAYS AS IDENTITY UNIQUE,
    estoque_id uuid NOT NULL REFERENCES estoques(id),
    tipo varchar(40) NOT NULL CHECK (tipo IN ('ABERTURA_LEGADO','CADASTRO','ENTRADA','VENDA','REENTRADA','AJUSTE_TECNICO')),
    quantidade integer NOT NULL,
    saldo_anterior integer NOT NULL CHECK (saldo_anterior>=0),
    saldo_atual integer NOT NULL CHECK (saldo_atual>=0),
    referencia_id uuid,
    entrada_id uuid REFERENCES entradas_estoque(id),
    fornecedor_id uuid REFERENCES fornecedores(id),
    custo_unitario numeric(12,2) NOT NULL CHECK(custo_unitario>=0),
    responsavel varchar(100) NOT NULL,
    observacao varchar(500),
    registrado_em timestamptz NOT NULL DEFAULT clock_timestamp(),
    CONSTRAINT ck_movimentacao_saldo CHECK(saldo_anterior::bigint+quantidade=saldo_atual::bigint),
    CONSTRAINT ck_movimentacao_entrada CHECK(tipo<>'ENTRADA' OR (entrada_id IS NOT NULL AND fornecedor_id IS NOT NULL AND quantidade>0))
);
CREATE INDEX ix_movimentacoes_estoque_saldo ON movimentacoes_estoque(estoque_id,sequencia DESC);

-- Abertura na data da migração, sem fabricar aquisições ou somar estoque novamente.
INSERT INTO movimentacoes_estoque(estoque_id,tipo,quantidade,saldo_anterior,saldo_atual,custo_unitario,responsavel,observacao)
SELECT e.id,'ABERTURA_LEGADO',e.quantidade,0,e.quantidade,p.custo,'MIGRACAO_V14',
       'Saldo físico observado na migração V14. Fornecedor e data de aquisições não documentadas permanecem desconhecidos.'
FROM estoques e JOIN produtos p ON p.id=e.produto_id;

INSERT INTO auditorias(id,responsavel,operacao,entidade,alteracoes,criado_em,atualizado_em)
SELECT gen_random_uuid(),'MIGRACAO_V14','ABERTURA_ESTOQUE_LEGADO','Estoque:'||e.id,
       jsonb_build_object('antes',jsonb_build_object(), 'depois',jsonb_build_object(
       'produtoId',e.produto_id,'quantidade',e.quantidade,'reservado',e.reservado,'origem','SALDO_OBSERVADO_V14'))::text,
       now(),now() FROM estoques e;

CREATE FUNCTION registrar_movimentacao_estoque() RETURNS trigger
LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
DECLARE
    anterior integer := 0;
    operacao text;
    referencia uuid;
    entrada uuid;
    fornecedor uuid;
    autor text;
    custo numeric(12,2);
BEGIN
    IF TG_OP='UPDATE' THEN
        anterior:=OLD.quantidade;
        IF NEW.quantidade=OLD.quantidade THEN RETURN NEW; END IF;
    END IF;
    operacao:=nullif(current_setting('techstore.estoque.tipo',true),'');
    IF operacao IS NULL THEN operacao:=CASE WHEN TG_OP='INSERT' THEN 'CADASTRO' ELSE 'AJUSTE_TECNICO' END; END IF;
    referencia:=nullif(current_setting('techstore.estoque.referencia',true),'')::uuid;
    entrada:=nullif(current_setting('techstore.estoque.entrada',true),'')::uuid;
    fornecedor:=nullif(current_setting('techstore.estoque.fornecedor',true),'')::uuid;
    autor:=coalesce(nullif(current_setting('techstore.estoque.responsavel',true),''),current_user);
    SELECT p.custo INTO custo FROM produtos p WHERE p.id=NEW.produto_id;
    INSERT INTO movimentacoes_estoque(estoque_id,tipo,quantidade,saldo_anterior,saldo_atual,
        referencia_id,entrada_id,fornecedor_id,custo_unitario,responsavel,observacao)
    VALUES(NEW.id,operacao,NEW.quantidade-anterior,anterior,NEW.quantidade,
        referencia,entrada,fornecedor,custo,left(autor,100),
        CASE WHEN operacao='AJUSTE_TECNICO' THEN 'Alteração direta de saldo detectada pelo banco.' END);
    RETURN NEW;
END $$;

CREATE TRIGGER trg_rastrear_estoque AFTER INSERT OR UPDATE OF quantidade ON estoques
FOR EACH ROW EXECUTE FUNCTION registrar_movimentacao_estoque();
