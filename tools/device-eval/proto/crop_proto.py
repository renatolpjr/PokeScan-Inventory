"""Protótipo do recorte (mesmo OpenCV do app) para escolher o algoritmo antes de portar para Kotlin."""
import sys, glob, math
import cv2, numpy as np
from PIL import Image, ImageOps

RATIO = 63 / 88

def load(path, max_side=1600):
    im = ImageOps.exif_transpose(Image.open(path)).convert("RGB")
    w, h = im.size; s = 1
    while max(w, h) // (s * 2) >= max_side: s *= 2
    im = im.resize((w // s, h // s), Image.BILINEAR) if s > 1 else im
    a = np.array(im)[:, :, ::-1]
    if a.shape[0] < a.shape[1]: a = cv2.rotate(a, cv2.ROTATE_90_CLOCKWISE)
    return a

def old_quad(img, min_area=0.12):
    g = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY); g = cv2.GaussianBlur(g, (5, 5), 0)
    e = cv2.Canny(g, 50, 150)
    cs, _ = cv2.findContours(e, cv2.RETR_LIST, cv2.CHAIN_APPROX_SIMPLE)
    best, ba = None, 0
    for c in cs:
        a = cv2.contourArea(c)
        if a < min_area * img.shape[0] * img.shape[1]: continue
        ap = cv2.approxPolyDP(c, 0.02 * cv2.arcLength(c, True), True)
        if len(ap) == 4 and cv2.isContourConvex(ap) and a > ba: best, ba = ap.reshape(4, 2), a
    return best

def quad_ratio(q):
    q = q.astype(float); d = [np.linalg.norm(q[i] - q[(i + 1) % 4]) for i in range(4)]
    w, h = (d[0] + d[2]) / 2, (d[1] + d[3]) / 2
    return min(w, h) / max(w, h)

def to_quad(c):
    hull = cv2.convexHull(c)
    peri = cv2.arcLength(hull, True)
    for eps in (0.02, 0.03, 0.04, 0.05, 0.06, 0.08):
        ap = cv2.approxPolyDP(hull, eps * peri, True)
        if len(ap) == 4: return ap.reshape(4, 2)
    return None

def new_quad(img, min_area=0.08):
    """Cinza → (Canny dilatado | Otsu) → contornos externos → casco convexo → 4 cantos com proporção de carta."""
    H, W = img.shape[:2]
    g = cv2.cvtColor(img, cv2.COLOR_BGR2GRAY)
    b = cv2.GaussianBlur(g, (5, 5), 0)
    med = float(np.median(b))
    masks = []
    e = cv2.Canny(b, max(10, 0.66 * med * 0.5), min(255, 1.33 * med * 0.5) + 40)
    masks.append(cv2.morphologyEx(cv2.dilate(e, np.ones((3, 3), np.uint8)), cv2.MORPH_CLOSE, np.ones((9, 9), np.uint8)))
    _, otsu = cv2.threshold(b, 0, 255, cv2.THRESH_BINARY_INV + cv2.THRESH_OTSU)
    masks.append(cv2.morphologyEx(otsu, cv2.MORPH_CLOSE, np.ones((15, 15), np.uint8)))
    best, bs = None, 0
    for m in masks:
        cs, _ = cv2.findContours(m, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
        for c in cs:
            a = cv2.contourArea(c)
            if a < min_area * W * H or a > 0.97 * W * H: continue
            q = to_quad(c)
            if q is None: continue
            r = quad_ratio(q)
            if abs(r - RATIO) > 0.12: continue
            qa = cv2.contourArea(q.astype(np.float32))
            fill = a / max(qa, 1)
            if fill < 0.85: continue
            score = qa * (1 - abs(r - RATIO))
            if score > bs: best, bs = q, score
    return best

if __name__ == "__main__":
    files = sorted(glob.glob(sys.argv[1]))
    o = n = 0
    for f in files:
        img = load(f)
        a, b = old_quad(img), new_quad(img)
        o += a is not None; n += b is not None
        if len(sys.argv) > 2 and b is not None:
            v = img.copy(); cv2.polylines(v, [b.astype(np.int32)], True, (0, 0, 255), 6)
            cv2.imwrite(sys.argv[2] + "/" + f.replace("\\", "/").split("/")[-1], cv2.resize(v, None, fx=0.3, fy=0.3))
    print(f"{len(files)} fotos | quad antigo {o} | quad novo {n}")
