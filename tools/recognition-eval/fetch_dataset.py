"""Baixa da TCGdex o dataset de validação do reconhecimento.

Para cada coleção do idioma escolhido:
  * guarda o catálogo completo (id, localId, nome, set) — usado na busca de candidatos;
  * escolhe N cartas com imagem (primeira, do meio e última, de forma determinística);
  * baixa a imagem em alta (`high.webp`, vira a "foto" de consulta) e em baixa
    (`low.webp`, a referência que o app compara via embedding).

Uso:
    python fetch_dataset.py --lang pt --per-set 3 --out data
"""

from __future__ import annotations

import argparse
import json
import sys
import time
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

API = "https://api.tcgdex.net/v2"
USER_AGENT = "PokeScanInventory-eval/1.0"


def http_get(url: str, retries: int = 6) -> bytes:
    last: Exception | None = None
    for attempt in range(retries):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
            with urllib.request.urlopen(req, timeout=30) as resp:
                return resp.read()
        except urllib.error.HTTPError as e:
            if e.code == 404:
                raise
            last = e
        except Exception as e:  # rede instável: tenta de novo
            last = e
        # 503/429 = limite da API: espera crescente (1,5 s ... ~30 s).
        time.sleep(min(30.0, 1.5 * (2 ** attempt)))
    raise RuntimeError(f"falha ao baixar {url}: {last}")


def get_json(url: str, cache: Path | None = None):
    if cache is not None and cache.exists():
        return json.loads(cache.read_text(encoding="utf-8"))
    data = json.loads(http_get(url).decode("utf-8"))
    if cache is not None:
        cache.parent.mkdir(parents=True, exist_ok=True)
        cache.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")
    return data


def pick_indices(n_cards: int, per_set: int) -> list[int]:
    """Primeira, do meio e última carta (ou espaçadas uniformemente)."""
    if n_cards <= per_set:
        return list(range(n_cards))
    if per_set == 1:
        return [0]
    step = (n_cards - 1) / (per_set - 1)
    return sorted({round(i * step) for i in range(per_set)})


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--lang", default="pt")
    parser.add_argument("--per-set", type=int, default=3)
    parser.add_argument("--out", default="data")
    parser.add_argument("--workers", type=int, default=4)
    args = parser.parse_args()

    out = Path(args.out)
    (out / "images").mkdir(parents=True, exist_ok=True)

    sets = get_json(f"{API}/{args.lang}/sets")
    print(f"{len(sets)} coleções em '{args.lang}'")

    def load_set(set_brief):
        try:
            return get_json(f"{API}/{args.lang}/sets/{set_brief['id']}", out / "cache" / "sets" / f"{set_brief['id']}.json")
        except Exception as e:  # noqa: BLE001
            print(f"  ! coleção {set_brief['id']}: {e}", file=sys.stderr)
            return None

    with ThreadPoolExecutor(args.workers) as pool:
        set_details = [s for s in pool.map(load_set, sets) if s]

    missing_sets = len(sets) - len(set_details)
    if missing_sets:
        print(f"  ! {missing_sets} coleções não carregaram; rode de novo para completar (há cache)", file=sys.stderr)

    catalog = []
    abbreviations = {}
    set_queues = []
    for detail in set_details:
        set_id = detail["id"]
        abbr = (detail.get("abbreviation") or {}).get("official")
        if abbr:
            abbreviations[abbr.upper()] = set_id
        cards = detail.get("cards", [])
        official_total = (detail.get("cardCount") or {}).get("official")
        for card in cards:
            catalog.append(
                {
                    "id": card["id"],
                    "localId": card["localId"],
                    "name": card["name"],
                    "setId": set_id,
                    "setTotal": official_total,
                    "image": card.get("image"),
                }
            )
        with_image = [c for c in cards if c.get("image")]
        preferred = pick_indices(len(with_image), args.per_set)
        # Ordem de tentativa: as escolhidas e depois as demais (substitutas se faltar imagem).
        order = preferred + [i for i in range(len(with_image)) if i not in preferred]
        meta = {
            "setId": set_id,
            "setName": detail.get("name"),
            "serie": (detail.get("serie") or {}).get("id"),
            "abbreviation": abbr,
        }
        set_queues.append([{**meta, **with_image[i]} for i in order])

    print(f"catálogo: {len(catalog)} cartas; coleções: {len(set_queues)}")

    def download(sample):
        card_id = sample["id"]
        base = sample["image"]
        targets = {"query": f"{base}/high.webp", "reference": f"{base}/low.webp"}
        result = dict(sample)
        try:
            detail = get_json(f"{API}/{args.lang}/cards/{card_id}", out / "cache" / "cards" / f"{card_id}.json")
            result["rarity"] = detail.get("rarity")
            result["hp"] = detail.get("hp")
            result["category"] = detail.get("category")
            for kind, url in targets.items():
                path = out / "images" / f"{card_id}.{kind}.webp"
                if not path.exists():
                    path.write_bytes(http_get(url))
                result[f"{kind}Path"] = str(path.relative_to(out)).replace("\\", "/")
            result["ok"] = True
        except Exception as e:  # noqa: BLE001
            result["ok"] = False
            result["error"] = str(e)
        return result

    def download_set(queue):
        chosen, failures = [], []
        for sample in queue:
            if len(chosen) >= args.per_set or len(failures) >= args.per_set * 4:
                break
            result = download(sample)
            (chosen if result["ok"] else failures).append(result)
        return chosen, failures

    with ThreadPoolExecutor(args.workers) as pool:
        per_set = list(pool.map(download_set, set_queues))

    ok = [r for chosen, _ in per_set for r in chosen]
    failed = [r for _, failures in per_set for r in failures]
    short = [q[0]["setId"] for (chosen, _), q in zip(per_set, set_queues) if q and len(chosen) < args.per_set]
    if short:
        print(f"  ! coleções com menos de {args.per_set} cartas válidas: {short}", file=sys.stderr)
    for r in failed:
        print(f"  ! {r['id']}: {r['error']}", file=sys.stderr)

    (out / "catalog.json").write_text(json.dumps(catalog, ensure_ascii=False), encoding="utf-8")
    (out / "abbreviations.json").write_text(json.dumps(abbreviations, ensure_ascii=False, indent=1), encoding="utf-8")
    (out / "samples.json").write_text(json.dumps(ok, ensure_ascii=False, indent=1), encoding="utf-8")
    print(f"ok: {len(ok)} · substituídas por falha: {len(failed)} · siglas oficiais: {len(abbreviations)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
