"""Dataset a partir do clone local do tcgdex/cards-database (tmp/tcgdex-db).
Uso: python build_dataset_git.py [sets_por_idioma=5] [seed]
Por coleção: 1 carta de cada terço (início, meio, fim) sorteada; imagem da CDN (png -> webp, resorteia se 404)."""
import io, random, re, sys, time
from pathlib import Path
import requests
from PIL import Image

ROOT = Path(__file__).resolve().parents[2] / "tmp" / "tcgdex-db"
OUT = Path(__file__).parent / "data"
N_SETS = int(sys.argv[1]) if len(sys.argv) > 1 else 5
SEED = int(sys.argv[2]) if len(sys.argv) > 2 else 20261211
LANGS = sys.argv[3].split(",") if len(sys.argv) > 3 else ["en", "pt", "ja", "zh-tw"]
SKU = {"en": "EN", "pt": "PT", "ja": "JA", "zh-tw": "ZH"}

def block_keys(text, field):
    m = re.search(rf"\b{field}:\s*\{{(.*?)\}}", text, re.S)
    return set(re.findall(r"['\"]?([a-z]{2}(?:-[a-z]{2})?)['\"]?\s*:", m.group(1))) if m else set()

ID_RE = re.compile(r"\bid:\s*['\"]([^'\"]+)['\"]")

def own_id(text):
    # o bloco name pode ter a chave "id" (indonésio): procura o id fora dele
    return ID_RE.search(re.sub(r"\bname:\s*\{.*?\}", "", text, count=1, flags=re.S))

def catalog():
    sets = []
    for base in (ROOT / "data", ROOT / "data-asia"):
        for serie_ts in base.glob("*.ts"):
            sid = own_id(serie_ts.read_text(encoding="utf-8"))
            serie_dir = base / serie_ts.stem
            if not sid or not serie_dir.is_dir():
                continue
            for set_ts in serie_dir.glob("*.ts"):
                t = set_ts.read_text(encoding="utf-8")
                m = own_id(t)
                if not m or not (serie_dir / set_ts.stem).is_dir():
                    continue
                cards = {}
                for c in (serie_dir / set_ts.stem).glob("*.ts"):
                    langs = block_keys(c.read_text(encoding="utf-8"), "name")
                    for l in langs:
                        cards.setdefault(l, []).append(c.stem)
                def natkey(s):
                    return [int(x) if x.isdigit() else x for x in re.split(r"(\d+)", s)]
                for l in cards:
                    cards[l].sort(key=natkey)
                sets.append({"serie": sid.group(1), "id": m.group(1), "cards": cards, "names": block_keys(t, "name")})
    return sets

def download(lang, serie, set_id, local):
    for ext in ("png", "webp"):
        url = f"https://assets.tcgdex.net/{lang}/{serie}/{set_id}/{local}/high.{ext}"
        time.sleep(0.3)
        try:
            r = requests.get(url, timeout=60)
        except requests.RequestException:
            continue
        if r.status_code == 200 and len(r.content) > 5000:
            try:
                Image.open(io.BytesIO(r.content)).verify()
                return r.content, ext
            except Exception:
                continue
    return None, None

def main():
    rng = random.Random(SEED)
    sets = catalog()
    rows = []
    for lang in LANGS:
        folder = OUT / f"git_{lang}"; folder.mkdir(parents=True, exist_ok=True)
        cand = [s for s in sets if len(s["cards"].get(lang, [])) >= 12 and not s["id"].lower().startswith(("svp", "swshp", "smp", "xyp", "bwp"))]
        rng.shuffle(cand)
        done = 0
        for s in cand:
            if done >= N_SETS:
                break
            ids = s["cards"][lang]; n = len(ids)
            thirds = [ids[: n // 3], ids[n // 3 : 2 * n // 3], ids[2 * n // 3 :]]
            got = []
            for t in thirds:
                pool = t[:]; rng.shuffle(pool)
                for local in pool[:4]:  # 404 -> sorteia outra do mesmo terço
                    data, ext = download(lang, s["serie"], s["id"], local)
                    if data:
                        sku = f"{s['id']}-{local}-{SKU[lang]}-NRM-NM".upper()
                        (folder / f"{sku}.{ext}").write_bytes(data)
                        got.append(sku); break
            if len(got) == 3:
                done += 1; print(lang, s["id"], got, flush=True)
            else:
                for g in got:
                    for p in folder.glob(g + ".*"): p.unlink()
main()
