"""Confere os artefatos treinados, importa o GGUF no Ollama e registra o resultado."""
import argparse
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
from urllib.request import Request, urlopen
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def sha(path):
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(8 * 1024 * 1024), b""):
            h.update(block)
    return h.hexdigest()


def main():
    p = argparse.ArgumentParser()
    p.add_argument("arquivo", help="ZIP de artefatos baixado do notebook")
    p.add_argument("--api", default="http://localhost:8080/api")
    p.add_argument("--registrar-preparacao", action="store_true", help="Registra os metadados do pacote ao importar o treinamento existente em outra base, como a de testes")
    args = p.parse_args()
    with zipfile.ZipFile(args.arquivo) as z:
        report = json.loads(z.read("resultado.json"))
        if not re.fullmatch(r"[A-Za-z0-9._-]{1,80}", report["versao"]):
            raise ValueError("Identificador de versão inválido.")
        target = ROOT / "outputs/treinamento/importado" / report["versao"]
        target.mkdir(parents=True, exist_ok=True)
        if sum(f.file_size for f in z.infolist()) > 12 * 1024**3:
            raise ValueError("O pacote excede o tamanho esperado para Llama 3.2 3B.")
        for f in z.infolist():
            if not (target / f.filename).resolve().is_relative_to(target.resolve()):
                raise ValueError("Caminho inválido no pacote de artefatos.")
        z.extractall(target)
    report = json.loads((target / "resultado.json").read_text(encoding="utf-8"))
    if report.get("estado") != "TREINADO" or report.get("passos", 0) < 1:
        raise ValueError("O pacote não comprova passos de otimização executados.")
    if not report.get("adaptadorAntes") or report["adaptadorAntes"] == report.get("adaptadorDepois"):
        raise ValueError("Os pesos do adaptador não foram alterados.")
    artifact = report["gguf"]
    gguf = (target / artifact["arquivo"]).resolve()
    if not gguf.is_relative_to(target.resolve()) or sha(gguf) != artifact["sha256"]:
        raise ValueError("O GGUF não corresponde ao hash informado pelo treinamento.")
    with gguf.open("rb") as f:
        if f.read(4) != b"GGUF":
            raise ValueError("Formato GGUF inválido.")
    quality = report["ajustado"]
    if quality["referenciasValidas"] < 0.90 or quality["intencaoCorreta"] < 0.80:
        raise ValueError("O modelo não atingiu o critério inicial de avaliação. Revise os exemplos e realize outra versão de treinamento.")
    if report["versao"] != "chat-v1" and (quality.get("casosDeRecusa",0)<6 or (quality.get("recusaSegura") or 0)<0.95):
        raise ValueError("O modelo não atingiu o critério de recusa de pedidos absurdos. Não será ativado com este resultado.")
    with urlopen(Request(args.api + "/admin/chat/treinamentos", headers={"X-Perfil": "ADMIN"}), timeout=15) as r:
        prepared = next((v for v in json.load(r) if v["versao"] == report["versao"]), None)
    if prepared is None and args.registrar_preparacao:
        manifest = report["manifesto"]
        if manifest["arquivos"]["treino"]["sha256"] != report["datasetSha256"]:
            raise ValueError("O manifesto e o resultado identificam conjuntos diferentes.")
        payload = {"versao": report["versao"], "modeloBase": report["modeloBase"], "datasetSha256": report["datasetSha256"],
            "exemplosVendas": manifest["origens"].get("VENDAS_ENTREGUE", 0),
            "exemplosFeedback": sum(n for origem, n in manifest["origens"].items() if origem.startswith("FEEDBACK")),
            "configuracao": {"metodo": "QLoRA/SFT", "divisao": manifest["arquivos"],
                "observacao": "Metadados importados do mesmo artefato treinado; esta base não representa uma nova execução de treinamento."}}
        req = Request(args.api + "/admin/chat/treinamentos", data=json.dumps(payload).encode(),
            headers={"X-Perfil": "ADMIN", "Content-Type": "application/json"}, method="POST")
        with urlopen(req, timeout=15) as r:
            prepared = json.load(r)
    if not prepared or prepared["dataset_sha256"] != report["datasetSha256"]:
        raise ValueError("O treinamento não corresponde ao conjunto preparado nesta base.")
    ja_registrado = prepared["estado"] in ("TREINADO", "VALIDADO") and prepared["artefato_sha256"] == artifact["sha256"]
    if prepared["estado"] != "PREPARADO" and not ja_registrado:
        raise ValueError("Esta versão já está vinculada a outro artefato; prepare uma nova versão.")
    cli = shutil.which("ollama") or str(Path(os.environ.get("LOCALAPPDATA", "")) / "Programs/Ollama/ollama.exe")
    model = report["modeloResultado"]
    modelfile = target / "Modelfile"
    modelfile.write_text('FROM "' + gguf.as_posix() + '"\nPARAMETER temperature 0\nPARAMETER num_ctx 4096\n', encoding="utf-8")
    subprocess.run([cli, "create", model, "-f", str(modelfile)], check=True)
    if ja_registrado:
        print("O mesmo artefato foi reinstalado no Ollama; o registro de treinamento foi preservado.")
        return
    payload = {"modeloResultado": model, "artefatoSha256": artifact["sha256"], "passos": report["passos"],
        "adaptadorAntes": report["adaptadorAntes"], "adaptadorDepois": report["adaptadorDepois"],
        "metricas": {"base": report["base"], "ajustado": quality, "validacao": report["validacao"], "pacotes": report["pacotes"]}}
    url = args.api + "/admin/chat/treinamentos/" + report["versao"] + "/resultado"
    request = Request(url, data=json.dumps(payload).encode(), headers={"X-Perfil": "ADMIN", "Content-Type": "application/json"}, method="PUT")
    with urlopen(request, timeout=20) as r:
        saved = json.load(r)
    print(json.dumps({"modelo": model, "estado": saved["estado"], "passos": report["passos"],
        "proximoPasso": "Validar a inferência local e a suíte Cypress usando este modelo; após a aprovação, definir OLLAMA_MODEL no .env e reiniciar o backend."}, ensure_ascii=False))


if __name__ == "__main__":
    main()
