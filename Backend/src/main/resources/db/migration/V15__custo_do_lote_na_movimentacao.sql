CREATE UNIQUE INDEX uk_abertura_legado_estoque ON movimentacoes_estoque(estoque_id) WHERE tipo='ABERTURA_LEGADO';

INSERT INTO auditorias(id,responsavel,operacao,entidade,alteracoes,criado_em,atualizado_em)
SELECT gen_random_uuid(),'MIGRACAO_V15','CORRIGIR_CUSTO_MOVIMENTACAO','MovimentacaoEstoque:'||m.id,
    jsonb_build_object('antes',jsonb_build_object('custoUnitario',m.custo_unitario),
        'depois',jsonb_build_object('custoUnitario',e.custo_unitario,'entradaId',e.id))::text,now(),now()
FROM movimentacoes_estoque m JOIN entradas_estoque e ON e.id=m.entrada_id
WHERE m.tipo='ENTRADA' AND m.custo_unitario<>e.custo_unitario;

UPDATE movimentacoes_estoque m SET custo_unitario=e.custo_unitario
FROM entradas_estoque e WHERE m.entrada_id=e.id AND m.tipo='ENTRADA' AND m.custo_unitario<>e.custo_unitario;

CREATE OR REPLACE FUNCTION registrar_movimentacao_estoque() RETURNS trigger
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
    IF operacao='ENTRADA' THEN
        -- RN0050: custo do lote, independente da ordem de atualização do JPA.
        SELECT e.custo_unitario INTO custo FROM entradas_estoque e
        WHERE e.id=entrada AND e.produto_id=NEW.produto_id AND e.fornecedor_id=fornecedor
            AND e.quantidade=NEW.quantidade-anterior;
        IF NOT FOUND THEN
            RAISE EXCEPTION 'A movimentação deve corresponder ao produto, fornecedor e quantidade da entrada.' USING ERRCODE='23514';
        END IF;
    ELSE
        SELECT p.custo INTO custo FROM produtos p WHERE p.id=NEW.produto_id;
    END IF;
    INSERT INTO movimentacoes_estoque(estoque_id,tipo,quantidade,saldo_anterior,saldo_atual,
        referencia_id,entrada_id,fornecedor_id,custo_unitario,responsavel,observacao)
    VALUES(NEW.id,operacao,NEW.quantidade-anterior,anterior,NEW.quantidade,
        referencia,entrada,fornecedor,custo,left(autor,100),
        CASE WHEN operacao='AJUSTE_TECNICO' THEN 'Alteração direta de saldo detectada pelo banco.' END);
    RETURN NEW;
END $$;
