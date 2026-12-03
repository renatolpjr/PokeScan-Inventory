"""Roda o pipeline nas fotos reais de real/ e mostra cada etapa (3 variantes)."""
import json
from pathlib import Path
import cv2, numpy as np
import pipeline as pl, evaluate as ev, roi

CASES = [("real/gourgeist_cri_en.jpg", "pt", "me04-041"), ("real/liepard_dlr_pt.jpg", "pt", "me06-065")]
model = Path("../../vision/vision-embedding/src/main/assets/mobilenet_v3_small_embedder.tflite")
ocr, emb = pl.Ocr(), pl.Embedder(model)
CAT = {}
def load(lang):
    if lang not in CAT:
        d = Path("data") / lang
        cards = json.loads((d / "catalog.json").read_text(encoding="utf-8"))
        abbr = json.loads((d / "abbreviations.json").read_text(encoding="utf-8"))
        CAT[lang] = (pl.Catalog(cards), ev.proposal_codes(abbr, cards), ev.ReferenceImages(d / "cache" / "low"))
    return CAT[lang]

for path, app_lang, truth in CASES:
    photo = cv2.imdecode(np.fromfile(path, np.uint8), cv2.IMREAD_COLOR)
    print(f"\n=== {path} (esperado {truth}; idioma configurado no app: {app_lang})")
    a = pl.analyze(photo, ocr, emb)
    catalog, codes, refs = load(app_lang)
    for v in [pl.Variant("app_atual", pl.APP_PRINTED_CODES), pl.Variant("proposta", codes, True, True)]:
        r = pl.recognize(a, v, catalog, emb, refs)
        print(f"  {v.name:9} [{a.preprocess_path}] -> {r.best_id} conf={r.confidence} {r.status} fonte={r.candidate_source}")
    b = pl.analyze(photo, ocr, emb, robust=True)
    cv2.imwrite(path.replace(".jpg", ".roi-crop.jpg"), b.cropped)
    # 1ª passada no catálogo configurado; se o rodapé indicar outro idioma, usa o catálogo dele.
    v = pl.Variant("roi", codes, True, True, roi=True)
    f = roi.extract(b.lines, v)
    lang = f.language_code if f.language_code in ("pt", "en", "ja", "zh-tw") else app_lang
    catalog, codes, refs = load(lang)
    v = pl.Variant("roi", codes, True, True, roi=True)
    r = pl.recognize(b, v, catalog, emb, refs)
    f = r.ocr
    print(f"  roi       [{b.preprocess_path}] -> {r.best_id} conf={r.confidence} {r.status} fonte={r.candidate_source} catalogo={lang}")
    print(f"            rodape={f.footer_source} sigla={f.set_code} idioma={f.language_code} regul={f.regulation} num={f.card_number}/{f.card_total} nome={f.card_name!r} hp={f.hp} top={[(i, round(s, 2)) for i, s in r.top]}")
