"""Gabarito (arquivo -> SKU esperado). Só para AVALIAR; o app nunca lê nomes de arquivo."""
import csv, hashlib, sys
from pathlib import Path

DATA = Path(__file__).parent / "data"
GT = DATA / "test_ground_truth.csv"
FIELDS = ["file", "origem", "idioma", "sku_esperado", "sha256", "colecao", "numero"]

def sha(p: Path) -> str:
    return hashlib.sha256(p.read_bytes()).hexdigest()

def rows_for(folder: Path, origem: str):
    for p in sorted(folder.glob("*.*")):
        stem = p.stem
        parts = stem.split("-")
        if len(parts) < 5:
            continue
        # SKU = <id da coleção>-<número>-<IDIOMA>-<VERSÃO>-<CONDIÇÃO>; o id da coleção pode ter "-"
        yield {"file": f"{folder.name}/{p.name}", "origem": origem, "idioma": parts[-3],
               "sku_esperado": stem, "sha256": sha(p), "colecao": "-".join(parts[:-4]), "numero": parts[-4]}

def main():
    existing = {}
    if GT.exists():
        with GT.open(encoding="utf-8") as f:
            existing = {r["file"]: r for r in csv.DictReader(f)}
    for folder in sorted(d for d in DATA.iterdir() if d.is_dir()):
        origem = "galeria_usuario" if folder.name.startswith("user") else "dataset"
        for r in rows_for(folder, origem):
            existing[r["file"]] = r
    with GT.open("w", newline="", encoding="utf-8") as f:
        w = csv.DictWriter(f, FIELDS); w.writeheader(); w.writerows(existing.values())
    print(len(existing), "linhas em", GT)

if __name__ == "__main__":
    main()
