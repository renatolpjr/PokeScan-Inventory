"""Gera data/data-recognition/src/main/assets/latin_names.tsv (nomes latinos de cartas em japonês/chinês).

Fontes (todas abertas, baixadas uma vez e guardadas em tools/latin-names/build/cache):
1. PokéAPI `pokemon_species_names.csv`: nome de cada espécie em inglês (o mesmo usado no TCG
   brasileiro), japonês (katakana e kanji), chinês tradicional e simplificado.
2. PokéAPI `item_names.csv`: nomes de itens (Nest Ball, Rare Candy...) em japonês/chinês → inglês.
   Só entram os que são nome de alguma carta japonesa ou chinesa da TCGdex.
3. TCGdex: a mesma carta (mesmo id) nos catálogos `ja`/`zh-tw` e `id` (indonésio). O TCG
   indonésio imprime os Pokémon com o nome em inglês e os Treinadores traduzidos para o
   indonésio, sempre em letras latinas. Os pares viram:
   - `cardsLocal`: nome japonês/chinês → nome indonésio (Treinadores, Energias especiais...);
   - um arquivo de validação (domain-inventory/src/test/resources/latin_names_validation.tsv)
     com os Pokémon, usado pelo teste que mede o acerto do resolvedor do app.

Uso:  py -3 tools/latin-names/build_latin_names.py [--refresh]
"""
import csv
import io
import json
import random
import re
import sys
import time
import unicodedata
import urllib.request
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CACHE = Path(__file__).parent / "build" / "cache"
ASSET = ROOT / "data" / "data-recognition" / "src" / "main" / "assets" / "latin_names.tsv"
VALIDATION = ROOT / "domain-inventory" / "src" / "test" / "resources" / "latin_names_validation.tsv"

POKEAPI = "https://raw.githubusercontent.com/PokeAPI/pokeapi/master/data/v2/csv/"
TCGDEX = "https://api.tcgdex.net/v2/"
# Ids de idioma da PokéAPI (languages.csv).
JA_HRKT, ZH_HANT, EN, JA, ZH_HANS = 1, 4, 9, 11, 12

REFRESH = "--refresh" in sys.argv


def fetch(url: str, name: str) -> str:
    CACHE.mkdir(parents=True, exist_ok=True)
    path = CACHE / re.sub(r"[^A-Za-z0-9._-]", "_", name)
    if path.exists() and not REFRESH:
        return path.read_text(encoding="utf-8")
    for attempt in range(4):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "pokescan-latin-names"})
            with urllib.request.urlopen(req, timeout=30) as r:
                text = r.read().decode("utf-8")
            path.write_text(text, encoding="utf-8")
            time.sleep(0.15)
            return text
        except urllib.error.HTTPError as e:
            if e.code == 404:
                path.write_text("null", encoding="utf-8")
                return "null"
            time.sleep(2 ** attempt)
        except Exception:
            time.sleep(2 ** attempt)
    raise RuntimeError(f"falha ao baixar {url}")


def nfkc(s: str) -> str:
    return unicodedata.normalize("NFKC", s).strip()


def names_csv(file: str) -> dict:
    """{id: {lang: name}}"""
    out = defaultdict(dict)
    for row in csv.reader(io.StringIO(fetch(POKEAPI + file, file))):
        if not row or not row[0].isdigit():
            continue
        out[int(row[0])][int(row[1])] = row[2]
    return out


def tcgdex_cards(lang: str) -> dict:
    """{cardId: name} de todas as coleções do idioma."""
    sets = json.loads(fetch(f"{TCGDEX}{lang}/sets", f"tcgdex_{lang}_sets.json")) or []
    cards = {}
    for s in sets:
        detail = json.loads(fetch(f"{TCGDEX}{lang}/sets/{s['id']}", f"tcgdex_{lang}_set_{s['id']}.json"))
        for c in (detail or {}).get("cards", []):
            if c.get("name"):
                cards[c["id"]] = nfkc(c["name"])
    return cards


BRACKET = re.compile(r"\s*\[[^\]]*\]\s*$")
LATIN_SUFFIX = re.compile(r"[\sA-Za-z0-9.\-◇δ☆]*$")


