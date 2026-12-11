"""Compara o resultado REAL do app (log PokeScanRecognition + banco) com o gabarito.
Uso: python evaluate.py <logcat.txt> <saida_prefixo>   (nomes de arquivo só servem para achar o gabarito)"""
import csv, re, sys, urllib.parse, json, sqlite3, collections
from pathlib import Path

DATA = Path(__file__).parent / "data"
logs, prefix = [Path(x) for x in sys.argv[1].split(",")], sys.argv[2]
gt = {Path(r["file"]).name: r for r in csv.DictReader((DATA / "test_ground_truth.csv").open(encoding="utf-8"))}

KV = re.compile(r'(\w+)=(".*?"|\{.*?\}|\S+)')
recs = {}
for line in (l for p in logs for l in p.read_text(encoding="utf-8", errors="replace").splitlines()):
    if "foto=" not in line or " I/PokeScanRecognition" not in line:
        continue
    d = {k: v.strip('"') for k, v in KV.findall(line.split("PokeScanRecognition(", 1)[-1])}
    name = urllib.parse.unquote(d["foto"]).split("/")[-1]
    if name in gt:
        recs[name] = d  # última leitura da foto vence

def sku_of(d):
    mid = d.get("melhor", "-")
    if mid in ("-", "", "null"):
        return ""
    lang = (d.get("catalogo", "") or "").split("-")[0].upper()
    return f"{mid}-{lang}-NRM-NM".upper()

def tempo(d):
    return sum(int(x) for x in re.findall(r"=(\d+)", d.get("tempos", "")))

DB = DATA / "db" / "pokescan.db"
con = sqlite3.connect(DB)
card_info = {}
for cid, lang, local, set_id, code in con.execute(
        "select c.id, c.lang, c.localId, c.setId, coalesce(s.printedCode,'') from catalog_cards c "
        "join catalog_sets s on s.id = c.setId and s.lang = c.lang"):
    card_info[(cid.lower(), lang)] = (local, set_id, code)

def norm_num(x):
    return (x or "").upper().lstrip("0") or "0"

def card_ok(d, g):
    """Carta certa (coleção + número), ignorando o idioma do catálogo escolhido."""
    info = card_info.get((d.get("melhor", "").lower(), d.get("catalogo", "")))
    if not info:
        return 0
    local, set_id, code = info
    sets = {set_id.upper(), code.upper().replace(".", "")}
    return int(g["colecao"].upper().replace(".", "") in sets | {set_id.upper().replace(".", "")} and norm_num(local) == norm_num(g["numero"]))

GT_FIX = {}
fix = DATA / "gabarito_correcoes.csv"
if fix.exists():
    GT_FIX = {r["file"]: r for r in csv.DictReader(fix.open(encoding="utf-8"))}

rows = []
for name, g in gt.items():
    if g["file"] in GT_FIX:
        g = {**g, **{k: v for k, v in GT_FIX[g["file"]].items() if k in ("sku_esperado", "colecao", "numero") and v}}
    d = recs.get(name)
    exp = g["sku_esperado"].upper()
    if not d:
        rows.append({**g, "retornado": "", "conf": "", "status": "SEM_REGISTRO", "ok": 0, "card_ok": 0, "auto_ok": 0, "causa": "sem registro no log", "ms": 0})
        continue
    got = sku_of(d)
    ok = int(got == exp)
    status = d.get("status", "")
    conf = d.get("conf", "")
    num_esp = f"{g['numero']}"
    num_lido = d.get("num", "-")
    causa = ""
    if not ok:
        if status == "UNIDENTIFIED" or not got:
            if d.get("rodape") != "OK":
                causa = "rodapé não lido (recorte/OCR)" + (" [crop central]" if d.get("recorte") == "CROP_CENTRAL" else "")
            else:
                causa = f"sem candidata no catálogo (lido {num_lido}, sigla {d.get('sigla')})"
        elif (d.get("catalogo", "").split("-")[0].upper() != g["idioma"]):
            causa = f"idioma/catálogo errado (catálogo {d.get('catalogo')})"
        elif num_lido.split("/")[0].lstrip("0") != num_esp.lstrip("0"):
            causa = f"OCR leu número errado (lido {num_lido})"
        else:
            causa = f"coleção/sigla errada (sigla lida {d.get('sigla')}, {got.rsplit('-',3)[0]})"
    cok = max(ok, card_ok(d, g))
    if cok and not ok:
        causa = f"carta certa, idioma errado (catálogo {d.get('catalogo')})"
    rows.append({**g, "retornado": got, "conf": conf, "status": status, "ok": ok, "card_ok": cok,
                 "auto_ok": int(ok and status == "AUTO_APPROVED"), "causa": causa,
                 "ms": tempo(d), "recorte": d.get("recorte", ""), "rodape": d.get("rodape", ""), "numlido": num_lido})

out = DATA / f"{prefix}_resultados.csv"
with out.open("w", newline="", encoding="utf-8") as f:
    w = csv.DictWriter(f, ["file","origem","idioma","sku_esperado","retornado","conf","status","card_ok","ok","auto_ok","causa","ms","recorte","rodape","numlido"], extrasaction="ignore")
    w.writeheader(); w.writerows(rows)

def grp(key):
    t = collections.defaultdict(list)
    for r in rows: t[key(r)].append(r)
    return t
def line(k, rs):
    n = len(rs); ok = sum(r["ok"] for r in rs); au = sum(r["auto_ok"] for r in rs); co = sum(r["card_ok"] for r in rs)
    wrong_auto = sum(1 for r in rs if r["status"] == "AUTO_APPROVED" and not r["card_ok"])
    unid = sum(1 for r in rs if r["status"] in ("UNIDENTIFIED", "SEM_REGISTRO"))
    ms = [r["ms"] for r in rs if r["ms"]]
    return f"| {k} | {n} | {co} ({100*co/n:.1f}%) | {ok} ({100*ok/n:.1f}%) | {au} ({100*au/n:.1f}%) | {wrong_auto} | {unid} | {sum(ms)/max(1,len(ms))/1000:.1f} s |"
print("| Grupo | Fotos | Carta certa (coleção+nº) | SKU exato (com idioma) | Correta E aprovada auto | Aprovadas erradas | Não identificadas | Tempo médio/foto (motor) |")
print("|---|---|---|---|---|---|---|---|")
print(line("GERAL", rows))
for k, rs in sorted(grp(lambda r: "Galeria do usuário (JA)" if r["origem"]=="galeria_usuario" else ("Dataset A (API) " if r["file"].startswith("ds_") else "Dataset B (git) ") + r["idioma"]).items()):
    print(line(k, rs))
print("\nCausas:")
for k, v in collections.Counter(re.sub(r"\(.*?\)|\[.*?\]", "", r["causa"]).strip() for r in rows if r["causa"]).most_common(): print(f"- {k}: {v}")
