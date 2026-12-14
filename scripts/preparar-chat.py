"""Massa fictícia para o chatbot; os preços e as fontes são versionados."""
import argparse
import json
import random
import os
import shutil
import uuid
import subprocess
from decimal import Decimal
from pathlib import Path
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]


def api(base, path, data=None, method=None, profile="ADMIN"):
    payload = None if data is None else json.dumps(data, ensure_ascii=False).encode("utf-8")
    req = Request(base + path, data=payload, method=method or ("POST" if data is not None else "GET"),
                  headers={"Content-Type": "application/json; charset=utf-8", "X-Perfil": profile})
    with urlopen(req, timeout=180) as response:
        text = response.read().decode("utf-8")
        return json.loads(text) if text else None


def cpf(seed):
    numbers = [random.Random(seed + n).randrange(10) for n in range(9)]
    for size in (9, 10):
        digit = sum(value * (size + 1 - n) for n, value in enumerate(numbers)) * 10 % 11
        numbers.append(0 if digit == 10 else digit)
    return "".join(map(str, numbers))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--api", default="http://localhost:8080/api")
    parser.add_argument("--schema", choices=("public", "techstore_e2e"), default="public")
    parser.add_argument("--saida", default=str(ROOT / ".codex-tmp/chat/base-principal.json"))
    parser.add_argument("--historico-2025-2026", action="store_true", help="Acrescenta vendas variadas de janeiro/2025 a novembro/2026")
    parser.add_argument("--execucao-id", default="")
    args = parser.parse_args()
    if args.execucao_id:
        uuid.UUID(args.execucao_id)
    supplier_name = "Fornecedor de demonstração Chatbot" + (" " + args.execucao_id if args.execucao_id else "")
    if (args.schema == "public") != (":8080/" in args.api):
        raise ValueError("A porta deve corresponder ao schema principal ou e2e.")
    repositorio = Path(os.environ.get("MAVEN_USER_HOME", Path.home() / ".m2")) / "repository"
    drivers = sorted(p for p in (repositorio / "org/postgresql/postgresql").glob("*/*.jar")
                     if p.stem == "postgresql-" + p.parent.name)
    if not drivers:
        raise FileNotFoundError("Driver JDBC ausente. Compile o Backend com o Maven Wrapper e confira MAVEN_USER_HOME.")
    nome_java = "java.exe" if os.name == "nt" else "java"
    java = Path(os.environ["JAVA_HOME"]) / "bin" / nome_java if os.environ.get("JAVA_HOME") else shutil.which(nome_java)
    if java is None or not Path(java).is_file():
        raise FileNotFoundError("Configure JAVA_HOME ou inclua o Java 25 no PATH.")
    sources = json.loads((ROOT / "training/dados/precos-hardware-2026-11-23.json").read_text(encoding="utf-8"))
    domains = api(args.api, "/dominios/catalogo")
    products = api(args.api, "/produtos")
    group = next(g for g in domains["grupos"] if g["nome"] == "Padrão")
    suppliers = api(args.api, "/fornecedores")
    supplier = next((s for s in suppliers if s["nome"] == supplier_name), None)
    if supplier is None:
        supplier = api(args.api, "/fornecedores", {"nome": supplier_name})
    product_ids = []
    for product_index, item in enumerate(sources["produtos"]):
        barcode = f"TS-CYP-{args.execucao_id}-{product_index}" if args.execucao_id else "TS-" + uuid.uuid4().hex
        product = next((p for p in products if (p["codigoBarras"] == barcode if args.execucao_id else p["nome"] == item["nome"])), None)
        if product is None:
            medidas = {"Processadores": (0.6, 4, 4, 0.05), "Memórias RAM": (3.5, 13.5, 0.8, 0.05),
                       "Armazenamento": (0.3, 2.2, 8, 0.01), "Placas-mãe": (3.5, 24.4, 24.4, 0.8)}.get(item["categoria"], (5, 13, 30, 1.2))
            category = next(c for c in domains["categorias"] if c["nome"] == item["categoria"])
            product = api(args.api, "/produtos", {"nome": item["nome"], "marca": item["marca"],
                "descricao": item["descricao"], "imagem": item["imagem"], "preco": float(item["preco"]),
                "custo": float((Decimal(item["preco"]) * Decimal("0.65")).quantize(Decimal("0.01"))),
                "quantidade": 0, "ativo": True, "grupoPrecificacaoId": group["id"], "categorias": [category["id"]],
                "codigoBarras": barcode, "alturaCm": medidas[0], "larguraCm": medidas[1], "profundidadeCm": medidas[2], "pesoKg": medidas[3]})
        if product["quantidade"] == 0:
            api(args.api, "/estoque/entradas", {"produtoId": product["id"], "fornecedorId": supplier["id"],
                "quantidade": 80, "custoUnitario": product["custo"], "dataEntrada": "2026-11-23"})
            product = api(args.api, "/produtos/" + product["id"])
        if Decimal(str(product["preco"])) != Decimal(item["preco"]):
            product = api(args.api, "/produtos/" + product["id"], {**product,
                "categorias": [c["id"] for c in product["categorias"]], "preco": float(item["preco"])}, "PUT")
        product_ids.append(product["id"])
    customers = api(args.api, "/clientes")
    clients = []
    for index, (name, email, city, cep, purpose, categories) in enumerate([
        ("Lucas Paulino", "lucas.paulino@techstore.test", "Arujá", "07400000", "JOGOS", ["Placas de vídeo", "Processadores"]),
        ("João da Silva", "joao.silva@techstore.test", "Mogi das Cruzes", "08710000", "PRODUTIVIDADE", ["Armazenamento", "Memórias RAM"]),
    ]):
        if args.execucao_id:
            email = f"cypress-{args.execucao_id}-{email}"
        client = next((c for c in customers if c["email"] == email), None)
        if client is None:
            client = api(args.api, "/clientes", {"nome": name, "genero": "Masculino", "cpf": cpf(20261123 + index * 97 + (uuid.UUID(args.execucao_id).int % 100000000 if args.execucao_id else 0)),
                "email": email, "dataNascimento": "1998-06-15", "tipoTelefone": "Celular", "ddd": "11", "telefone": "987654321",
                "senha": "Local@Teste2026", "confirmacaoSenha": "Local@Teste2026", "enderecos": [{"nome": "Casa",
                "tipoResidencia": "Casa", "tipoLogradouro": "Rua", "logradouro": "Da Demonstração", "numero": "15",
                "bairro": "Centro", "cep": cep, "cidade": city, "estado": "SP", "pais": "Brasil", "observacoes": "Endereço fictício",
                "residencial": True, "entrega": True, "cobranca": True}]})
        if not api(args.api, f"/clientes/{client['id']}/cartoes"):
            api(args.api, f"/clientes/{client['id']}/cartoes", {"numero": "4111111111111111", "codigoSeguranca": "123",
                "bandeira": "Visa", "titular": name, "validade": "12/30", "preferencial": True})
        interests = [c["id"] for c in domains["categorias"] if c["nome"] in categories]
        api(args.api, f"/clientes/{client['id']}/chat/preferencias", {"finalidade": purpose, "orcamento": 4000,
            "categorias": interests, "componentes": ""}, "PUT", client["id"])
        clients.append({"id": client["id"], "nome": client["nome"], "finalidade": purpose})
    comando = [str(java), "-Dfile.encoding=UTF-8", "-Dtechstore.fixture.run=" + args.execucao_id, "--class-path", str(drivers[-1]),
        str(ROOT / "scripts/PrepararHistoricoChat.java"), str(ROOT / ".env"), args.schema,
        clients[0]["id"], clients[1]["id"], ",".join(product_ids)]
    if args.historico_2025_2026:
        comando.append("--historico-2025-2026")
    run = subprocess.run(comando, check=True, capture_output=True, text=True, encoding="utf-8")
    result = {"clientes": clients, "produtos": product_ids, "historico": json.loads(run.stdout), "fontes": sources}
    target = Path(args.saida)
    target.parent.mkdir(parents=True, exist_ok=True)
    target.write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps({"clientes": clients, "produtos": product_ids, "historico": result["historico"], "arquivo": str(target)}, ensure_ascii=False))


if __name__ == "__main__":
    main()
