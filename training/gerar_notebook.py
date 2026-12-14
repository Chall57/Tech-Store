"""Empacota somente dados anonimizados e o treinador; nenhuma credencial é incluída."""
import argparse
import base64
import io
import json
from pathlib import Path
import zipfile

ROOT = Path(__file__).resolve().parents[1]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dados", default=str(ROOT / "outputs/treinamento/chat-v1"))
    parser.add_argument("--versao", default="chat-v1")
    args = parser.parse_args()
    data = Path(args.dados)
    packed = io.BytesIO()
    with zipfile.ZipFile(packed, "w", zipfile.ZIP_DEFLATED) as z:
        for name in ("treino.jsonl", "validacao.jsonl", "teste.jsonl", "manifesto.json"):
            z.write(data / name, "dados/" + name)
        z.write(ROOT / "training/treinar_qlora.py", "treinar_qlora.py")
    payload = base64.b64encode(packed.getvalue()).decode()
    install = '''import subprocess, sys
def pip(*args):
    subprocess.run([sys.executable, "-m", "pip", "install", *args], check=True)
pip("sentencepiece", "protobuf", "datasets==4.3.0", "huggingface_hub>=0.34.0", "hf_transfer")
pip("--no-deps", "unsloth_zoo", "bitsandbytes", "accelerate", "peft", "trl", "triton", "unsloth")
subprocess.run(["unsloth", "install-kernels"], check=True)
pip("--no-deps", "--upgrade", "torchao>=0.16.0")
pip("transformers==4.57.6")
pip("--no-deps", "trl==0.22.2")
print("Dependências instaladas. Próxima célula: treino e avaliação.")
'''
    execute = f'''import base64, io, pathlib, runpy, sys, zipfile
payload = "{payload}"
root = pathlib.Path("/content/techstore")
root.mkdir(exist_ok=True)
with zipfile.ZipFile(io.BytesIO(base64.b64decode(payload))) as z:
    z.extractall(root)
sys.argv = [str(root / "treinar_qlora.py"), "--versao", "{args.versao}"]
runpy.run_path(str(root / "treinar_qlora.py"), run_name="__main__")
'''
    def cell(kind, source):
        return {"cell_type": kind, "metadata": {}, "source": source.splitlines(keepends=True), **({"outputs": [], "execution_count": None} if kind == "code" else {})}
    notebook = {"nbformat": 4, "nbformat_minor": 5, "metadata": {"accelerator": "GPU", "colab": {"name": "Tech Store — QLoRA Llama 3.2 3B"}, "kernelspec": {"name": "python3", "display_name": "Python 3"}}, "cells": [
        cell("markdown", "# Tech Store — ajuste fino de Llama 3.2 3B\n\nRNF0044 (IA). Selecione **Ambiente de execução → Alterar tipo de ambiente → GPU T4**, depois **Executar tudo**.\n\nEste notebook contém exemplos derivados das vendas ENTREGUE e avaliações revisadas da massa de teste. Não contém credenciais, nomes de clientes, cartões, CPF ou endereços. O treinamento altera pesos LoRA; contexto, prompt e quantização não contam como treinamento.\n\nSão gerados o adaptador, o GGUF, as avaliações antes/depois, os hashes e o registro dos passos. A execução ainda precisa ocorrer; um notebook sem saídas não comprova o treinamento. Não é necessário montar o Google Drive nem publicar o modelo."),
        cell("code", install), cell("code", execute),
        cell("code", f'from pathlib import Path\nimport json\nfrom google.colab import files\nresultado=json.loads(Path("/content/techstore/artefatos/resultado.json").read_text())\nprint(json.dumps({{k:resultado[k] for k in ("versao","passos","adaptadorAntes","adaptadorDepois","base","ajustado","gguf")}},ensure_ascii=False,indent=2))\nfiles.download("/content/techstore/{args.versao}-artefatos.zip")\n'),
    ]}
    output = data / "TechStore_QLoRA.ipynb"
    output.write_text(json.dumps(notebook, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps({"notebook": str(output), "pacoteBytes": len(packed.getvalue())}, ensure_ascii=False))


if __name__ == "__main__":
    main()
