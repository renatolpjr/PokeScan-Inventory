"""Baixa cartas reais da TCGdex (EN/PT/JA): 3 por coleção (início, meio, fim), coleções sorteadas (seed fixa)."""
import re, random, sys, json, time
from pathlib import Path
import requests

API = "https://api.tcgdex.net/v2"
DATA = Path(__file__).parent / "data"
SKU_LANG = {"en": "EN", "pt": "PT", "ja": "JA"}
SETS_PER_LANG = int(sys.argv[1]) if len(sys.argv) > 1 else 8
s = requests.Session()

def get(url):
    for i in range(4):
        r = s.get(url, timeout=30)
        if r.status_code == 200:
            return r
        time.sleep(1 + i)
    r.raise_for_status()

for lang in ("en", "pt", "ja"):
    out = DATA / f"ds_{lang}"; out.mkdir(parents=True, exist_ok=True)
    sets = get(f"{API}/{lang}/sets").json()
    rng = random.Random(20261211)
    cand = [x for x in sets if (x.get("cardCount") or {}).get("total", 0) >= 30
            and not re.match(r"^[AB]\d", x["id"]) and "promo" not in x["name"].lower() and not x["id"].lower().startswith(("svp", "swshp", "smp", "xyp", "bwp"))]  # sem TCG Pocket nem promos
    rng.shuffle(cand)
    chosen, meta = 0, []
    for st in cand:
        if chosen >= SETS_PER_LANG:
            break
        detail = get(f"{API}/{lang}/sets/{st['id']}").json()
        cards = [c for c in detail.get("cards", []) if c.get("image")]
        if len(cards) < 12:
            continue
        picks = [cards[0], cards[len(cards) // 2], cards[-1]]
        ok = True
        for c in picks:
            sku = f"{c['id']}-{SKU_LANG[lang]}-NRM-NM".upper()
            dest = out / f"{sku}.jpg"
            if dest.exists():
                continue
            r = s.get(c["image"] + "/high.jpg", timeout=60)
            if r.status_code != 200:
                ok = False; break
            dest.write_bytes(r.content)
        if ok:
            chosen += 1
            meta.append({"set": st["id"], "name": st["name"], "cards": [c["id"] for c in picks]})
            print(lang, st["id"], st["name"], [c["id"] for c in picks])
    (out / "_sets.json").write_text(json.dumps(meta, ensure_ascii=False, indent=1), encoding="utf-8")
