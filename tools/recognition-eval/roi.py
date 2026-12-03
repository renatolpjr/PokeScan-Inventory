"""Variante "roi": extração por regiões da carta, seguindo o descritivo de ROIs.

Ordem de decisão (rodapé primeiro):
  1. Rodapé (y > 0.85): `CÓDIGO(3) [IDIOMA(2)] [REGULAÇÃO] NNN/NNN` — tolerante a texto grudado
     ("CRIEN041/086") e a erros comuns de OCR (PT→PI). Promos: `SVP EN 085`, `SWSH051`.
  2. Topo (y < 0.14): nome = maior texto da faixa do nome sem rótulos de estágio;
     PS/HP = número de 2–3 dígitos no canto superior direito.
  3. O idioma do rodapé escolhe o catálogo (carta inglesa → catálogo `en`).
  4. Sigla + número + total que batem com o catálogo = identificação direta.
"""

from __future__ import annotations

import re
from dataclasses import dataclass

import pipeline as pl

# --- rodapé ---------------------------------------------------------------------------
FOOTER_SV = re.compile(
    r"(?<![A-Za-z0-9])([A-Z]{3})\s*([A-Z][A-Z1])?\s*([A-Z])?\s*([A-Z]{0,2}\d{1,3})\s*[/|]\s*([A-Z]{0,2}\d{2,3})(?!\d)"
)
FOOTER_PROMO = re.compile(r"(?<![A-Za-z0-9])(SVP|SWSH|SMP|SM|XY|BW|HGSS|DP|MEP)\s*([A-Z]{2})?\s*(\d{2,3})(?!\d)")
NUMBER_ONLY = re.compile(r"(?<![A-Za-z0-9])([A-Z]{0,2}\d{1,3})\s*[/|]\s*([A-Z]{0,2}\d{2,3})(?!\d)")

# Sigla de idioma impressa no rodapé (SV+) → idioma do catálogo da TCGdex.
FOOTER_LANGUAGE = {
    "EN": "en", "PT": "pt", "PI": "pt", "P1": "pt", "ES": "es", "FR": "fr", "DE": "de", "IT": "it",
}
STAGE_WORDS = re.compile(
    r"^(?:B[AÁ]SICO|BASIC|EST[AÁ]GIO\s*\d?|STAGE\s*\d?|EVOLUI.*|EVOLVES.*|TREINADOR|TRAINER|ENERGIA|ENERGY|"
    r"POK[EÉ]MON|ITEM|APOIADOR|SUPPORTER|EST[AÁ]DIO|STADIUM)\b",
    re.IGNORECASE,
)
HP_LABEL = re.compile(r"\b(HP|PS)\b", re.IGNORECASE)
NUMERIC = re.compile(r"^\D{0,3}(\d{2,3})\D{0,3}$")


@dataclass
class RoiFields(pl.OcrFields):
    language_code: str | None = None
    regulation: str | None = None
    footer_source: str = "NONE"


def _region(lines, y0, y1, x0=0.0, x1=1.0):
    return [l for l in lines if y0 <= l[2] <= y1 and x0 <= l[1] <= x1]


def extract(lines, variant: pl.Variant) -> RoiFields:
    """`lines`: [(texto, x_centro, y_centro, altura)] normalizados 0..1 na carta recortada."""
    full_text = "\n".join(l[0] for l in lines)
    fields = RoiFields(raw_text=full_text)

    # 1. Rodapé (tenta a faixa de baixo; depois o texto todo).
    bottom = " ".join(l[0] for l in _region(lines, 0.84, 1.01))
    for text, source in [(bottom, "FOOTER"), (full_text.replace("\n", " "), "FULLTEXT")]:
        m = FOOTER_SV.search(text)
        if m and pl.resolve_printed_code(m.group(1), variant.printed_codes):
            fields.set_code, lang, fields.regulation = m.group(1), m.group(2), m.group(3)
            fields.card_number, fields.card_total = m.group(4), m.group(5)
            fields.language_code = FOOTER_LANGUAGE.get(lang or "")
            fields.footer_source = f"{source}_SV"
            break
        p = FOOTER_PROMO.search(text)
        if p:
            fields.set_code, fields.card_number = p.group(1), p.group(3)
            fields.language_code = FOOTER_LANGUAGE.get(p.group(2) or "")
            fields.footer_source = f"{source}_PROMO"
            break
    if fields.card_number is None:
        for text in [bottom, full_text.replace("\n", " ")]:
            n = NUMBER_ONLY.search(text)
            if n:
                fields.card_number, fields.card_total = n.group(1), n.group(2)
                fields.footer_source = "NUMBER_ONLY"
                break

    # 2. Topo: nome e PS/HP.
    top = sorted(_region(lines, 0.0, 0.14), key=lambda l: -l[3])
    for text, x, _, _ in top:
        if x > 0.6:
            m = NUMERIC.match(text.replace(" ", ""))
            if m and fields.hp is None:
                fields.hp = m.group(1)
    for text, x, _, _ in top:
        cleaned = STAGE_WORDS.sub("", text).strip(" -:")
        cleaned = re.sub(r"^\d+\s*", "", cleaned)  # "1 Gourgeist" de "STAGE 1"
        cleaned = HP_LABEL.sub("", cleaned).strip()
        if 0.15 <= x <= 0.75 and len(cleaned) >= 3 and not cleaned.isdigit():
            fields.card_name = cleaned
            break
    if fields.card_name is None:  # fallback: regex do texto corrido (variante proposta)
        fields.card_name = pl.extract_fields(full_text, variant).card_name
    return fields


def find_candidates(fields: RoiFields, catalog: pl.Catalog, variant: pl.Variant):
    set_id = pl.resolve_printed_code(fields.set_code, variant.printed_codes)
    if set_id and fields.card_number:
        number = pl._norm_number(fields.card_number)
        exact = [c for c in catalog.by_set.get(set_id, []) if pl._norm_number(c["localId"]) == number]
        if not exact:  # "041" vs "41"
            exact = [c for c in catalog.by_set.get(set_id, [])
                     if pl._norm_number(c["localId"]).lstrip("0") == number.lstrip("0")]
        if exact:
            return exact[:1], "FOOTER_EXACT"
    return catalog.find_candidates(fields, variant.printed_codes, smart=True)


def footer_confirms(card: dict, fields: RoiFields, set_id: str | None) -> bool:
    """Sigla + número batem; se o total foi lido, ele também precisa bater com o impresso da coleção."""
    if not set_id or card["setId"] != set_id or not fields.card_number:
        return False
    if pl._norm_number(card["localId"]).lstrip("0") != pl._norm_number(fields.card_number).lstrip("0"):
        return False
    total = (fields.card_total or "").lstrip("0")
    return not total or not total.isdigit() or str(card.get("setTotal") or "") in ("", total)
