import json, sys
from pathlib import Path
import cv2, numpy as np
import pipeline as pl, evaluate as ev, roi
model = Path("../../vision/vision-embedding/src/main/assets/mobilenet_v3_small_embedder.tflite")
ocr, emb = pl.Ocr(), pl.Embedder(model)
d = Path("data/en"); cards = json.loads((d/"catalog.json").read_text(encoding="utf-8"))
codes = ev.proposal_codes(json.loads((d/"abbreviations.json").read_text(encoding="utf-8")), cards)
for path in sys.argv[1:]:
    photo = cv2.imdecode(np.fromfile(path, np.uint8), cv2.IMREAD_COLOR)
    for robust in (False, True):
        a = pl.analyze(photo, ocr, emb, robust=robust)
        v = pl.Variant("roi", codes, True, True, roi=True)
        r = pl.recognize(a, v, pl.Catalog(cards), emb, ev.ReferenceImages(d/"cache"/"low"))
        f = r.ocr
        print(f"{Path(path).name[:8]} robust={robust} [{a.preprocess_path} {a.cropped.shape[1]}x{a.cropped.shape[0]}] -> {r.best_id} {r.confidence} {r.status} | rodape={f.footer_source} {f.set_code} {f.language_code} {f.card_number}/{f.card_total} nome={f.card_name!r}")
        print("   linhas de baixo:", [(l[0], round(l[2],2)) for l in a.lines if l[2] > 0.7][:8])
