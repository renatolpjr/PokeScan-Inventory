import sys,cv2,numpy as np,glob,os
sys.path.insert(0,os.path.dirname(__file__))
from crop_proto import load,new_quad,RATIO
def old_minrect(img):
    g=cv2.GaussianBlur(cv2.cvtColor(img,cv2.COLOR_BGR2GRAY),(5,5),0); e=cv2.Canny(g,50,150)
    c=cv2.morphologyEx(e,cv2.MORPH_CLOSE,np.ones((7,7),np.uint8))
    cs,_=cv2.findContours(c,cv2.RETR_EXTERNAL,cv2.CHAIN_APPROX_SIMPLE); best=None;ba=0
    for k in cs:
        r=cv2.minAreaRect(k); w,h=r[1]
        if w<=0 or h<=0: continue
        a=w*h; ratio=min(w,h)/max(w,h)
        if a<0.25*img.shape[0]*img.shape[1] or abs(ratio-RATIO)>RATIO*0.15: continue
        if a>ba: ba=a;best=cv2.boxPoints(r)
    return best
out=[]
for f in sys.argv[1:]:
    img=load(f); H,W=img.shape[:2]
    q=new_quad(img); m=old_minrect(img)
    qa=cv2.contourArea(q.astype(np.float32)) if q is not None else 0
    ma=cv2.contourArea(m.astype(np.float32)) if m is not None else 0
    print(os.path.basename(f), f"quad={qa/(W*H):.2f} minrect={ma/(W*H):.2f}")
    v=img.copy()
    if q is not None: cv2.polylines(v,[q.astype(np.int32)],True,(0,0,255),5)
    if m is not None: cv2.polylines(v,[m.astype(np.int32)],True,(0,255,0),3)
    out.append(cv2.resize(v,(300,400)))
cv2.imwrite('data/cmp.jpg',np.hstack(out))
