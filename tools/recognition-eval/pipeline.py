"""Port em Python do pipeline de reconhecimento do app (CardRecognitionEngine).

Espelha, passo a passo, o código Kotlin:
  * pré-processamento ......... vision-opencv/OpenCvCardPreprocessor + OpenCvNativePipeline
  * OCR estruturado ........... vision-ocr/MlKitStructuredOcrExtractor  (regex idênticas)
  * busca de candidatos ....... data-recognition/RoomCandidateCatalog + data-catalog/PrintedCodeResolver
  * desempate visual .......... vision-embedding/MediaPipeVisualEmbedder (mesmo .tflite)
  * score / status ............ domain-recognition/DefaultCardRecognitionEngine

Única diferença deliberada: o motor de OCR. O ML Kit só existe no Android, então aqui o
texto vem do RapidOCR; as regex e o tratamento do texto são os mesmos do app.

`Variant` liga as melhorias propostas para comparar com o comportamento atual.
"""

from __future__ import annotations

import re
import unicodedata
from dataclasses import dataclass, field
from pathlib import Path

import cv2
import numpy as np

CARD_RATIO = 63.0 / 88.0
MIN_AREA_RATIO = 0.12
FALLBACK_GATE = 85
MAX_DECODE_SIDE = 1600

# PrintedCodeResolver.defaultMapping() — o que o app tem hoje.
APP_PRINTED_CODES = {
    "SVI": "sv01", "PAL": "sv02", "OBF": "sv03", "MEW": "sv03.5", "SVP": "svp",
    "PAR": "sv04", "PAF": "sv04.5", "TEF": "sv05", "TWM": "sv06", "SFA": "sv06.5",
    "SCR": "sv07", "SSP": "sv08", "PRE": "sv08.5", "JTG": "sv09", "DRI": "sv10",
}

# Regex de MlKitStructuredOcrExtractor (Kotlin, sensível a maiúsculas salvo indicação).
SET_CODE = re.compile(r"\b([A-Z]{3,4})\s*[- ]?\d{0,3}\b")
NUMBER_BLOCK = re.compile(r"\b([A-Z]{0,3}\s*\d{1,3}\s*/\s*[A-Z0-9]{2,4})\b")
HP_APP = re.compile(r"\b(\d{2,3})\s*HP\b", re.IGNORECASE)
NAME_APP = re.compile(r"\b([A-Za-zÀ-ÿ0-9'\- ]{3,40})\s+\d{2,3}\s*HP\b")
# Variante: cartas em português imprimem "PS" (Pontos de Saúde), não "HP".
HP_PT = re.compile(r"\b(?:HP|PS)\s*(\d{2,3})\b|\b(\d{2,3})\s*(?:HP|PS)\b", re.IGNORECASE)
# Inclui kana/kanji/hanzi para nomes em japonês e chinês.
NAME_PT = re.compile(
    r"([A-Za-zÀ-ÿ0-9'\- \u3040-\u30ff\u3400-\u9fff\uff10-\uff5a・ー]{2,40}?)\s*(?:(?:HP|PS)\s*\d{2,3}|\d{2,3}\s*(?:HP|PS))\b",
    re.IGNORECASE,
)


@dataclass
class Variant:
    name: str
    printed_codes: dict[str, str]
    pt_hp_label: bool = False  # aceita "PS" (cartas em português)
    smart_lookup: bool = False  # nome sem estágio, número/total e nome+número na busca
    roi: bool = False  # extração por regiões (rodapé primeiro), recorte robusto


@dataclass
class OcrFields:
    set_code: str | None = None
    card_number: str | None = None
    card_total: str | None = None
    card_name: str | None = None
    hp: str | None = None
    raw_text: str = ""


@dataclass
class Result:
    best_id: str | None
    confidence: int
    status: str
    top: list[tuple[str, float]]
    ocr: OcrFields
    preprocess_path: str
    candidate_source: str
    timings_ms: dict[str, float] = field(default_factory=dict)


# ---------------------------------------------------------------- pré-processamento
def _order_vertices(points: np.ndarray) -> np.ndarray | None:
    pts = sorted(points.tolist(), key=lambda p: p[1])
    top = sorted(pts[:2], key=lambda p: p[0])
    bottom = sorted(pts[2:], key=lambda p: p[0])
    ordered = np.array([top[0], top[1], bottom[1], bottom[0]], dtype=np.float32)
    area = abs(cv2.contourArea(ordered))
    return ordered if area > 0 else None


