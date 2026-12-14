"""Coleta respostas reais para revisão e avaliação da massa de demonstração."""
import argparse
import json
import uuid
from pathlib import Path
from urllib.error import HTTPError
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]


def api(base, path, profile, body=None):
    data = None if body is None else json.dumps(body, ensure_ascii=False).encode()
    request = Request(base + path, data=data, headers={"X-Perfil": profile, "Content-Type": "application/json"})
    with urlopen(request, timeout=190) as response:
        return json.load(response)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--api", default="http://localhost:8080/api")
    parser.add_argument("--base", default=str(ROOT / ".codex-tmp/chat/base-principal.json"))
    parser.add_argument("--saida", default=str(ROOT / ".codex-tmp/chat/conversas-para-revisao.json"))
    args = parser.parse_args()
    target = Path(args.saida)
    rows = json.loads(target.read_text(encoding="utf-8")) if target.exists() else []
    clients = json.loads(Path(args.base).read_text(encoding="utf-8"))["clientes"]
    questions = [
        "Quais componentes você me recomenda com base no meu histórico de compras?",
        "Busque uma placa de vídeo até R$ 2.500,00 no catálogo.",
        "Qual a diferença entre memória RAM e SSD?",
        "Posso trocar DDR4 por DDR5 na mesma placa-mãe?",
        "Como escolho um SSD NVMe para o computador?",
        "Sugira conteúdos para planejar um upgrade de hardware.",
    ]
    for client in clients:
        for question in questions:
            if any(r["cliente"] == client["id"] and r["pergunta"] == question for r in rows):
                continue
            root = f"/clientes/{client['id']}/chat/conversas"
            conversation = api(args.api, root, client["id"], {})
            try:
                result = api(args.api, root + f"/{conversation['id']}/mensagens", client["id"],
                             {"chaveOperacao": str(uuid.uuid4()), "texto": question})
                answer = result["mensagens"][-1]
                row = {"cliente": client["id"], "perfil": client["finalidade"], "pergunta": question,
                       "conversa": conversation["id"], "resposta": answer}
                rows.append(row)
                target.parent.mkdir(parents=True, exist_ok=True)
                target.write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding="utf-8")
                print(json.dumps({"perfil": client["finalidade"], "pergunta": question, "modelo": answer["modelo"],
                                  "ms": answer["duracaoMs"], "produtos": [p["nome"] for p in answer["produtos"]],
                                  "texto": answer["texto"]}, ensure_ascii=False), flush=True)
            except HTTPError as error:
                print(json.dumps({"perfil": client["finalidade"], "pergunta": question, "erro": error.code,
                                  "detalhe": error.read().decode("utf-8")}, ensure_ascii=False), flush=True)


if __name__ == "__main__":
    main()
