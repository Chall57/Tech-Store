"""Cria dados fictícios por API e carrega o histórico de janeiro/2025 a novembro/2026 via psql."""
import argparse
import datetime as dt
from decimal import Decimal, ROUND_CEILING
import json
import os
import re
from pathlib import Path
import subprocess
from urllib.error import HTTPError
from urllib.parse import urlparse
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]
CATALOGO = [
    ('GPU', 'GeForce RTX 5070 Gaming 12 GB', 'NVIDIA', 'Placas de vídeo', 'rtx-5070-12gb.png', '2700.00', (5, 13, 30, 1.2)),
    ('CPU', 'Ryzen 7 9800X3D', 'AMD', 'Processadores', 'ryzen-7-9800x3d.png', '2090.00', (0.6, 4, 4, 0.05)),
    ('RAM', 'Memória DDR5 32 GB 6000 MHz', 'Kingston', 'Memórias RAM', 'ddr5-32gb-6000.png', '460.00', (3.5, 13.5, 0.8, 0.05)),
    ('SSD', 'SSD NVMe 2 TB', 'Kingston', 'Armazenamento', 'ssd-nvme-2tb.png', '500.00', (0.3, 2.2, 8, 0.01)),
    ('MB', 'B850 AORUS Elite', 'Gigabyte', 'Placas-mãe', 'b850-aorus-elite.png', '1200.00', (3.5, 24.4, 30.5, 0.8)),
    ('PSU', 'Fonte 850 W Gold', 'Tech Store', 'Fontes', 'fonte-850w-gold.png', '490.00', (8.6, 15, 14, 1.8)),
    ('COOLER', 'Water Cooler 360 mm', 'Tech Store', 'Refrigeração', 'water-cooler-360.png', '340.00', (5, 12, 39, 1.1)),
]
PERFIS = [
    ('Lucas Paulino', 'lucas.paulino@techstore.test', '11144477735', 'Arujá', '07400000', 'JOGOS', ['Placas de vídeo','Processadores']),
    ('João da Silva', 'joao.silva@techstore.test', '52998224725', 'Mogi das Cruzes', '08710000', 'PRODUTIVIDADE', ['Memórias RAM','Armazenamento']),
]
NUMEROS_TESTE = [('4111111111111111','Visa'), ('5555555555554444','Mastercard'), ('4012888888881881','Visa')]


def config():
    path = ROOT / '.env'
    if not path.is_file():
        raise SystemExit('Crie o arquivo .env a partir de .env.example e configure o banco antes de executar a carga.')
    settings = {}
    for line in path.read_text(encoding='utf-8-sig').splitlines():
        key, separator, value = line.partition('=')
        if separator and not key.lstrip().startswith('#'):
            settings[key.strip()] = value.strip()
    return settings


def api(base, path, body=None, method=None, profile='ADMIN'):
    payload = json.dumps(body, ensure_ascii=False).encode('utf-8') if body is not None else None
    request = Request(base + path, data=payload, method=method,
                      headers={'Content-Type': 'application/json; charset=utf-8', 'X-Perfil': profile})
    try:
        with urlopen(request, timeout=30) as response:
            return json.load(response) if response.status != 204 else None
    except HTTPError as error:
        message = error.read().decode('utf-8', errors='replace')
        raise SystemExit(f'Falha na API em {path} (HTTP {error.code}). {message}') from None


def postgres(settings, banco, *arguments):
    url = urlparse(settings['DB_URL'].removeprefix('jdbc:'))
    if url.scheme != 'postgresql' or url.hostname not in {'localhost','127.0.0.1'} or url.path != '/' + banco:
        raise SystemExit(f'Aponte DB_URL para o banco PostgreSQL local {banco}.')
    command = ['psql', '-X', '--no-password', '-v', 'ON_ERROR_STOP=1', '-h', url.hostname,
               '-p', str(url.port or 5432), '-U', settings['DB_USERNAME'], '-d', banco, *arguments]
    environment = {**os.environ, 'PGPASSWORD': settings['DB_PASSWORD'], 'PGCLIENTENCODING': 'UTF8'}
    return subprocess.run(command, env=environment, cwd=ROOT, capture_output=True, text=True, check=True, encoding='utf-8').stdout.strip()


