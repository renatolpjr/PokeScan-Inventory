"""Recorte em resolução máxima + ROI do rodapé (nitidez + ampliação) e OCR com Tesseract, para comparar."""
import sys, glob, re, csv, subprocess, os, time
import cv2, numpy as np
from PIL import Image, ImageOps
sys.path.insert(0, os.path.dirname(__file__))
from crop_proto import load, new_quad

TESS = r"C:\Program Files\Tesseract-OCR\tesseract.exe"
CW, CH = 1260, 1760  # 20 px/mm

def order(q):
    q = q.astype(np.float32); s = q.sum(1); d = np.diff(q, axis=1).ravel()
    return np.array([q[np.argmin(s)], q[np.argmin(d)], q[np.argmax(s)], q[np.argmax(d)]], np.float32)

def warp_full(path):
    small = load(path)
    q = new_quad(small)
    if q is None: return None
    full = load(path, max_side=10**6)
    k = full.shape[0] / small.shape[0]
    M = cv2.getPerspectiveTransform(order(q) * k, np.float32([[0, 0], [CW, 0], [CW, CH], [0, CH]]))
    return cv2.warpPerspective(full, M, (CW, CH), flags=cv2.INTER_CUBIC)

def sharpen(img, amount=1.0, sigma=2.0):
    blur = cv2.GaussianBlur(img, (0, 0), sigma)
    return cv2.addWeighted(img, 1 + amount, blur, -amount, 0)

def footer_roi(card, up=2.0):
    roi = card[int(0.905 * CH):int(0.985 * CH), :]
    roi = cv2.resize(roi, None, fx=up, fy=up, interpolation=cv2.INTER_CUBIC)
    return sharpen(roi)

NUM = re.compile(r"([A-Za-z0-9]{1,5})?\s*(\d{1,3})\s*/\s*(\d{2,3})")
def tess(img, psm=6):
    cv2.imwrite("data/_roi.png", img)
    r = subprocess.run([TESS, "data/_roi.png", "-", "--psm", str(psm), "-l", "eng"], capture_output=True, text=True)
    return " ".join(r.stdout.split())

if __name__ == "__main__":
    gt = {os.path.basename(r["file"]): r for r in csv.DictReader(open("data/test_ground_truth.csv", encoding="utf-8"))}
    files = sorted(glob.glob(sys.argv[1]))[: int(sys.argv[2]) if len(sys.argv) > 2 else None]
    ok_num = ok_set = 0; t0 = time.time(); n = 0
    os.makedirs("data/roi", exist_ok=True)
    for f in files:
        g = gt[os.path.basename(f)]
        card = warp_full(f)
        if card is None: continue
        roi = footer_roi(card); n += 1
        cv2.imwrite("data/roi/" + os.path.basename(f), roi)
        txt = tess(roi)
        nums = [m for m in NUM.finditer(txt)]
        num_ok = any(m.group(2).lstrip("0") == g["numero"].lstrip("0") for m in nums)
        set_ok = g["colecao"].upper() in txt.upper().replace(" ", "")
        ok_num += num_ok; ok_set += set_ok
        print(f"{os.path.basename(f):28} num={'OK' if num_ok else '--'} sigla={'OK' if set_ok else '--'} | {txt[:90]}")
    print(f"Tesseract ROI: {n} fotos | número {ok_num} | sigla {ok_set} | {(time.time()-t0)/max(n,1):.1f}s/foto (inclui decodificar)")
