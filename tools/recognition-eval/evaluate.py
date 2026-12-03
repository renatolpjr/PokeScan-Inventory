"""Roda o reconhecimento sobre o dataset baixado e valida os dados de cada carta.

Para cada carta da amostra:
  1. simula uma foto (perspectiva, rotação, fundo, luz, desfoque, ruído, JPEG) a partir
     da imagem oficial em alta — assim o desempate visual não compara a imagem com ela mesma;
  2. roda o pipeline (pipeline.py) em cada variante;
  3. valida: id reconhecido == id real; nome, número e coleção do resultado == os da carta;
     e mede a leitura do OCR (sigla, número, nome, PS/HP) contra os dados oficiais.

Uso:
    python evaluate.py --data data --model <...>/mobilenet_v3_small_embedder.tflite --out results
"""

from __future__ import annotations

import argparse
import csv
import json
import random
import sys
import time
import urllib.request
import zlib
from collections import Counter, defaultdict
from pathlib import Path

import cv2
import numpy as np

import pipeline as pl

USER_AGENT = "PokeScanInventory-eval/1.0"


# ---------------------------------------------------------------- foto simulada
def simulate_photo(card_bgr: np.ndarray, seed: str) -> np.ndarray:
    rng = random.Random(seed)
    canvas_w, canvas_h = 1200, 1600  # 3:4 retrato, como a câmera do app
    base = np.array([rng.randint(40, 200) for _ in range(3)], dtype=np.float32)
    noise = np.random.default_rng(zlib.crc32(seed.encode())).normal(0, 12, (canvas_h, canvas_w, 1))
    canvas = np.clip(base + noise, 0, 255).astype(np.uint8)

    ch = int(canvas_h * rng.uniform(0.62, 0.80))
    cw = int(ch * pl.CARD_RATIO)
    card = cv2.resize(card_bgr, (cw, ch), interpolation=cv2.INTER_AREA)
    cx = canvas_w / 2 + rng.uniform(-0.06, 0.06) * canvas_w
    cy = canvas_h / 2 + rng.uniform(-0.05, 0.05) * canvas_h

    src = np.array([[0, 0], [cw, 0], [cw, ch], [0, ch]], dtype=np.float32)
    angle = np.deg2rad(rng.uniform(-7, 7))
    rot = np.array([[np.cos(angle), -np.sin(angle)], [np.sin(angle), np.cos(angle)]])
    centered = src - [cw / 2, ch / 2]
    dst = centered @ rot.T + [cx, cy]
    jitter = 0.05 * cw
    dst = dst + np.array([[rng.uniform(-jitter, jitter), rng.uniform(-jitter, jitter)] for _ in range(4)])
    matrix = cv2.getPerspectiveTransform(src, dst.astype(np.float32))
    warped = cv2.warpPerspective(card, matrix, (canvas_w, canvas_h))
    mask = cv2.warpPerspective(np.full((ch, cw), 255, np.uint8), matrix, (canvas_w, canvas_h))
    photo = np.where(mask[..., None] > 0, warped, canvas)

    # Luz desigual + brilho/contraste.
    gradient = np.linspace(rng.uniform(0.75, 1.0), rng.uniform(1.0, 1.2), canvas_w, dtype=np.float32)
    photo = photo.astype(np.float32) * gradient[None, :, None]
    photo = photo * rng.uniform(0.85, 1.1) + rng.uniform(-15, 15)
    photo = np.clip(photo, 0, 255).astype(np.uint8)
    k = rng.choice([1, 3, 3, 5])
    if k > 1:
        photo = cv2.GaussianBlur(photo, (k, k), 0)
    ok, buf = cv2.imencode(".jpg", photo, [cv2.IMWRITE_JPEG_QUALITY, rng.randint(70, 90)])
    return cv2.imdecode(buf, cv2.IMREAD_COLOR)


