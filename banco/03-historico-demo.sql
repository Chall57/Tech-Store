-- Carga histórica da Tech Store de janeiro/2025 a novembro/2026.
BEGIN;
SET LOCAL search_path = public;
SELECT pg_advisory_xact_lock(946270121);

CREATE TEMP TABLE demo_itens(ordem integer, cliente_email text, dia date, status text,
    codigo text, quantidade integer) ON COMMIT DROP;
INSERT INTO demo_itens VALUES
(1,'lucas.paulino@techstore.test','2025-11-10','ENTREGUE','GPU',1),
(1,'lucas.paulino@techstore.test','2025-11-10','ENTREGUE','CPU',1),
(2,'joao.silva@techstore.test','2025-11-24','ENTREGUE','RAM',2),
(2,'joao.silva@techstore.test','2025-11-24','ENTREGUE','SSD',1),
(3,'lucas.paulino@techstore.test','2025-12-09','ENTREGUE','GPU',2),
(4,'joao.silva@techstore.test','2025-12-27','ENTREGUE','SSD',2),
(5,'lucas.paulino@techstore.test','2026-01-06','ENTREGUE','CPU',1),
(5,'lucas.paulino@techstore.test','2026-01-06','ENTREGUE','GPU',1),
(6,'joao.silva@techstore.test','2026-01-20','ENTREGUE','RAM',3),
(6,'joao.silva@techstore.test','2026-01-20','ENTREGUE','MB',1),
(7,'lucas.paulino@techstore.test','2026-02-10','ENTREGUE','GPU',3),
(8,'joao.silva@techstore.test','2026-02-22','ENTREGUE','RAM',1),
(8,'joao.silva@techstore.test','2026-02-22','ENTREGUE','SSD',1),
(9,'lucas.paulino@techstore.test','2026-03-05','ENTREGUE','CPU',2),
(10,'joao.silva@techstore.test','2026-03-15','ENTREGUE','RAM',2),
(10,'joao.silva@techstore.test','2026-03-15','ENTREGUE','SSD',2),
(11,'lucas.paulino@techstore.test','2025-11-09','ENTREGUE','GPU',1),
(12,'joao.silva@techstore.test','2026-03-16','ENTREGUE','RAM',1),
(13,'lucas.paulino@techstore.test','2026-01-12','APROVADA','GPU',2),
(14,'joao.silva@techstore.test','2026-02-15','REPROVADA','SSD',2);

-- Conserva o recorte de comparação usado no teste do gráfico.
WITH meses AS (
    SELECT mes::date AS inicio, (n - 1)::integer AS indice
    FROM generate_series(DATE '2025-01-01', DATE '2026-11-01', INTERVAL '1 month')
        WITH ORDINALITY AS calendario(mes,n)
), pedidos_mensais AS (
    SELECT 1000 + 3*m.indice + d.sequencia AS ordem,
        m.inicio + d.dia - 1 AS dia,
        m.indice,
        d.sequencia,
        CASE WHEN d.sequencia=1 OR (d.sequencia=3 AND m.indice%2=0)
            THEN 'lucas.paulino@techstore.test' ELSE 'joao.silva@techstore.test' END AS cliente_email,
        CASE WHEN d.sequencia IN (1,2) THEN 'ENTREGUE'
            WHEN m.indice%2=0 THEN 'APROVADA' ELSE 'REPROVADA' END AS status
    FROM meses m CROSS JOIN (VALUES (1,5),(2,18),(3,26)) d(sequencia,dia)
    WHERE m.inicio + d.dia - 1 NOT BETWEEN DATE '2025-11-10' AND DATE '2026-03-15'
), cestas AS (
    SELECT p.*,
        CASE WHEN p.cliente_email='lucas.paulino@techstore.test'
            THEN ARRAY['GPU','CPU','GPU','PSU','COOLER']
            ELSE ARRAY['RAM','SSD','MB','SSD','CPU'] END AS codigos
    FROM pedidos_mensais p
)
INSERT INTO demo_itens(ordem,cliente_email,dia,status,codigo,quantidade)
SELECT ordem,cliente_email,dia,status,
    codigos[1 + (indice + sequencia + item.n)%cardinality(codigos)],
    1 + (indice + sequencia + item.n)%3
FROM cestas CROSS JOIN (VALUES (0),(1)) item(n);

DO $$ BEGIN
    IF NOT EXISTS(SELECT 1 FROM flyway_schema_history WHERE version='15' AND success) THEN
        RAISE EXCEPTION 'Inicie o backend para aplicar todas as migrações da entrega.';
    END IF;
    IF EXISTS(SELECT 1 FROM demo_itens d WHERE NOT EXISTS(SELECT 1 FROM clientes c WHERE c.email=d.cliente_email)
        OR NOT EXISTS(SELECT 1 FROM produtos p WHERE p.codigo_barras='TS-ENTREGA-'||d.codigo)) THEN
        RAISE EXCEPTION 'Prepare os clientes e os produtos pela carga da API.';
    END IF;
END $$;

