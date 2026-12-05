"""Mede a leitura do rodapé em fotos reais: leitura atual × releitura em alta resolução.

Replica as duas etapas do app:
  * **atual**: foto reduzida (~1600 px, como o `inSampleSize` do app), recorte (quadrilátero, retângulo
    mínimo ou crop central) e OCR da carta inteira;
  * **roi**: a linha da numeração lida (`036/103`) vira âncora; a região em volta dela é recortada da
    foto ORIGINAL, com 40–80 px por linha e relida; se o rodapé não casar, tenta CLAHE,
    imagem invertida e binarizada (o mesmo que `FooterRoiPlanner` + `RoiFooterRefiner`).

Também aplica degradações sintéticas sobre as fotos reais (`--degrade`): reflexo sobre o rodapé,
pouca luz (escuro + ruído) e desfoque.

Uso:
    python footer_eval.py --photos C:\\fotos-cartas --degrade none glare dark blur
Saída: uma linha por foto × condição e um resumo (rodapé confirmado: atual × roi).
"""

from __future__ import annotations

import argparse
import random
import re
import sys
from pathlib import Path

import cv2
import numpy as np

import pipeline as pl

TARGET_LINE_PX = 40.0
FOOTER_BAND_START = 0.84
FOOTER_LINE_RATIO = 0.021

# Regex do CardTextParser (rodapé SV, chinês simplificado e promos).
FOOTER_SV = re.compile(
    r"(?<![A-Za-z0-9])([A-Z]{3})\s*([A-Z][A-Z1])?\s*([A-Z])?\s*([A-Z]{0,2}\d{1,3})\s*[/|]\s*([A-Z]{0,2}\d{2,3})(?!\d)"
)
FOOTER_CN = re.compile(
    r"(?<![A-Za-z0-9])((?:\d{2}\s?th|CSV\s?\d[\d.]*[A-Za-z]?|CS\s?\d[\d.]*[A-Za-z]?|CBB\s?\d+|151)\s?C)"
    r"\s*(\d{1,3})\s*[/|]\s*(\d{2,3})(?!\d)",
    re.IGNORECASE,
)
FOOTER_PROMO = re.compile(r"(?<![A-Za-z0-9])(SVP|SWSH|SMP|SM|XY|BW|HGSS|DP|MEP)\s*([A-Z]{2})?\s*(\d{2,3})(?![\d/])")
NUMBER = re.compile(r"(?<![A-Za-z0-9])[A-Z]{0,2}\d{1,3}\s*[/|]\s*[A-Z]{0,2}\d{2,3}(?!\d)")
OCR_ZERO = re.compile(r"(?<![A-Za-z0-9])[oO](?=\d{1,2}\s*[/|]\s*\d)")
SLASH_AS_ONE = re.compile(r"(?<![0-9/])(\d{3})[1lI](\d{3})(?![0-9/])")


def fix_digits(text: str) -> str:
    return SLASH_AS_ONE.sub(r"\1/\2", OCR_ZERO.sub("0", text))


def footer(text: str) -> str | None:
    text = fix_digits(text)
    for regex in (FOOTER_SV, FOOTER_CN, FOOTER_PROMO):
        m = regex.search(text)
        if m:
            return re.sub(r"\s+", " ", m.group(0))
    return None


# ---------------------------------------------------------------- degradações
def degrade(raw: np.ndarray, kind: str, quad: np.ndarray, seed: str) -> np.ndarray:
    rng = random.Random(seed + kind)
    if kind == "none":
        return raw
    out = raw.astype(np.float32)
    if kind == "glare":
        # Mancha de reflexo saturada sobre a faixa do rodapé (centro entre 82% e 95% da carta).
        tl, tr, br, bl = quad
        v = rng.uniform(0.82, 0.95)
        u = rng.uniform(0.15, 0.6)
        left = tl + (bl - tl) * v
        right = tr + (br - tr) * v
        center = left + (right - left) * u
        width = np.linalg.norm(right - left)
        axes = (int(width * rng.uniform(0.12, 0.22)), int(width * rng.uniform(0.03, 0.06)))
        mask = np.zeros(raw.shape[:2], np.float32)
        cv2.ellipse(mask, (int(center[0]), int(center[1])), axes, rng.uniform(-15, 15), 0, 360, 1.0, -1)
        mask = cv2.GaussianBlur(mask, (0, 0), max(axes) * 0.35)
        out = out + mask[..., None] * 230
    elif kind == "dark":
        out = out * rng.uniform(0.22, 0.32)
        out = out + np.random.default_rng(abs(hash(seed)) % 2**32).normal(0, 6, out.shape)
    elif kind == "blur":
        k = rng.choice([9, 13])
        out = cv2.GaussianBlur(out, (k, k), 0)
    return np.clip(out, 0, 255).astype(np.uint8)


