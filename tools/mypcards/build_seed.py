"""Gera data-inventory/src/main/assets/mypcards_sets.json a partir de seed_rows.txt.

Cada linha de seed_rows.txt é uma carta validada na API do MYP Cards (dez/2026):
`setId TCGdex | sigla no MYP | número na TCGdex | código devolvido pela API`.
A validação foi feita buscando 1 carta de cada coleção da TCGdex (en) por nome em
`/pokemon/carta/{nome}` e, quando a busca não achou, tentando o código direto em
`/pokemon/precos/{base64}`. O formato de cada coleção é extraído do código real.
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CODE = re.compile(r"^(.+_)([^_/]+)(/[^/]+)?$")


def norm(n: str) -> str:
    m = re.match(r"^([A-Z]*)(\d*)$", n.upper())
    if not m or not m.group(2):
        return n.upper()
    return m.group(1) + (m.group(2).lstrip("0") or "0")


def main() -> int:
    out = []
    for line in (Path(__file__).parent / "seed_rows.txt").read_text(encoding="utf-8").splitlines():
        if not line.strip():
            continue
        set_id, edition, local_id, code = line.split("|")
        m = CODE.match(code)
        prefix, number, total = m.group(1), m.group(2), m.group(3) or ""
        if norm(number) != norm(local_id):
            print(f"número não confere: {line}", file=sys.stderr)
            return 1
        padded = number.isdigit() and len(number) > len(norm(number))
        out.append({
            "setId": set_id,
            "editionCode": edition,
            "prefix": prefix,
            "numberWidth": len(number) if padded else None,
            "totalSuffix": total,
            "lowercaseLetters": any(c.isalpha() for c in number) and number == number.lower(),
            "validatedWith": code,
        })
    target = ROOT / "data-inventory/src/main/assets/mypcards_sets.json"
    target.write_text(
        "[\n" + ",\n".join("  " + json.dumps(o, ensure_ascii=False) for o in out) + "\n]\n",
        encoding="utf-8",
    )
    print(f"{len(out)} coleções -> {target}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