def preparar_catalogo(base, categories, group):
    name = 'Distribuidora Tech Store Demo'
    supplier = next((s for s in api(base,'/api/fornecedores') if s['nome'] == name), None)
    if supplier is None:
        supplier = api(base, '/api/fornecedores', {'nome': name})
    known = {p['codigoBarras'] for p in api(base,'/api/produtos')}
    for key, name, brand, category, image, initial_cost, measures in CATALOGO:
        code = 'TS-ENTREGA-' + key
        if code in known:
            continue
        cost = Decimal(initial_cost)
        price = (cost * Decimal('1.35')).quantize(Decimal('0.01'), rounding=ROUND_CEILING)
        height, width, depth, weight = measures
        api(base, '/api/produtos', {'nome': name, 'marca': brand, 'descricao': f'{name}. Dados físicos referenciais da demonstração.',
            'imagem': '/images/products/' + image, 'preco': float(price), 'custo': float(cost), 'ativo': True,
            'quantidade': 32, 'grupoPrecificacaoId': group, 'categorias': [categories[category]], 'codigoBarras': code,
            'alturaCm': height, 'larguraCm': width, 'profundidadeCm': depth, 'pesoKg': weight,
            'estoqueInicial': {'fornecedorId': supplier['id'], 'dataEntrada': dt.date.today().isoformat()}})


def preparar_clientes(base, categories):
    existing = {c['email']: c for c in api(base,'/api/clientes')}
    for index, (name, email, cpf, city, cep, purpose, interests) in enumerate(PERFIS):
        item = existing.get(email)
        if item is None:
            item = api(base, '/api/clientes', {'nome': name, 'genero': 'Masculino', 'cpf': cpf, 'email': email,
                'dataNascimento': '1998-06-15', 'tipoTelefone': 'Celular', 'ddd': '11', 'telefone': '987654321',
                'senha': 'Demo@TechStore2026', 'confirmacaoSenha': 'Demo@TechStore2026',
                'enderecos': [{'nome': 'Casa', 'tipoResidencia': 'Casa', 'tipoLogradouro': 'Rua', 'logradouro': 'Da Demonstração',
                    'numero': str(10 + index), 'bairro': 'Centro', 'cep': cep, 'cidade': city, 'estado': 'SP', 'pais': 'Brasil',
                    'observacoes': 'Endereço fictício', 'residencial': True, 'entrega': True, 'cobranca': True}]})
        cid = item['id']
        cards = api(base, f'/api/clientes/{cid}/cartoes')
        endings = {card['ultimosDigitos'] for card in cards}
        for number, brand in NUMEROS_TESTE[:3 if index == 0 else 1]:
            if number[-4:] not in endings:
                api(base, f'/api/clientes/{cid}/cartoes', {'numero': number, 'codigoSeguranca': '123', 'bandeira': brand,
                    'titular': name, 'validade': '12/39', 'preferencial': False})
        if item['ativo'] and api(base, f'/api/clientes/{cid}/chat/preferencias', profile=cid)['finalidade'] == 'GERAL':
            api(base, f'/api/clientes/{cid}/chat/preferencias', {'finalidade': purpose, 'orcamento': 4000,
                'categorias': [categories[n] for n in interests], 'componentes': ''}, 'PUT', cid)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--banco', default='Tech_store', help='Banco local usado pela aplicação')
    banco = parser.parse_args().banco
    if not re.fullmatch(r'[A-Za-z][A-Za-z0-9_]{0,62}', banco):
        parser.error('Informe um nome de banco válido.')
    settings = config()
    if settings.get('DB_SCHEMA','public') != 'public':
        raise SystemExit('Use DB_SCHEMA=public para a carga principal.')
    base = f"http://127.0.0.1:{int(settings.get('SERVER_PORT','8080'))}"
    app = api(base, '/actuator/info')['app']
    if (app.get('ambiente'), app.get('schema')) != ('local','public'):
        raise SystemExit('Inicie a API no perfil normal, no schema public.')
    domains = api(base, '/api/dominios/catalogo')
    categories = {c['nome']: c['id'] for c in domains['categorias']}
    database_ids = set(postgres(settings, banco, '-At', '-c', 'SELECT id FROM public.categorias').splitlines())
    if not database_ids or database_ids != set(categories.values()):
        raise SystemExit('A API em execução e o .env desta cópia apontam para bases diferentes.')
    group = next(g['id'] for g in domains['grupos'] if g['nome'] == 'Padrão')
    preparar_catalogo(base, categories, group)
    preparar_clientes(base, categories)
    print(postgres(settings, banco, '-f', str(ROOT / 'banco/03-historico-demo.sql')))


if __name__ == '__main__':
    main()
