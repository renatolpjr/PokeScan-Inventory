"""Consolida results/<idioma>/summary.json + results.csv em RESULTADOS.md."""

from __future__ import annotations

import csv
import json
import sys
from collections import defaultdict
from datetime import date
from pathlib import Path

LANG_NAMES = {
    "pt": "Português (TCG físico)",
    "pt-br": "Português — TCG Pocket (digital)",
    "en": "Inglês",
    "ja": "Japonês",
    "zh-tw": "Chinês tradicional",
    "zh-cn": "Chinês simplificado",
}
ORDER = ["pt", "en", "ja", "zh-tw", "zh-cn", "pt-br"]


def pct(value: float) -> str:
    return f"{value:.1f}%"


def main() -> int:
    root = Path(sys.argv[1] if len(sys.argv) > 1 else "results")
    langs = [l for l in ORDER if (root / l / "summary.json").exists()]
    lines = [
        "# Resultados da validação do reconhecimento",
        "",
        f"Gerado em {date.today():%d/%m/%Y} por `report.py`. Cada carta é uma **foto simulada** "
        "(perspectiva, rotação, fundo, luz, desfoque, JPEG) da imagem oficial da TCGdex.",
        "",
        "- **app_atual**: o pipeline como está no app.",
        "- **proposta**: siglas oficiais de todas as coleções, \"PS\" e nomes CJK no OCR, nome sem estágio, "
        "busca por nome+número e número/total.",
        "- **Acerto** = id reconhecido igual ao da carta (nome, número e coleção conferem). "
        "**Auto-aprovadas erradas** = cartas que o app aceitaria sem revisão com o id errado.",
        "",
        "## Resumo por idioma",
        "",
        "| Idioma | Coleções | Cartas | Acerto atual | Acerto proposta | Top-3 proposta | Auto-aprovadas (proposta) | Auto-aprovadas erradas |",
        "|---|---|---|---|---|---|---|---|",
    ]
    for lang in langs:
        s = json.loads((root / lang / "summary.json").read_text(encoding="utf-8"))
        a, p = s["app_atual"], s["proposta"]
        lines.append(
            f"| {LANG_NAMES.get(lang, lang)} | {p['sets']} | {p['cards']} | {pct(a['id_correct_pct'])} | "
            f"**{pct(p['id_correct_pct'])}** | {pct(p['in_top3_pct'])} | {p['auto_approved']} | {p['auto_approved_wrong']} |"
        )

    for lang in langs:
        s = json.loads((root / lang / "summary.json").read_text(encoding="utf-8"))
        rows = list(csv.DictReader((root / lang / "results.csv").open(encoding="utf-8-sig")))
        lines += ["", f"## {LANG_NAMES.get(lang, lang)} (`{lang}`)", ""]
        lines += ["| Métrica | app_atual | proposta |", "|---|---|---|"]
        for key, label in [
            ("id_correct_pct", "Carta correta (id)"),
            ("name_correct_pct", "Nome correto"),
            ("number_correct_pct", "Número correto"),
            ("set_correct_pct", "Coleção correta"),
            ("in_top3_pct", "Carta certa no top-3"),
            ("ocr_set_resolved_pct", "OCR: sigla → coleção"),
            ("ocr_number_pct", "OCR: número"),
            ("ocr_name_pct", "OCR: nome"),
            ("ocr_hp_pct", "OCR: PS/HP"),
        ]:
            lines.append(f"| {label} | {pct(s['app_atual'][key])} | {pct(s['proposta'][key])} |")
        for key, label in [("auto_approved", "Auto-aprovadas"), ("auto_approved_wrong", "Auto-aprovadas erradas"),
                           ("unidentified", "Não identificadas"), ("sets_all_correct", "Coleções com 3/3"),
                           ("sets_none_correct", "Coleções com 0/3")]:
            lines.append(f"| {label} | {s['app_atual'][key]} | {s['proposta'][key]} |")
        pre = s["proposta"]["preprocess"]
        lines += ["", f"Pré-processamento: {pre}. Origem dos candidatos (proposta): {s['proposta']['candidate_source']}.", ""]

        # Por coleção (proposta)
        by_set = defaultdict(list)
        for r in rows:
            if r["variant"] == "proposta":
                by_set[r["setId"]].append(r)
        lines += ["<details><summary>Acerto por coleção (proposta)</summary>", "",
                  "| Coleção | Acertos | Cartas erradas → reconhecido como |", "|---|---|---|"]
        for set_id in sorted(by_set):
            rs = by_set[set_id]
            ok = sum(1 for r in rs if r["id_correct"] == "True")
            wrong = ", ".join(f"{r['id']}→{r['predicted'] or '—'}" for r in rs if r["id_correct"] != "True")
            lines.append(f"| `{set_id}` | {ok}/{len(rs)} | {wrong} |")
        lines += ["", "</details>"]

    out = Path("RESULTADOS.md")
    out.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"escrito {out} ({len(langs)} idiomas)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
