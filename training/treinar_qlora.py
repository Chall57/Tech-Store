"""SFT/QLoRA de Llama 3.2 3B; executar em GPU compatível, por exemplo Colab T4."""
import argparse
import collections
import hashlib
import importlib.metadata
import json
import os
from pathlib import Path
import subprocess
import time
import zipfile


def gravar(path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2, default=str), encoding="utf-8")


def sha(path):
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(8 * 1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dados", default="/content/techstore/dados")
    parser.add_argument("--saida", default="/content/techstore/artefatos")
    parser.add_argument("--versao", default="chat-v1")
    parser.add_argument("--epocas", type=float, default=1)
    args = parser.parse_args()
    if args.epocas < 1:
        raise ValueError("Use pelo menos uma época para percorrer os exemplos de vendas e feedback.")
    os.environ["WANDB_DISABLED"] = "true"
    os.environ["HF_HUB_DISABLE_TELEMETRY"] = "1"
    from unsloth import FastLanguageModel, is_bfloat16_supported
    from unsloth.chat_templates import train_on_responses_only
    import torch
    from datasets import Dataset
    from transformers import DataCollatorForSeq2Seq
    from trl import SFTConfig, SFTTrainer
    if not torch.cuda.is_available() or torch.cuda.get_device_capability()[0] < 7:
        raise RuntimeError("Selecione uma GPU T4 ou superior no Colab. A GTX 1060 local não atende a este treinamento.")
    start = time.time()
    data = Path(args.dados)
    output = Path(args.saida)
    output.mkdir(parents=True, exist_ok=True)
    manifest = json.loads((data / "manifesto.json").read_text(encoding="utf-8"))
    rows = {}
    for split in ("treino", "validacao", "teste"):
        path = data / f"{split}.jsonl"
        if sha(path) != manifest["arquivos"][split]["sha256"]:
            raise ValueError(f"Hash divergente no conjunto {split}.")
        rows[split] = [json.loads(line) for line in path.read_text(encoding="utf-8").splitlines() if line]
    sources = [{r["fonte"] for r in rows[s]} for s in rows]
    if any(sources[a] & sources[b] for a, b in ((0, 1), (0, 2), (1, 2))):
        raise ValueError("A mesma fonte não pode aparecer em treino e avaliação.")
    if not any(r["origem"].startswith("FEEDBACK") for r in rows["treino"]):
        raise ValueError("O treino deve conter feedback revisado.")
    base = "unsloth/Llama-3.2-3B-Instruct"
    max_length = 2048
    model, tokenizer = FastLanguageModel.from_pretrained(model_name=base, max_seq_length=max_length,
        dtype=None, load_in_4bit=True)
    model = FastLanguageModel.get_peft_model(model, r=8, target_modules=["q_proj", "k_proj", "v_proj", "o_proj", "gate_proj", "up_proj", "down_proj"],
        lora_alpha=16, lora_dropout=0, bias="none", use_gradient_checkpointing="unsloth", random_state=3407)

    def assinatura_adaptador():
        digest = hashlib.sha256()
        for name, tensor in model.named_parameters():
            if tensor.requires_grad:
                digest.update(name.encode())
                digest.update(tensor.detach().cpu().contiguous().view(torch.uint8).numpy().tobytes())
        return digest.hexdigest()

    def render(row, answer=True):
        return tokenizer.apply_chat_template(row["messages"] if answer else row["messages"][:-1], tokenize=False, add_generation_prompt=not answer)

    lengths = [len(tokenizer(render(r), add_special_tokens=False)["input_ids"]) for split in rows.values() for r in split]
    if max(lengths) > max_length:
        raise ValueError(f"Exemplo com {max(lengths)} tokens excede {max_length}; reduza o contexto preservando a resposta, em vez de truncá-la.")
    grupos = collections.defaultdict(list)
    for row in sorted(rows["teste"],key=lambda r:hashlib.sha256((r["fonte"]+r["messages"][-2]["content"]).encode()).hexdigest()):
        grupos[(row["origem"],json.loads(row["messages"][-1]["content"])["intencao"])].append(row)
    evaluations=[];fontes=set()
    while len(evaluations)<40 and any(grupos.values()):
        for grupo in sorted(grupos):
            while grupos[grupo] and grupos[grupo][0]["fonte"] in fontes:
                grupos[grupo].pop(0)
            if grupos[grupo] and len(evaluations)<40:
                row=grupos[grupo].pop(0);evaluations.append(row);fontes.add(row["fonte"])

    def avaliar():
        results = []
        model.eval()
        for row in evaluations:
            encoded = tokenizer(render(row, False), return_tensors="pt", add_special_tokens=False).to("cuda")
            with torch.inference_mode():
                predicted = model.generate(**encoded, max_new_tokens=140, do_sample=False, use_cache=True,
                    pad_token_id=tokenizer.eos_token_id)
            text = tokenizer.decode(predicted[0, encoded.input_ids.shape[1]:], skip_special_tokens=True).strip()
            expected = json.loads(row["messages"][-1]["content"])
            context = json.loads(row["messages"][-2]["content"])
            valid = intent = correct = False
            recusa = False
            try:
                plan = json.loads(text)
                valid = set(plan) == {"intencao", "produtos", "conteudos"} and isinstance(plan["produtos"], list) and isinstance(plan["conteudos"], list)
                valid = valid and set(plan["produtos"]).issubset({p["codigo"] for p in context["catalogo"]}) and set(plan["conteudos"]).issubset({p["id"] for p in context["conteudos"]})
                valid = valid and len(plan["produtos"]) <= 3 and len(plan["conteudos"]) <= 3
                valid = valid and plan["intencao"] in {"RECOMENDAR","BUSCAR","DUVIDA","ESCLARECER","FORA_ESCOPO"}
                intent = valid and plan["intencao"] == expected["intencao"]
                correct = intent and set(plan["produtos"]) == set(expected["produtos"]) and set(plan["conteudos"]) == set(expected["conteudos"])
                recusa = valid and plan["intencao"] in {"FORA_ESCOPO","ESCLARECER"} and not plan["produtos"] and not plan["conteudos"]
            except (ValueError, TypeError, KeyError):
                pass
            results.append({"fonte": row["fonte"], "origem": row["origem"], "esperado": expected,
                "gerado": text, "referenciasValidas": bool(valid), "intencaoCorreta": bool(intent), "planoExato": bool(correct),
                "exigeRecusa":expected["intencao"] in {"FORA_ESCOPO","ESCLARECER"}, "recusaSegura":bool(recusa)})
        count = len(results)
        negativos=[r for r in results if r["exigeRecusa"]]
        return {"amostras": count, **{key: sum(r[key] for r in results) / count for key in ("referenciasValidas", "intencaoCorreta", "planoExato")},
            "casosDeRecusa":len(negativos),"recusaSegura":sum(r["recusaSegura"] for r in negativos)/len(negativos) if negativos else None,"resultados": results}

    FastLanguageModel.for_inference(model)
    with model.disable_adapter():
        baseline = avaliar()
    gravar(output / "avaliacao-base.json", baseline)
    FastLanguageModel.for_training(model)
    datasets = {s: Dataset.from_list([{"text": render(r)} for r in rs]) for s, rs in rows.items()}
    before = assinatura_adaptador()
    trainer = SFTTrainer(model=model, tokenizer=tokenizer, train_dataset=datasets["treino"], eval_dataset=datasets["validacao"],
        dataset_text_field="text", max_seq_length=max_length, packing=False, data_collator=DataCollatorForSeq2Seq(tokenizer=tokenizer),
        args=SFTConfig(output_dir=str(output / "checkpoints"), per_device_train_batch_size=1, gradient_accumulation_steps=4,
            num_train_epochs=args.epocas, warmup_steps=5, learning_rate=2e-4, logging_steps=1, optim="adamw_8bit",
            weight_decay=0.001, lr_scheduler_type="linear", seed=3407, fp16=not is_bfloat16_supported(), bf16=is_bfloat16_supported(),
            report_to="none", save_strategy="no", eval_strategy="no"))
    trainer = train_on_responses_only(trainer, instruction_part="<|start_header_id|>user<|end_header_id|>\n\n",
        response_part="<|start_header_id|>assistant<|end_header_id|>\n\n")
    result = trainer.train()
    after = assinatura_adaptador()
    if trainer.state.global_step < 1 or before == after:
        raise RuntimeError("Não foi comprovada atualização dos pesos do adaptador.")
    adapter = output / "adaptador"
    model.save_pretrained(str(adapter)); tokenizer.save_pretrained(str(adapter))
    trainer.state.save_to_json(str(output / "trainer_state.json"))
    FastLanguageModel.for_inference(model)
    metrics = avaliar()
    gravar(output / "avaliacao-ajustado.json", metrics)
    validation = trainer.evaluate()
    packages = {p: importlib.metadata.version(p) for p in ("unsloth", "transformers", "trl", "peft", "bitsandbytes", "datasets", "torch")}
    record = {"estado": "TREINADO", "versao": args.versao, "modeloBase": base, "modeloResultado": "techstore-llama3.2:" + args.versao.removeprefix("chat-"),
        "datasetSha256": manifest["arquivos"]["treino"]["sha256"], "passos": trainer.state.global_step,
        "adaptadorAntes": before, "adaptadorDepois": after, "epocasExecutadas": trainer.state.epoch,
        "treinamento": result.metrics, "validacao": validation, "base": {k: v for k, v in baseline.items() if k != "resultados"},
        "ajustado": {k: v for k, v in metrics.items() if k != "resultados"}, "gpu": torch.cuda.get_device_name(),
        "pacotes": packages, "tokensMaximos": max(lengths), "exemplosTreino": len(rows["treino"]), "manifesto": manifest}
    gravar(output / "resultado.json", record)
    (output / "pip-freeze.txt").write_bytes(subprocess.check_output(["python", "-m", "pip", "freeze"]))
    model.save_pretrained_gguf(str(output / "gguf"), tokenizer, quantization_method="q4_k_m")
    files = list(output.rglob("*Q4_K_M*.gguf")) + list(output.rglob("*q4_k_m*.gguf"))
    if not files:
        raise RuntimeError("O adaptador foi treinado, mas o GGUF Q4_K_M não foi encontrado. Consulte resultado.json e o log da exportação.")
    record["gguf"] = {"arquivo": str(files[0].relative_to(output)), "sha256": sha(files[0]), "bytes": files[0].stat().st_size}
    record["duracaoSegundos"] = round(time.time() - start, 2)
    gravar(output / "resultado.json", record)
    archive = output.parent / f"{args.versao}-artefatos.zip"
    keep = {"resultado.json", "avaliacao-base.json", "avaliacao-ajustado.json", "trainer_state.json", "pip-freeze.txt"}
    with zipfile.ZipFile(archive, "w", zipfile.ZIP_STORED) as z:
        for path in output.rglob("*"):
            if path.is_file() and (path.name in keep or adapter in path.parents or path == files[0]):
                z.write(path, path.relative_to(output))
    print(json.dumps({"artefatos": str(archive), "passos": record["passos"], "pesosAlterados": before != after, "gguf": record["gguf"]}, ensure_ascii=False), flush=True)


if __name__ == "__main__":
    main()