# ---------------------------------------------------------------- referências (CandidateImageProvider)
class ReferenceImages:
    def __init__(self, cache_dir: Path) -> None:
        self.cache_dir = cache_dir
        cache_dir.mkdir(parents=True, exist_ok=True)
        self.memory: dict[str, np.ndarray | None] = {}

    def __call__(self, card: dict) -> np.ndarray | None:
        card_id = card["id"]
        if card_id in self.memory:
            return self.memory[card_id]
        path = self.cache_dir / f"{card_id}.low.webp"
        image = None
        if not path.exists() and card.get("image"):
            try:
                req = urllib.request.Request(f"{card['image']}/low.webp", headers={"User-Agent": USER_AGENT})
                with urllib.request.urlopen(req, timeout=30) as resp:
                    path.write_bytes(resp.read())
            except Exception:  # noqa: BLE001 — o app também segue sem a imagem
                pass
        if path.exists():
            image = cv2.imdecode(np.fromfile(str(path), np.uint8), cv2.IMREAD_COLOR)
        self.memory[card_id] = image
        return image


# ---------------------------------------------------------------- validação
def norm(value) -> str:
    return pl._normalize_text(pl.strip_accents(str(value or "")))


def _name_matches(read: str | None, expected: str) -> bool:
    got, want = norm(read), norm(expected)
    return bool(got) and (got in want or want in got)


def validate(sample: dict, result: pl.Result, catalog_by_id: dict, mapping: dict) -> dict:
    predicted = catalog_by_id.get(result.best_id) if result.best_id else None
    ocr = result.ocr
    return {
        "id_correct": result.best_id == sample["id"],
        "name_correct": bool(predicted) and predicted["name"] == sample["name"],
        "number_correct": bool(predicted) and predicted["localId"] == sample["localId"],
        "set_correct": bool(predicted) and predicted["setId"] == sample["setId"],
        "in_top3": sample["id"] in [cid for cid, _ in result.top],
        "ocr_set_code_ok": bool(sample.get("abbreviation")) and (ocr.set_code or "") == sample["abbreviation"].upper(),
        "ocr_set_resolved_ok": pl.resolve_printed_code(ocr.set_code, mapping) == sample["setId"],
        "ocr_number_ok": bool(ocr.card_number) and pl._norm_number(ocr.card_number).lstrip("0") == pl._norm_number(sample["localId"]).lstrip("0"),
        "ocr_name_ok": _name_matches(ocr.card_name, sample["name"]),
        "ocr_hp_ok": sample.get("hp") is None or (ocr.hp is not None and str(ocr.hp) == str(sample.get("hp"))),
    }


def proposal_codes(api_codes: dict, catalog_cards: list[dict]) -> dict:
    """Siglas oficiais da API + o próprio id da coleção (cartas japonesas imprimem ex. "SV1S").

    As chaves passam pela mesma normalização do PrintedCodeResolver (0->O, 1->I, 5->S...).
    """
    def key(code: str) -> str:
        return pl.resolve_key(code)

    mapping = {}
    for set_id in {c["setId"] for c in catalog_cards}:
        mapping.setdefault(key(set_id), set_id)
    for code, set_id in {**api_codes, **pl.APP_PRINTED_CODES}.items():
        mapping[key(code)] = set_id
    return mapping


