"""Snapshot e limpeza limitada aos registros da execução funcional em public."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import uuid
from urllib.parse import urlparse

ROOT = Path(__file__).resolve().parents[1]


def connection():
    data = dict(line.split('=', 1) for line in (ROOT / '.env').read_text(encoding='utf-8-sig').splitlines()
                if '=' in line and not line.lstrip().startswith('#'))
    url = urlparse(data['DB_URL'].removeprefix('jdbc:'))
    if url.hostname not in {'localhost', '127.0.0.1'} or url.path != '/Tech_store':
        raise ValueError('Permitido somente no banco local Tech_store.')
    return ['psql', '-X', '-q', '-A', '-t', '-v', 'ON_ERROR_STOP=1',
            '-h', url.hostname, '-p', str(url.port or 5432), '-U', data['DB_USERNAME'], '-d', 'Tech_store'], {
                **os.environ, 'PGPASSWORD': data['DB_PASSWORD'], 'PGCLIENTENCODING': 'UTF8'}


def sql(text):
    command, environment = connection()
    result = subprocess.run(command, input=text, env=environment, capture_output=True, text=True,
                            encoding='utf-8', timeout=90)
    if result.returncode:
        raise RuntimeError(result.stderr.strip())
    return result.stdout.strip()


def inspect():
    return json.loads(sql("""
        SET search_path TO public;
        SELECT jsonb_build_object('schema',current_schema(),
          'produtosSemCamposFisicos',(select count(*) from produtos where altura_cm<=0 or largura_cm<=0 or profundidade_cm<=0 or peso_kg<=0 or btrim(codigo_barras)=''),
          'saldosDivergentes',(select count(*) from estoques e where quantidade<>coalesce((select sum(m.quantidade) from movimentacoes_estoque m where m.estoque_id=e.id),0)),
          'cadeiasDivergentes',(select count(*) from (select saldo_anterior,lag(saldo_atual,1,0) over(partition by estoque_id order by sequencia) anterior from movimentacoes_estoque) m where saldo_anterior<>anterior),
          'entradasSemRastreio',(select count(*) from entradas_estoque e where e.criado_em>=(select min(registrado_em) from movimentacoes_estoque where tipo='ABERTURA_LEGADO') and not exists(select 1 from movimentacoes_estoque m where m.entrada_id=e.id and m.tipo='ENTRADA')),
          'custosEntradaDivergentes',(select count(*) from movimentacoes_estoque m join entradas_estoque e on e.id=m.entrada_id where m.tipo='ENTRADA' and m.custo_unitario<>e.custo_unitario),
          'aberturasDuplicadas',(select count(*) from (select estoque_id from movimentacoes_estoque where tipo='ABERTURA_LEGADO' group by estoque_id having count(*)>1) a),
          'estoquesInvalidos',(select count(*) from estoques where quantidade<0 or reservado<0 or reservado>quantidade),
          'aberturasLegadas',(select count(*) from movimentacoes_estoque where tipo='ABERTURA_LEGADO'));
        """))


def snapshot():
    tables = sql("select tablename from pg_tables where schemaname='public' order by tablename").splitlines()
    result = {}
    for table in tables:
        if not table.replace('_', '').isalnum():
            raise ValueError('Nome de tabela inválido.')
        result[table] = json.loads(sql(f'''SELECT coalesce(jsonb_object_agg(coalesce(r->>'id',md5(r::text)),md5(r::text)),'{{}}'::jsonb)
            FROM (SELECT to_jsonb(t) r FROM public."{table}" t) rows;'''))
    return result


def literals(values):
    return ','.join("'" + str(uuid.UUID(value)) + "'::uuid" for value in sorted(set(values))) or 'NULL::uuid'


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('mode', choices=['snapshot', 'cleanup', 'inspect'])
    parser.add_argument('--run-id', default='')
    args = parser.parse_args()
    if args.mode == 'inspect':
        print(json.dumps(inspect()))
        return
    run = str(uuid.UUID(args.run_id))
    work = ROOT / '.codex-tmp/testes-principal' / run
    work.mkdir(parents=True, exist_ok=True)
    baseline_file = work / 'baseline.json'
    if args.mode == 'snapshot':
        if baseline_file.exists():
            raise ValueError('O snapshot inicial não pode ser substituído.')
        command, environment = connection()
        archive = work / 'public-antes-dos-testes.dump'
        subprocess.run(['pg_dump', *command[command.index('-h'):],
                        '--schema=public', '--format=custom', '--no-owner', '--no-privileges', '--file', str(archive)],
                       env=environment, check=True, capture_output=True, timeout=90)
        subprocess.run(['pg_restore', '--list', str(archive)],
                       check=True, capture_output=True, timeout=30)
        baseline = snapshot()
        baseline_file.write_text(json.dumps(baseline), encoding='utf-8')
        print(json.dumps({'schema': 'public', 'runId': run, 'tabelas': len(baseline), 'integridade': inspect()}))
        return
    baseline = json.loads(baseline_file.read_text(encoding='utf-8'))
    extras = json.loads((work / 'extras.json').read_text(encoding='utf-8'))
    groups = [str(uuid.UUID(value)) for value in extras['execucoesAnalise']]
    customers = set(extras['clientes'])
    products = set(extras['produtos'])
    suppliers = set(extras['fornecedores'])
    categories = set(extras['categorias'])
    customer_patterns = [f"email like 'cypress-{run}-%'"] + [f"email='cypress-analise-{group}@techstore.test'" for group in groups]
    product_patterns = [f"codigo_barras like 'TS-CYP-{group}-%'" for group in [run, *groups]]
    supplier_patterns = [f"nome like '%{group}%'" for group in [run, *groups]]
    for table, patterns, target in [('clientes',customer_patterns,customers),('produtos',product_patterns,products),('fornecedores',supplier_patterns,suppliers)]:
        rows = sql(f"select id from public.{table} where " + ' or '.join(patterns)).splitlines()
        target.update(rows)
    # Usa também o cadastro original quando o teste altera e-mail ou código.
    for table, entity, field, patterns, target in [
        ('clientes','Cliente','email',customer_patterns,customers),
        ('produtos','Produto','codigoBarras',product_patterns,products),
    ]:
        column = 'email' if table == 'clientes' else 'codigo_barras'
        origin = f"(a.alteracoes::jsonb->'depois'->>'{field}')"
        conditions = ' or '.join(pattern.replace(column, origin) for pattern in patterns)
        rows = sql(f"select c.id from public.{table} c where exists(select 1 from public.auditorias a where a.entidade='{entity}:'||c.id and a.operacao='CADASTRAR' and ({conditions}))").splitlines()
        target.update(rows)
    for group in groups:
        for index in range(5):
            key = f'techstore:analise:v1:{group}:categoria-{index}'
            categories.add(str(uuid.UUID(bytes=hashlib.md5(key.encode()).digest(), version=3)))
    for table, ids in [('clientes',customers),('produtos',products),('fornecedores',suppliers),('categorias',categories)]:
        if ids.intersection(baseline[table]):
            raise ValueError('A limpeza foi bloqueada: o manifesto inclui um registro anterior à execução: ' + table)
    before = inspect()
    if any(before[k] for k in ['produtosSemCamposFisicos','saldosDivergentes','cadeiasDivergentes','entradasSemRastreio','custosEntradaDivergentes','aberturasDuplicadas','estoquesInvalidos']):
        raise ValueError('A massa não está íntegra; preserve as evidências antes de limpar: ' + json.dumps(before))
    client_ids, product_ids = literals(customers), literals(products)
    sql(f"""
        BEGIN;
        SET LOCAL search_path TO public;
        SELECT pg_advisory_xact_lock(581203799);
        DO $$ BEGIN
          PERFORM id FROM clientes WHERE id IN ({client_ids}) ORDER BY id FOR UPDATE;
          IF EXISTS(select 1 from itens_pedido i join pedidos p on p.id=i.pedido_id where i.produto_id in ({product_ids}) and p.cliente_id not in ({client_ids})) THEN
            RAISE EXCEPTION 'Produto de teste usado por cliente externo: limpeza bloqueada';
          END IF;
          IF EXISTS(select 1 from produto_categorias where categoria_id in ({literals(categories)}) and produto_id not in ({product_ids})) THEN
            RAISE EXCEPTION 'Categoria de teste vinculada a produto externo: limpeza bloqueada';
          END IF;
        END $$;
        CREATE TEMP TABLE alvos_teste(id uuid PRIMARY KEY) ON COMMIT DROP;
        INSERT INTO alvos_teste SELECT id FROM unnest(ARRAY[{client_ids},{product_ids},{literals(suppliers)},{literals(categories)}]::uuid[]) x(id) WHERE id IS NOT NULL ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM enderecos WHERE cliente_id IN ({client_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM cartoes WHERE cliente_id IN ({client_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM carrinhos WHERE cliente_id IN ({client_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM itens_carrinho WHERE carrinho_id IN (select id from carrinhos where cliente_id IN ({client_ids})) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM pedidos WHERE cliente_id IN ({client_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM itens_pedido WHERE pedido_id IN (select id from pedidos where cliente_id IN ({client_ids})) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM trocas WHERE item_pedido_id IN (select id from alvos_teste) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM pagamentos WHERE pedido_id IN (select id from pedidos where cliente_id IN ({client_ids})) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM cupons WHERE cliente_id IN ({client_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM notificacoes_cliente WHERE cliente_id IN ({client_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM chat_conversas WHERE cliente_id IN ({client_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM chat_mensagens WHERE conversa_id IN (select id from chat_conversas where cliente_id IN ({client_ids})) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM chat_feedbacks WHERE mensagem_id IN (select id from alvos_teste) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM estoques WHERE produto_id IN ({product_ids}) ON CONFLICT DO NOTHING;
        INSERT INTO alvos_teste SELECT id FROM entradas_estoque WHERE produto_id IN ({product_ids}) ON CONFLICT DO NOTHING;
        DELETE FROM auditorias WHERE split_part(entidade,':',2) IN (select id::text from alvos_teste) OR responsavel IN (select id::text from clientes where id IN ({client_ids}));
        DELETE FROM chat_feedbacks WHERE mensagem_id IN (select id from alvos_teste);
        DELETE FROM chat_mensagens WHERE conversa_id IN (select id from chat_conversas where cliente_id IN ({client_ids}));
        DELETE FROM chat_conversas WHERE cliente_id IN ({client_ids});
        DELETE FROM chat_preferencias WHERE cliente_id IN ({client_ids});
        DELETE FROM notificacoes_cliente WHERE cliente_id IN ({client_ids});
        DELETE FROM trocas WHERE item_pedido_id IN (select id from alvos_teste);
        DELETE FROM pedido_cupons WHERE pedido_id IN (select id from pedidos where cliente_id IN ({client_ids}));
        UPDATE pedidos SET cupom_saldo_id=NULL WHERE cliente_id IN ({client_ids});
        DELETE FROM pagamentos WHERE pedido_id IN (select id from pedidos where cliente_id IN ({client_ids}));
        DELETE FROM item_pedido_categorias WHERE item_pedido_id IN (select id from alvos_teste);
        DELETE FROM itens_pedido WHERE pedido_id IN (select id from pedidos where cliente_id IN ({client_ids}));
        DELETE FROM pedidos WHERE cliente_id IN ({client_ids});
        DELETE FROM itens_carrinho WHERE carrinho_id IN (select id from carrinhos where cliente_id IN ({client_ids}));
        DELETE FROM carrinhos WHERE cliente_id IN ({client_ids});
        DELETE FROM cupons WHERE cliente_id IN ({client_ids});
        DELETE FROM cartoes WHERE cliente_id IN ({client_ids});
        DELETE FROM enderecos WHERE cliente_id IN ({client_ids});
        DELETE FROM clientes WHERE id IN ({client_ids});
        DELETE FROM movimentacoes_estoque WHERE estoque_id IN (select id from estoques where produto_id IN ({product_ids}));
        DELETE FROM entradas_estoque WHERE produto_id IN ({product_ids});
        DELETE FROM estoques WHERE produto_id IN ({product_ids});
        DELETE FROM produto_categorias WHERE produto_id IN ({product_ids});
        DELETE FROM produtos WHERE id IN ({product_ids});
        DELETE FROM categorias WHERE id IN ({literals(categories)});
        DELETE FROM fornecedores WHERE id IN ({literals(suppliers)});
        COMMIT;
        """)
    after = snapshot()
    missing, changed = {}, {}
    for table, rows in baseline.items():
        missing[table] = [key for key in rows if key not in after[table]]
        changed[table] = [key for key, value in rows.items() if key in after[table] and after[table][key] != value]
    result = {'schema': 'public', 'runId': run, 'registrosDaMassa': {'clientes':len(customers),'produtos':len(products),'categorias':len(categories),'fornecedores':len(suppliers)},
              'integridadeAntesDaLimpeza':before,'integridadeDepoisDaLimpeza':inspect(),
              'originaisRemovidos':{k:v for k,v in missing.items() if v},'originaisAlterados':{k:v for k,v in changed.items() if v}}
    result['registrosDaExecucaoRemanescentes'] = {table: sorted(ids.intersection(after[table]))
        for table, ids in [('clientes',customers),('produtos',products),('fornecedores',suppliers),('categorias',categories)]
        if ids.intersection(after[table])}
    (work / 'resultado-limpeza.json').write_text(json.dumps(result,indent=2),encoding='utf-8')
    print(json.dumps(result))
    if result['originaisRemovidos'] or result['originaisAlterados']:
        raise SystemExit('Foram encontradas diferenças em registros anteriores à execução; confira o relatório e o backup.')
    if result['registrosDaExecucaoRemanescentes']:
        raise SystemExit('Ainda existem registros próprios da execução; confira o relatório da limpeza.')
    if any(result['integridadeDepoisDaLimpeza'][k] for k in ['produtosSemCamposFisicos','saldosDivergentes','cadeiasDivergentes','entradasSemRastreio','custosEntradaDivergentes','aberturasDuplicadas','estoquesInvalidos']):
        raise SystemExit('A integridade após a limpeza apresenta divergências; confira o relatório.')


if __name__ == '__main__':
    main()
