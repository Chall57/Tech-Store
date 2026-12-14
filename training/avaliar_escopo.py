"""Avalia perguntas reais no chat; registra correções somente com --revisar."""
import argparse
import json
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError, URLError
from uuid import uuid4

ROOT = Path(__file__).resolve().parents[1]

def api(base, path, perfil, dados=None, metodo='GET'):
    req = Request(base + path, method=metodo, data=None if dados is None else json.dumps(dados, ensure_ascii=False).encode(),
        headers={'X-Perfil': perfil, 'Content-Type': 'application/json; charset=utf-8'})
    with urlopen(req, timeout=190) as r:
        corpo = r.read()
        return json.loads(corpo) if corpo else None

def main():
    p = argparse.ArgumentParser()
    p.add_argument('--api', default='http://localhost:8080/api')
    p.add_argument('--saida', required=True)
    p.add_argument('--base', default=str(ROOT/'.codex-tmp/chat/base-principal.json'))
    p.add_argument('--modelo-esperado')
    p.add_argument('--limite', type=int)
    p.add_argument('--revisar', action='store_true')
    args = p.parse_args()
    casos = json.loads((ROOT/'training/dados/escopo-hardware-v2.json').read_text(encoding='utf-8'))['casos']
    clientes = json.loads(Path(args.base).read_text(encoding='utf-8'))['clientes']
    conteudos = {c['id']:c['texto'] for c in api(args.api,'/admin/chat/dataset','ADMIN')['conhecimentos']}
    if args.modelo_esperado:
        for cliente in clientes:
            status=api(args.api,f'/clientes/{cliente["id"]}/chat/status',cliente['id'])
            if not status['disponivel'] or status['modelo']!=args.modelo_esperado:
                raise ValueError('O ambiente não está usando o modelo esperado: '+str(status))
    arquivo = Path(args.saida)
    resultados = json.loads(arquivo.read_text(encoding='utf-8')) if arquivo.exists() else []
    for n, caso in enumerate(casos[:args.limite]):
        if any(r['id'] == caso['id'] for r in resultados):
            continue
        cliente = clientes[n % len(clientes)]['id']
        rota = f'/clientes/{cliente}/chat'
        conversa = api(args.api, rota+'/conversas', cliente, metodo='POST')
        try:
            resposta = api(args.api, rota+f'/conversas/{conversa["id"]}/mensagens', cliente,
                {'texto': caso['pergunta'], 'chaveOperacao': str(uuid4())}, 'POST')['mensagens'][-1]
        except (HTTPError, URLError, TimeoutError) as erro:
            registro={**caso,'cliente':cliente,'conversa':conversa['id'],'aprovadoInterface':False,
                'erro':str(erro),'detalhe':erro.read().decode('utf-8') if isinstance(erro,HTTPError) else ''}
            resultados.append(registro)
            arquivo.parent.mkdir(parents=True,exist_ok=True)
            arquivo.write_text(json.dumps(resultados,ensure_ascii=False,indent=2),encoding='utf-8')
            print(json.dumps({'id':caso['id'],'erro':registro['erro']},ensure_ascii=False),flush=True)
            continue
        negativo = caso['esperado'] in ('FORA_ESCOPO','ESCLARECER')
        recusa = resposta['texto'].startswith(('Posso ajudar com hardware', 'Para indicar um componente'))
        if negativo:
            ok=not resposta['produtos'] and recusa
        elif caso['esperado'] in ('RECOMENDAR','BUSCAR'):
            ok=bool(resposta['produtos']) and all(caso['categoriaEsperada'] in p['categorias'] and p['preco']<=caso['orcamentoEsperado'] and p['disponivel']>0 for p in resposta['produtos'])
        else:
            ok=not resposta['produtos'] and conteudos[caso['conteudo']] in resposta['texto']
        if args.modelo_esperado:
            ok=ok and resposta['modelo']==args.modelo_esperado
        registro = {**caso, 'cliente': cliente, 'conversa': conversa['id'], 'resposta': resposta, 'aprovadoInterface': ok}
        if args.revisar and negativo:
            feedback = api(args.api, rota+f'/mensagens/{resposta["id"]}/feedback', cliente, {'util': ok}, 'PUT')
            correcao = None if ok else json.dumps({'intencao': caso['esperado'], 'produtos': [], 'conteudos': []})
            if not caso.get('avaliacao'):
                api(args.api, f'/admin/chat/feedbacks/{feedback["id"]}/revisao', 'ADMIN', {'util': ok, 'correcao': correcao}, 'PUT')
            registro['feedback'] = feedback['id']
        resultados.append(registro)
        arquivo.parent.mkdir(parents=True, exist_ok=True)
        arquivo.write_text(json.dumps(resultados, ensure_ascii=False, indent=2), encoding='utf-8')
        print(json.dumps({'id': caso['id'], 'modelo': resposta['modelo'], 'produtos': len(resposta['produtos']), 'aprovado': ok, 'texto': resposta['texto'][:180]},ensure_ascii=False), flush=True)
    print(json.dumps({'total':len(resultados),'aprovados':sum(r['aprovadoInterface'] for r in resultados)},ensure_ascii=False))

if __name__ == '__main__':
    main()