def rate(rows: list[dict], key: str) -> float:
    return 100.0 * sum(1 for r in rows if r[key]) / len(rows) if rows else 0.0


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--data", default="data")
    parser.add_argument("--model", required=True)
    parser.add_argument("--out", default="results")
    parser.add_argument("--limit", type=int, default=0)
    args = parser.parse_args()

    data = Path(args.data)
    out = Path(args.out)
    (out / "photos").mkdir(parents=True, exist_ok=True)
    samples = json.loads((data / "samples.json").read_text(encoding="utf-8"))
    if args.limit:
        samples = samples[: args.limit]
    catalog_cards = json.loads((data / "catalog.json").read_text(encoding="utf-8"))
    api_codes = json.loads((data / "abbreviations.json").read_text(encoding="utf-8"))
    catalog = pl.Catalog(catalog_cards)
    catalog_by_id = {c["id"]: c for c in catalog_cards}

    variants = [
        pl.Variant("app_atual", pl.APP_PRINTED_CODES, pt_hp_label=False),
        pl.Variant("proposta", proposal_codes(api_codes, catalog_cards), pt_hp_label=True, smart_lookup=True),
    ]
    ocr = pl.Ocr()
    embedder = pl.Embedder(Path(args.model))
    references = ReferenceImages(data / "cache" / "low")

    rows = []
    started = time.time()
    for index, sample in enumerate(samples, 1):
        query = cv2.imdecode(np.fromfile(str(data / sample["queryPath"]), np.uint8), cv2.IMREAD_COLOR)
        photo = simulate_photo(query, sample["id"])
        cv2.imwrite(str(out / "photos" / f"{sample['id']}.jpg"), photo)
        try:
            analysis = pl.analyze(photo, ocr, embedder)
        except Exception as e:  # noqa: BLE001 — ex.: OCR sem memória; registra e segue
            print(f"  ! {sample['id']}: {type(e).__name__}", file=sys.stderr, flush=True)
            analysis = pl.Analysis(photo, "ERRO", "", embedder.embed(photo), {})
        for variant in variants:
            result = pl.recognize(analysis, variant, catalog, embedder, references)
            checks = validate(sample, result, catalog_by_id, variant.printed_codes)
            rows.append(
                {
                    "variant": variant.name,
                    "id": sample["id"],
                    "setId": sample["setId"],
                    "serie": sample.get("serie"),
                    "name": sample["name"],
                    "localId": sample["localId"],
                    "predicted": result.best_id or "",
                    "confidence": result.confidence,
                    "status": result.status,
                    "candidate_source": result.candidate_source,
                    "preprocess": result.preprocess_path,
                    "ocr_set_code": result.ocr.set_code or "",
                    "ocr_number": result.ocr.card_number or "",
                    "ocr_name": result.ocr.card_name or "",
                    "ocr_hp": result.ocr.hp or "",
                    "ocr_text": result.ocr.raw_text.replace("\n", " | ")[:400],
                    **checks,
                }
            )
        if index % 10 == 0 or index == len(samples):
            print(f"  {index}/{len(samples)} cartas · {time.time() - started:.0f}s", flush=True)

    with (out / "results.csv").open("w", newline="", encoding="utf-8-sig") as fh:
        writer = csv.DictWriter(fh, fieldnames=list(rows[0].keys()))
        writer.writeheader()
        writer.writerows(rows)

    summary = {}
    for variant in variants:
        vrows = [r for r in rows if r["variant"] == variant.name]
        auto = [r for r in vrows if r["status"] == "AUTO_APPROVED"]
        by_set = defaultdict(list)
        for r in vrows:
            by_set[r["setId"]].append(r)
        summary[variant.name] = {
            "cards": len(vrows),
            "sets": len(by_set),
            "id_correct_pct": rate(vrows, "id_correct"),
            "name_correct_pct": rate(vrows, "name_correct"),
            "number_correct_pct": rate(vrows, "number_correct"),
            "set_correct_pct": rate(vrows, "set_correct"),
            "in_top3_pct": rate(vrows, "in_top3"),
            "auto_approved": len(auto),
            "auto_approved_wrong": sum(1 for r in auto if not r["id_correct"]),
            "unidentified": sum(1 for r in vrows if r["status"] == "UNIDENTIFIED"),
            "candidate_source": dict(Counter(r["candidate_source"] for r in vrows)),
            "preprocess": dict(Counter(r["preprocess"] for r in vrows)),
            "ocr_set_code_pct": rate(vrows, "ocr_set_code_ok"),
            "ocr_set_resolved_pct": rate(vrows, "ocr_set_resolved_ok"),
            "ocr_number_pct": rate(vrows, "ocr_number_ok"),
            "ocr_name_pct": rate(vrows, "ocr_name_ok"),
            "ocr_hp_pct": rate(vrows, "ocr_hp_ok"),
            "sets_all_correct": sum(1 for v in by_set.values() if all(r["id_correct"] for r in v)),
            "sets_none_correct": sum(1 for v in by_set.values() if not any(r["id_correct"] for r in v)),
            "by_serie": {
                serie: round(rate([r for r in vrows if r["serie"] == serie], "id_correct"), 1)
                for serie in sorted({r["serie"] or "?" for r in vrows})
            },
        }
    (out / "summary.json").write_text(json.dumps(summary, ensure_ascii=False, indent=1), encoding="utf-8")
    print(json.dumps(summary, ensure_ascii=False, indent=1))
    return 0


if __name__ == "__main__":
    sys.exit(main())