WITH selecionados AS (
    UPDATE clientes SET perfil_selecionavel=true, atualizado_em=now()
      WHERE email IN ('lucas.paulino@techstore.test','joao.silva@techstore.test') AND NOT perfil_selecionavel
      RETURNING id
)
INSERT INTO auditorias(responsavel,operacao,entidade,alteracoes)
SELECT 'CARGA_DEMO','HABILITAR_PERFIL','Cliente:'||id,
    jsonb_build_object('antes',jsonb_build_object('perfilSelecionavel',false),'depois',jsonb_build_object('perfilSelecionavel',true))::text
FROM selecionados;

CREATE TEMP TABLE demo_pedidos ON COMMIT DROP AS
SELECT d.ordem, md5('techstore:entrega:v1:pedido:'||d.ordem)::uuid AS id,
       c.id AS cliente_id, d.status, (d.dia+time '12:00') AT TIME ZONE 'America/Sao_Paulo' AS momento,
       sum(p.preco*d.quantidade) AS subtotal, 14.90 + 2.00 * (sum(d.quantidade)-1) AS frete
FROM demo_itens d JOIN clientes c ON c.email=d.cliente_email
JOIN produtos p ON p.codigo_barras='TS-ENTREGA-'||d.codigo GROUP BY d.ordem,c.id,d.status,d.dia;

CREATE TEMP TABLE demo_pedidos_novos(id uuid PRIMARY KEY) ON COMMIT DROP;
-- Histórico importado. O estoque atual já foi aberto pelas entradas na API.
WITH gravados AS (
    INSERT INTO pedidos(id,cliente_id,endereco_entrega,subtotal,frete,total,status,criado_em,atualizado_em,controla_estoque)
    SELECT id,cliente_id,'Endereço fictício no perfil',subtotal,frete,subtotal+frete,status,momento,momento,false
    FROM demo_pedidos ORDER BY momento,ordem ON CONFLICT(id) DO NOTHING RETURNING id
)
INSERT INTO demo_pedidos_novos SELECT id FROM gravados;

INSERT INTO itens_pedido(id,pedido_id,produto_id,nome_produto,preco_unitario,quantidade,criado_em,atualizado_em)
SELECT md5(pedido.id::text||':item:'||d.codigo)::uuid,pedido.id,p.id,p.nome,p.preco,d.quantidade,pedido.momento,pedido.momento
FROM demo_itens d JOIN demo_pedidos pedido USING(ordem) JOIN demo_pedidos_novos novo USING(id)
JOIN produtos p ON p.codigo_barras='TS-ENTREGA-'||d.codigo;

INSERT INTO item_pedido_categorias(item_pedido_id,categoria_id,nome_categoria)
SELECT i.id,c.id,c.nome FROM itens_pedido i JOIN demo_pedidos_novos n ON n.id=i.pedido_id
JOIN produto_categorias pc ON pc.produto_id=i.produto_id JOIN categorias c ON c.id=pc.categoria_id;

INSERT INTO pagamentos(pedido_id,valor,status,referencia,criado_em,atualizado_em)
SELECT p.id,p.total,CASE WHEN p.status='REPROVADA' THEN 'REPROVADO' ELSE 'APROVADO' END,
    'CARGA-DEMO-HISTORICO',p.criado_em,p.criado_em FROM pedidos p JOIN demo_pedidos_novos n USING(id);

INSERT INTO auditorias(responsavel,operacao,entidade,alteracoes)
SELECT 'CARGA_DEMO','IMPORTAR_HISTORICO','Pedido:'||p.id,
    jsonb_build_object('depois',jsonb_build_object('clienteId',p.cliente_id,'status',p.status,'total',p.total,'controlaEstoque',false))::text
FROM pedidos p JOIN demo_pedidos_novos n USING(id);

WITH gravados AS (
    INSERT INTO cupons(cliente_id,codigo,tipo,valor,validade)
    SELECT c.id,d.codigo,d.tipo,d.valor,DATE '2039-12-31' FROM (VALUES
        ('lucas.paulino@techstore.test','DEMO-TROCA-150','Troca',150.00),
        ('lucas.paulino@techstore.test','DEMO-PROMO-60','Promocional',60.00),
        ('joao.silva@techstore.test','DEMO-TROCA-200','Troca',200.00)
    ) d(email,codigo,tipo,valor) JOIN clientes c ON c.email=d.email
    ON CONFLICT(codigo) DO NOTHING RETURNING id,cliente_id,codigo,valor
)
INSERT INTO auditorias(responsavel,operacao,entidade,alteracoes)
SELECT 'CARGA_DEMO','CRIAR_CUPOM','Cupom:'||id,
    jsonb_build_object('depois',jsonb_build_object('clienteId',cliente_id,'codigo',codigo,'valor',valor))::text FROM gravados;

SELECT count(*) AS novos_pedidos_da_carga FROM demo_pedidos_novos;
SELECT p.status,count(*) AS pedidos_da_demonstracao FROM pedidos p JOIN demo_pedidos d USING(id) GROUP BY p.status ORDER BY p.status;
SELECT count(DISTINCT date_trunc('month', momento AT TIME ZONE 'America/Sao_Paulo')) AS meses,
    to_char(min(momento AT TIME ZONE 'America/Sao_Paulo'),'YYYY-MM') AS primeiro_mes,
    to_char(max(momento AT TIME ZONE 'America/Sao_Paulo'),'YYYY-MM') AS ultimo_mes
FROM demo_pedidos;
COMMIT;