def main() -> int:
    species_rows = names_csv("pokemon_species_names.csv")
    species = []
    species_keys = set()
    for sid in sorted(species_rows):
        row = species_rows[sid]
        if EN not in row:
            continue
        ja = sorted({nfkc(row[k]) for k in (JA_HRKT, JA) if k in row})
        zh = sorted({nfkc(row[k]) for k in (ZH_HANT, ZH_HANS) if k in row})
        species.append([sid, row[EN], ja, zh])
        species_keys.update(ja + zh)

    ja_cards = tcgdex_cards("ja")
    zh_cards = tcgdex_cards("zh-tw")
    id_cards = tcgdex_cards("id")
    all_names = {"ja": set(ja_cards.values()), "zh-tw": set(zh_cards.values())}

    # Itens da PokéAPI que são nome de carta.
    cards_en = {"ja": {}, "zh-tw": {}}
    for row in names_csv("item_names.csv").values():
        if EN not in row:
            continue
        for lang, keys in (("ja", (JA_HRKT, JA)), ("zh-tw", (ZH_HANT, ZH_HANS))):
            for k in keys:
                if k in row and nfkc(row[k]) in all_names[lang]:
                    cards_en[lang][nfkc(row[k])] = row[EN]

    def is_pokemon(name: str) -> bool:
        base = LATIN_SUFFIX.sub("", name).strip()
        return base in species_keys

    # Pares da mesma carta: ja/zh-tw → indonésio.
    votes = {"ja": defaultdict(Counter), "zh-tw": defaultdict(Counter)}
    validation = set()
    for lang, cards in (("ja", ja_cards), ("zh-tw", zh_cards)):
        for cid, name in cards.items():
            latin = id_cards.get(cid)
            if not latin:
                continue
            latin = BRACKET.sub("", latin).replace("‌", "").replace("​", "").strip()
            if not latin or latin == name:
                continue
            if is_pokemon(name) or re.search(r"(ex|EX|GX|V|VMAX|VSTAR)$", latin):
                validation.add((lang, name, latin))
            else:
                votes[lang][name][latin] += 1
    cards_local = {
        lang: {name: c.most_common(1)[0][0] for name, c in sorted(v.items()) if name not in cards_en[lang]}
        for lang, v in votes.items()
    }

    # TSV simples (lido por LatinNameData.parse, sem biblioteca de JSON):
    #   S  dexId  inglês  nomes japoneses (|)  nomes chineses (|)
    #   C  idioma  nome impresso  nome em inglês          (itens da PokéAPI)
    #   L  idioma  nome impresso  nome latino (indonésio) (mesma carta na TCGdex)
    lines = ["# Gerado por tools/latin-names/build_latin_names.py. Fontes: PokéAPI e TCGdex (ja, zh-tw, id)."]
    for sid, en, ja, zh in species:
        lines.append(f"S\t{sid}\t{en}\t{'|'.join(ja)}\t{'|'.join(zh)}")
    for lang, entries in cards_en.items():
        lines += [f"C\t{lang}\t{k}\t{v}" for k, v in sorted(entries.items())]
    for lang, entries in cards_local.items():
        lines += [f"L\t{lang}\t{k}\t{v}" for k, v in sorted(entries.items())]
    if any("\n" in line or "\r" in line for line in lines):
        raise RuntimeError("quebra de linha em nome")
    ASSET.parent.mkdir(parents=True, exist_ok=True)
    ASSET.write_text("\n".join(lines) + "\n", encoding="utf-8")

    rows = sorted(validation)
    random.Random(42).shuffle(rows)
    VALIDATION.parent.mkdir(parents=True, exist_ok=True)
    VALIDATION.write_text(
        "# idioma\tnome impresso\tnome latino esperado (mesma carta no catálogo indonésio da TCGdex)\n"
        + "".join(f"{l}\t{n}\t{e}\n" for l, n, e in rows[:800]),
        encoding="utf-8",
    )
    print(
        f"espécies={len(species)} itens ja={len(cards_en['ja'])} zh={len(cards_en['zh-tw'])} "
        f"locais ja={len(cards_local['ja'])} zh={len(cards_local['zh-tw'])} validação={len(rows)} "
        f"asset={ASSET.stat().st_size // 1024} KB"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
