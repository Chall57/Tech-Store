"""Prepara outra versão com vendas e feedback revisado; não simula treinamento."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import sys
from urllib.request import Request, urlopen

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--versao", required=True, help="Ex.: chat-v2; cada conjunto diferente recebe uma nova versão")
    parser.add_argument("--api", default="http://localhost:8080/api")
    args = parser.parse_args()
    if not re.fullmatch(r"[A-Za-z0-9._-]{1,80}", args.versao):
        raise ValueError("Identificador de versão inválido.")
    target = ROOT / "outputs/treinamento" / args.versao
    if (target / "manifesto.json").exists():
        raise ValueError("Esta pasta já contém um conjunto de dados; use outra versão para preservar a rastreabilidade.")
    subprocess.run([sys.executable, str(ROOT / "training/preparar_dataset.py"), "--api", args.api, "--saida", str(target)], check=True)
    manifest = json.loads((target / "manifesto.json").read_text(encoding="utf-8"))
    headers = {"X-Perfil": "ADMIN", "Content-Type": "application/json"}
    with urlopen(Request(args.api + "/admin/chat/treinamentos", headers=headers), timeout=15) as response:
        previous = json.load(response)
    digest = manifest["arquivos"]["treino"]["sha256"]
    if any(v["dataset_sha256"] == digest for v in previous):
        raise ValueError("Os dados de treino não mudaram em relação a uma versão existente. Registre e revise novos feedbacks ou novas vendas antes do próximo ciclo.")
    payload = {"versao": args.versao, "modeloBase": "unsloth/Llama-3.2-3B-Instruct", "datasetSha256": digest,
        "exemplosVendas": manifest["origens"].get("VENDAS_ENTREGUE", 0),
        "exemplosFeedback": sum(v for k, v in manifest["origens"].items() if k.startswith("FEEDBACK")),
        "configuracao": {"metodo": "QLoRA/SFT", "r": 8, "alpha": 16, "epocas": 1, "seed": 3407, "divisao": manifest["arquivos"],
            "observacao": "Contagens preparadas incluem treino, validação e teste; consumo efetivo é registrado no resultado do treinamento."}}
    with urlopen(Request(args.api + "/admin/chat/treinamentos", data=json.dumps(payload).encode(), headers=headers), timeout=15) as response:
        registered = json.load(response)
    subprocess.run([sys.executable, str(ROOT / "training/gerar_notebook.py"), "--dados", str(target), "--versao", args.versao], check=True)
    print(json.dumps({"versao": registered["versao"], "estado": registered["estado"], "notebook": str(target / "TechStore_QLoRA.ipynb")}, ensure_ascii=False))


if __name__ == "__main__":
    main()