# ---------------------------------------------------------------- recorte (como o app)
def decode_reduced(raw: np.ndarray) -> tuple[np.ndarray, float]:
    h, w = raw.shape[:2]
    longest, sample = max(h, w), 1
    while longest // 2 >= pl.MAX_DECODE_SIDE:
        longest //= 2
        sample *= 2
    if sample == 1:
        return raw, 1.0
    return cv2.resize(raw, (w // sample, h // sample), interpolation=cv2.INTER_AREA), float(sample)


def card_quad(img: np.ndarray) -> tuple[np.ndarray, str]:
    """Cantos do recorte (TL, TR, BR, BL) na imagem reduzida e a estratégia usada."""
    gray = cv2.GaussianBlur(cv2.cvtColor(img, cv2.COLOR_BGR2GRAY), (5, 5), 0)
    edges = cv2.Canny(gray, 50, 150)
    h, w = img.shape[:2]
    contours, _ = cv2.findContours(edges, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
    best_area, best = 0.0, None
    for contour in contours:
        area = cv2.contourArea(contour)
        if area < w * h * pl.MIN_AREA_RATIO:
            continue
        approx = cv2.approxPolyDP(contour, 0.02 * cv2.arcLength(contour, True), True)
        if len(approx) == 4 and cv2.isContourConvex(approx) and area > best_area:
            best_area, best = area, approx.reshape(4, 2).astype(np.float32)
    if best is not None and (o := pl._order_vertices(best)) is not None:
        return o, "QUADRILATERO"
    rect = pl._min_area_rect_card(edges, w, h)
    if rect is not None and (o := pl._order_vertices(rect)) is not None:
        return o, "RETANGULO_MIN"
    if w / h > pl.CARD_RATIO:
        cw, ch = round(h * pl.CARD_RATIO), h
    else:
        cw, ch = w, round(w / pl.CARD_RATIO)
    left, top = (w - cw) // 2, (h - ch) // 2
    return np.array([[left, top], [left + cw, top], [left + cw, top + ch], [left, top + ch]], np.float32), "CROP_CENTRAL"


def warp(img: np.ndarray, quad: np.ndarray) -> np.ndarray:
    dw, dh = pl._warp_destination(quad)
    dst = np.array([[0, 0], [dw - 1, 0], [dw - 1, dh - 1], [0, dh - 1]], np.float32)
    return cv2.warpPerspective(img, cv2.getPerspectiveTransform(quad, dst), (dw, dh))


# ---------------------------------------------------------------- releitura do rodapé
def plan_roi(lines, crop_w: int, crop_h: int, raw_quad: np.ndarray, raw_w: int, raw_h: int):
    """Port do FooterRoiPlanner: região na foto original + escala para ~40 px por linha."""
    unit = np.array([[0, 0], [1, 0], [1, 1], [0, 1]], np.float32)
    h_mat = cv2.getPerspectiveTransform(unit, raw_quad.astype(np.float32))

    def raw(x: float, y: float) -> np.ndarray:
        p = np.array([[[min(max(x / crop_w, 0), 1), min(max(y / crop_h, 0), 1)]]], np.float32)
        return cv2.perspectiveTransform(p, h_mat)[0, 0]

    anchors = [l for l in lines if NUMBER.search(fix_digits(l[0])) and l[3] > 0]
    if anchors:
        text, cx, cy, lh, lw = max(anchors, key=lambda l: l[2])
        cx, cy, lh, lw = cx * crop_w, cy * crop_h, max(lh * crop_h, 1.0), lw * crop_w
        left = cx - lw / 2 - min(max(2.0 * lw, 6 * lh), 0.6 * crop_w)
        right = cx + lw / 2 + max(0.5 * lw, 3 * lh)
        top, bottom = cy - 1.5 * lh, cy + 1.5 * lh
    else:
        lh = FOOTER_LINE_RATIO * crop_h
        cx, cy = crop_w / 2, (1 + FOOTER_BAND_START) / 2 * crop_h
        left, right, top, bottom = 0.0, float(crop_w), FOOTER_BAND_START * crop_h, float(crop_h)
    corners = np.array([raw(left, top), raw(right, top), raw(right, bottom), raw(left, bottom)])
    x0, y0 = np.clip(corners.min(axis=0), 0, [raw_w, raw_h]).astype(int)
    x1, y1 = np.clip(np.ceil(corners.max(axis=0)), 0, [raw_w, raw_h]).astype(int)
    line_h = float(np.linalg.norm(raw(cx, cy + lh / 2) - raw(cx, cy - lh / 2)))
    if x1 - x0 < 8 or y1 - y0 < 8 or line_h < 1:
        return None
    sample = 1
    while line_h / (sample * 2) >= TARGET_LINE_PX:
        sample *= 2
    scale = min(max(TARGET_LINE_PX / (line_h / sample), 1.0), 4.0)
    return (x0, y0, x1, y1), sample, scale, bool(anchors)


def clahe(img):
    lab = cv2.cvtColor(img, cv2.COLOR_BGR2LAB)
    l, a, b = cv2.split(lab)
    l = cv2.createCLAHE(2.0, (8, 8)).apply(l)
    return cv2.cvtColor(cv2.merge([l, a, b]), cv2.COLOR_LAB2BGR)


def inverted(img):
    return cv2.cvtColor(255 - cv2.cvtColor(img, cv2.COLOR_BGR2GRAY), cv2.COLOR_GRAY2BGR)


def binarized(img):
    g = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    b = cv2.adaptiveThreshold(g, 255, cv2.ADAPTIVE_THRESH_GAUSSIAN_C, cv2.THRESH_BINARY, 31, 10)
    return cv2.cvtColor(b, cv2.COLOR_GRAY2BGR)


VARIANTS = [("original", lambda x: x), ("clahe", clahe), ("invertida", inverted), ("binarizada", binarized)]


def read_lines(ocr: pl.Ocr, img: np.ndarray):
    result, _ = ocr.engine(img)
    h, w = img.shape[:2]
    lines = []
    for box, text, _ in result or []:
        xs, ys = [p[0] for p in box], [p[1] for p in box]
        lines.append((text, (min(xs) + max(xs)) / 2 / w, (min(ys) + max(ys)) / 2 / h,
                      (max(ys) - min(ys)) / h, (max(xs) - min(xs)) / w))
    return lines


def evaluate(ocr: pl.Ocr, raw: np.ndarray) -> dict:
    reduced, sample = decode_reduced(raw)
    quad, strategy = card_quad(reduced)
    crop = pl._jpeg_roundtrip(warp(reduced, quad))
    lines = read_lines(ocr, crop)
    full = " ".join(l[0] for l in lines)
    bottom = " ".join(l[0] for l in lines if l[2] >= FOOTER_BAND_START)
    current = footer(bottom) or footer(full)
    row = {"recorte": strategy, "atual": current, "roi": current, "variante": "-" if current else None}
    if current:
        return row
    plan = plan_roi(lines, crop.shape[1], crop.shape[0], quad * sample, raw.shape[1], raw.shape[0])
    if plan is None:
        return row
    (x0, y0, x1, y1), s, scale, anchored = plan
    region = raw[y0:y1, x0:x1]
    if s > 1:
        region = cv2.resize(region, None, fx=1 / s, fy=1 / s, interpolation=cv2.INTER_AREA)
    region = cv2.resize(region, None, fx=scale, fy=scale, interpolation=cv2.INTER_CUBIC if scale > 1 else cv2.INTER_AREA)
    row["ancora"] = anchored
    for name, make in VARIANTS:
        text = " ".join(l[0] for l in read_lines(ocr, make(region)))
        found = footer(text)
        if found:
            row["roi"], row["variante"] = found, name
            break
    return row


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--photos", required=True, help="pasta com fotos .jpg das cartas (resolução original)")
    parser.add_argument("--degrade", nargs="+", default=["none"], choices=["none", "glare", "dark", "blur"])
    args = parser.parse_args()

    photos = sorted(p for p in Path(args.photos).rglob("*") if p.suffix.lower() in (".jpg", ".jpeg", ".png"))
    if not photos:
        print("nenhuma foto encontrada", file=sys.stderr)
        return 1
    ocr = pl.Ocr()
    totals: dict[str, list[int]] = {}
    print("| Foto | Condição | Recorte | Rodapé atual | Rodapé com ROI | Variante |")
    print("|---|---|---|---|---|---|")
    for photo in photos:
        raw = cv2.imread(str(photo))
        if raw is None:
            continue
        reduced, sample = decode_reduced(raw)
        quad = card_quad(reduced)[0] * sample
        for kind in args.degrade:
            row = evaluate(ocr, degrade(raw, kind, quad, photo.name))
            t = totals.setdefault(kind, [0, 0, 0])
            t[0] += 1
            t[1] += row["atual"] is not None
            t[2] += row["roi"] is not None
            print(f"| {photo.name} | {kind} | {row['recorte']} | {row['atual'] or '—'} | {row['roi'] or '—'} | {row['variante'] or '—'} |")
    print()
    print("| Condição | Fotos | Rodapé atual | Rodapé com ROI |")
    print("|---|---|---|---|")
    for kind, (n, cur, roi) in totals.items():
        print(f"| {kind} | {n} | {cur} ({cur / n:.0%}) | {roi} ({roi / n:.0%}) |")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