def _warp_destination(ordered: np.ndarray) -> tuple[int, int]:
    tl, tr, br, bl = ordered
    width = max(np.linalg.norm(tr - tl), np.linalg.norm(br - bl), 1.0)
    height = max(np.linalg.norm(bl - tl), np.linalg.norm(br - tr), 1.0)
    ratio = width / height
    if abs(ratio - CARD_RATIO) > 1e-6:
        if ratio > CARD_RATIO:
            height = width / CARD_RATIO
        else:
            width = height * CARD_RATIO
    return max(1, round(width)), max(1, round(height))


def preprocess(bgr: np.ndarray, robust: bool = False) -> tuple[np.ndarray, str]:
    h, w = bgr.shape[:2]
    longest = max(h, w)
    sample = 1
    while longest // 2 >= MAX_DECODE_SIDE:
        longest //= 2
        sample *= 2
    if sample > 1:
        bgr = cv2.resize(bgr, (w // sample, h // sample), interpolation=cv2.INTER_AREA)
    if bgr.shape[0] < bgr.shape[1]:  # ensurePortrait: Matrix.postRotate(90) = horário
        bgr = cv2.rotate(bgr, cv2.ROTATE_90_CLOCKWISE)

    gray = cv2.cvtColor(bgr, cv2.COLOR_BGR2GRAY)
    blurred = cv2.GaussianBlur(gray, (5, 5), 0)
    edges = cv2.Canny(blurred, 50, 150)
    contours, _ = cv2.findContours(edges, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
    img_h, img_w = bgr.shape[:2]
    best_area, best = 0.0, None
    for contour in contours:
        area = cv2.contourArea(contour)
        if area < img_w * img_h * MIN_AREA_RATIO:
            continue
        approx = cv2.approxPolyDP(contour, 0.02 * cv2.arcLength(contour, True), True)
        if len(approx) == 4 and cv2.isContourConvex(approx) and area > best_area:
            best_area, best = area, approx.reshape(4, 2).astype(np.float32)

    if best is not None:
        ordered = _order_vertices(best)
        if ordered is not None:
            dw, dh = _warp_destination(ordered)
            dst = np.array([[0, 0], [dw - 1, 0], [dw - 1, dh - 1], [0, dh - 1]], dtype=np.float32)
            matrix = cv2.getPerspectiveTransform(ordered, dst)
            warped = cv2.warpPerspective(bgr, matrix, (dw, dh))
            return _jpeg_roundtrip(warped), "OPENCV_WARP"

    if robust:
        rect = _min_area_rect_card(edges, img_w, img_h)
        if rect is not None:
            ordered = _order_vertices(rect)
            if ordered is not None:
                dw, dh = _warp_destination(ordered)
                dst = np.array([[0, 0], [dw - 1, 0], [dw - 1, dh - 1], [0, dh - 1]], dtype=np.float32)
                warped = cv2.warpPerspective(bgr, cv2.getPerspectiveTransform(ordered, dst), (dw, dh))
                return _jpeg_roundtrip(warped), "OPENCV_RECT"

    # Fallback: crop central na proporção da carta.
    ratio = img_w / img_h
    if ratio > CARD_RATIO:
        cw, ch = round(img_h * CARD_RATIO), img_h
    else:
        cw, ch = img_w, round(img_w / CARD_RATIO)
    left, top = max(0, (img_w - cw) // 2), max(0, (img_h - ch) // 2)
    return _jpeg_roundtrip(bgr[top:top + ch, left:left + cw]), "CENTER_CROP"


def _min_area_rect_card(edges: np.ndarray, img_w: int, img_h: int) -> np.ndarray | None:
    """Sem quadrilátero perfeito (dedos, capinha, cantos arredondados): usa o retângulo mínimo
    do maior contorno, se ele tiver área e proporção de carta (63:88 ± 15%)."""
    closed = cv2.morphologyEx(edges, cv2.MORPH_CLOSE, np.ones((7, 7), np.uint8))
    contours, _ = cv2.findContours(closed, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    best, best_area = None, 0.0
    for contour in contours:
        (cx, cy), (rw, rh), angle = cv2.minAreaRect(contour)
        if rw <= 0 or rh <= 0:
            continue
        area = rw * rh
        ratio = min(rw, rh) / max(rw, rh)
        if area < img_w * img_h * 0.25 or abs(ratio - CARD_RATIO) > 0.15 * CARD_RATIO:
            continue
        if area > best_area:
            best_area, best = area, cv2.boxPoints(((cx, cy), (rw, rh), angle)).astype(np.float32)
    return best


def _jpeg_roundtrip(img: np.ndarray) -> np.ndarray:
    ok, buf = cv2.imencode(".jpg", img, [cv2.IMWRITE_JPEG_QUALITY, 90])
    return cv2.imdecode(buf, cv2.IMREAD_COLOR)


# ---------------------------------------------------------------- OCR
class Ocr:
    def __init__(self) -> None:
        from rapidocr_onnxruntime import RapidOCR

        self.engine = RapidOCR()

    def read(self, bgr: np.ndarray) -> str:
        return self.read_with_lines(bgr)[0]

    def read_with_lines(self, bgr: np.ndarray):
        """Texto corrido + linhas [(texto, x_centro, y_centro, altura)] normalizadas na imagem."""
        result, _ = self.engine(bgr)
        if not result:
            return "", []
        h, w = bgr.shape[:2]
        # ML Kit devolve blocos em ordem de leitura; aqui: de cima para baixo, esquerda->direita.
        ordered = sorted(result, key=lambda r: (round(r[0][0][1] / 12), r[0][0][0]))
        lines = []
        for box, text, _score in ordered:
            xs = [p[0] for p in box]
            ys = [p[1] for p in box]
            lines.append((text, (min(xs) + max(xs)) / 2 / w, (min(ys) + max(ys)) / 2 / h, (max(ys) - min(ys)) / h))
        return "\n".join(r[1] for r in ordered), lines


STAGE_PREFIX = re.compile(
    r"^(?:(?:B[AÁ]SICO|BASIC|EST[AÁ]GIO\s*[12]|STAGE\s*[12]|EVOLUI\s+DE\s+\S+|POK[EÉ]MON|TREINADOR|ENERGIA)\s+"
    r"|(?:基本|基礎|たね|[12]\s*進化|[12]\s*階進化|[12]\s*阶进化)\s*)+",
    re.IGNORECASE,
)


def extract_fields(text: str, variant: Variant) -> OcrFields:
    normalized = text.replace("\n", " ")
    set_match = SET_CODE.search(normalized)
    number_match = NUMBER_BLOCK.search(normalized)
    if variant.pt_hp_label:
        hp_match = HP_PT.search(normalized)
        hp = (hp_match.group(1) or hp_match.group(2)) if hp_match else None
        name_match = NAME_PT.search(normalized)
    else:
        hp_match = HP_APP.search(normalized)
        hp = hp_match.group(1) if hp_match else None
        name_match = NAME_APP.search(normalized)
    number_block = number_match.group(1) if number_match else None
    card_number = number_block.split("/")[0].strip() if number_block else None
    if card_number and variant.smart_lookup and " " in card_number:
        # "EN 123" / "PAL 123": o prefixo separado é idioma/sigla, não parte do número.
        # Prefixos colados (TG05, GG12, SV051) continuam fazendo parte do número.
        card_number = card_number.split()[-1]
    card_total = number_block.split("/", 1)[1].strip() if number_block and "/" in number_block else None
    return OcrFields(
        set_code=_pick_set_code(normalized, set_match, variant),
        card_number=card_number,
        card_total=card_total or None,
        card_name=_clean_name(name_match.group(1), variant) if name_match else None,
        hp=hp,
        raw_text=text,
    )


# Sigla impressa: começa em maiúscula (SVI, PAL, SV1S, S12a). Minúsculas ("por") não valem.
SET_CODE_BROAD = re.compile(r"\b([A-Z]{1,4}\d{0,2}[A-Za-z]{0,2}(?:\.\d)?)\b")
# Palavras que aparecem em toda carta e coincidem com siglas antigas (HP = Holon Phantoms, EX...).
SET_CODE_STOPWORDS = {
    "HP", "PS", "EX", "GX", "V", "VMAX", "VSTAR", "LV", "POR", "DE", "DA", "DO", "EM", "E",
    "TM", "BREAK", "TAG", "TEAM", "PRISM", "STAR", "ACE", "SPEC",
}


def _pick_set_code(text: str, app_match, variant: Variant) -> str | None:
    app_code = app_match.group(1).upper() if app_match else None
    if not variant.smart_lookup:
        return app_code
    # Proposta: o primeiro token que é uma sigla conhecida (ex.: SVI, SV1S, S12a, PAL).
    for match in SET_CODE_BROAD.finditer(text):
        token = match.group(1)
        if token.upper() in SET_CODE_STOPWORDS:
            continue
        if len(token) >= 2 and resolve_printed_code(token, variant.printed_codes):
            return token.upper()
    return app_code


def _clean_name(raw: str, variant: Variant) -> str | None:
    name = raw.strip()
    if variant.smart_lookup:
        name = STAGE_PREFIX.sub("", name).strip()
    return name or None


# ---------------------------------------------------------------- catálogo
def resolve_printed_code(code: str | None, mapping: dict[str, str]) -> str | None:
    """PrintedCodeResolver.resolve (inclusive a troca 0->O, 1->I, 5->S do app)."""
    if not code:
        return None
    return mapping.get(resolve_key(code))


def resolve_key(code: str) -> str:
    """Mesma normalização de PrintedCodeResolver.normalize."""
    normalized = (
        code.upper().replace("0", "O").replace("1", "I").replace("5", "S")
        .replace(" ", "").replace("-", "").replace("_", "")
    )
    return "".join(ch for ch in normalized if ch.isalnum())


def _norm_number(value: str) -> str:
    return value.upper().replace(" ", "").replace("-", "")


class Catalog:
    def __init__(self, cards: list[dict]) -> None:
        self.cards = cards
        self.by_set: dict[str, list[dict]] = {}
        for card in cards:
            self.by_set.setdefault(card["setId"], []).append(card)

    def find_candidates(self, fields: OcrFields, mapping: dict[str, str], smart: bool = False) -> tuple[list[dict], str]:
        set_id = resolve_printed_code(fields.set_code, mapping)
        if smart:
            found = self._smart_candidates(fields, set_id)
            if found[0]:
                return found
        if set_id and fields.card_number:
            number = _norm_number(fields.card_number)
            exact = [c for c in self.by_set.get(set_id, []) if c["localId"] == number]
            if exact:
                return exact[:1], "SET_AND_NUMBER"
        if set_id:
            cards = self.by_set.get(set_id, [])
            if fields.card_number:
                cards = [c for c in cards if _norm_number(c["localId"]) == _norm_number(fields.card_number)]
            if cards:
                # Proposta: sem número lido, o desempate visual considera a coleção inteira
                # (as 12 primeiras quase nunca contêm a carta certa).
                return (cards if smart else cards[:12]), "SET"
        if fields.card_name and len(fields.card_name) >= 3:
            needle = fields.card_name.lower()  # SQLite LIKE: sem distinção de maiúsculas (ASCII)
            found = sorted((c for c in self.cards if needle in c["name"].lower()), key=lambda c: c["name"])
            if found:
                return found[:12], "NAME"
        return [], "NONE"

    def _smart_candidates(self, fields: OcrFields, set_id: str | None) -> tuple[list[dict], str]:
        """Proposta: usa número/total e nome+número quando não há sigla resolvida."""
        if set_id:
            return [], "NONE"  # o fluxo normal já resolve
        number = _norm_number(fields.card_number).lstrip("0") if fields.card_number else None
        total = fields.card_total.lstrip("0") if fields.card_total and fields.card_total.isdigit() else None
        name = (fields.card_name or "").lower()

        def same_number(card: dict) -> bool:
            return number is not None and _norm_number(card["localId"]).lstrip("0") == number

        if name and number:
            hits = [c for c in self.cards if name in c["name"].lower() and same_number(c)]
            if hits:
                return hits[:12], "NAME_AND_NUMBER"
        if number and total:
            hits = [c for c in self.cards if same_number(c) and str(c.get("setTotal") or "") == total]
            if hits:
                return hits[:12], "NUMBER_AND_TOTAL"
        if name and len(name) >= 3:
            hits = [c for c in self.cards if name in c["name"].lower()]
            if number:
                hits = [c for c in hits if same_number(c)] or hits
            if hits:
                return hits[:12], "NAME"
        return [], "NONE"


# ---------------------------------------------------------------- embedding
class Embedder:
    def __init__(self, model_path: Path) -> None:
        from mediapipe.tasks import python as mp_python
        from mediapipe.tasks.python import vision

        options = vision.ImageEmbedderOptions(
            base_options=mp_python.BaseOptions(model_asset_path=str(model_path)),
        )
        self.embedder = vision.ImageEmbedder.create_from_options(options)
        import mediapipe as mp

        self.mp = mp

    def embed_cached(self, key: str, bgr: np.ndarray) -> np.ndarray:
        cache = self.__dict__.setdefault("_cache", {})
        if key not in cache:
            cache[key] = self.embed(bgr)
        return cache[key]

    def embed(self, bgr: np.ndarray) -> np.ndarray:
        rgb = cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB)
        image = self.mp.Image(image_format=self.mp.ImageFormat.SRGB, data=np.ascontiguousarray(rgb))
        vector = np.asarray(self.embedder.embed(image).embeddings[0].embedding, dtype=np.float64)
        norm = np.linalg.norm(vector)
        return vector / norm if norm > 0 else vector


def _normalize_text(value: str | None) -> str:
    return re.sub(r"[^A-Z0-9]", "", (value or "").upper())


def ocr_score(card: dict, fields: OcrFields, resolved_set: str | None) -> float:
    """DefaultCardRecognitionEngine.computeOcrScore."""
    if not fields.card_number:
        number = 0.4
    elif _norm_number(fields.card_number) == _norm_number(card["localId"]):
        number = 1.0
    else:
        number = 0.0
    if not fields.set_code:
        set_score = 0.4
    elif resolved_set and resolved_set.lower() == card["setId"].lower():
        set_score = 1.0
    elif fields.set_code.lower() == card["setId"].lower():
        set_score = 1.0
    else:
        set_score = 0.0
    if not fields.card_name:
        name = 0.35
    elif _normalize_text(fields.card_name) == _normalize_text(card["name"]):
        name = 1.0
    elif _normalize_text(fields.card_name) in _normalize_text(card["name"]):
        name = 0.75
    else:
        name = 0.0
    return min(1.0, max(0.0, number * 0.45 + set_score * 0.30 + name * 0.25))


@dataclass
class Analysis:
    """Parte do pipeline que não depende da variante (feita uma vez por foto)."""
    cropped: np.ndarray
    preprocess_path: str
    text: str
    query_embedding: np.ndarray
    timings_ms: dict[str, float]
    lines: list = field(default_factory=list)


def analyze(photo_bgr: np.ndarray, ocr: Ocr, embedder: Embedder, robust: bool = False) -> Analysis:
    import time

    timings: dict[str, float] = {}
    t0 = time.perf_counter()
    cropped, path = preprocess(photo_bgr, robust=robust)
    timings["preprocess"] = (time.perf_counter() - t0) * 1000
    t0 = time.perf_counter()
    text, lines = ocr.read_with_lines(cropped)
    timings["ocr"] = (time.perf_counter() - t0) * 1000
    t0 = time.perf_counter()
    query = embedder.embed(cropped)
    timings["embed"] = (time.perf_counter() - t0) * 1000
    return Analysis(cropped, path, text, query, timings, lines)


def recognize(
    analysis: Analysis,
    variant: Variant,
    catalog: Catalog,
    embedder: Embedder,
    reference_image,  # callable(card) -> BGR | None  (CandidateImageProvider)
) -> Result:
    import time

    timings = dict(analysis.timings_ms)
    path = analysis.preprocess_path
    if variant.roi:
        import roi

        fields = roi.extract(analysis.lines, variant)
        candidates, source = roi.find_candidates(fields, catalog, variant)
    else:
        fields = extract_fields(analysis.text, variant)
        candidates, source = catalog.find_candidates(fields, variant.printed_codes, variant.smart_lookup)
    if not candidates:
        return Result(None, 0, "UNIDENTIFIED", [], fields, path, source, timings)

    resolved = resolve_printed_code(fields.set_code, variant.printed_codes)
    t0 = time.perf_counter()
    query = analysis.query_embedding
    ranked = []
    for card in candidates:
        o = ocr_score(card, fields, resolved)
        if variant.roi:
            import roi

            if roi.footer_confirms(card, fields, resolved):
                o = 1.0  # sigla + número (+ total) impressos batem: identificação direta
        ref = reference_image(card)
        if ref is not None:
            similarity = float(np.dot(query, embedder.embed_cached(card["id"], ref)))
            visual = min(1.0, max(0.0, (similarity + 1.0) / 2.0))
            score = o * 0.60 + visual * 0.40
        else:
            score = o
        ranked.append((card["id"], min(1.0, max(0.0, score))))
    ranked.sort(key=lambda r: r[1], reverse=True)
    timings["visual"] = (time.perf_counter() - t0) * 1000

    best_id, best_score = ranked[0]
    confidence = max(0, min(100, round(best_score * 100)))
    status = "AUTO_APPROVED" if confidence >= FALLBACK_GATE else "NEEDS_REVIEW"
    return Result(best_id, confidence, status, ranked[:3], fields, path, source, timings)


def strip_accents(value: str) -> str:
    return "".join(c for c in unicodedata.normalize("NFD", value) if unicodedata.category(c) != "Mn")
