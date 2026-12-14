"""Helpers de UI via adb/uiautomator (só automatiza toques; não identifica cartas)."""
import re, subprocess, sys, time
import xml.etree.ElementTree as ET
ADB = ["adb", "-s", "emulator-5554"]
def sh(*a):
    return subprocess.run(ADB + list(a), capture_output=True, text=True, encoding="utf-8", errors="replace", env={**__import__("os").environ, "MSYS_NO_PATHCONV": "1"}).stdout
def dump():
    sh("shell", "uiautomator", "dump", "/sdcard/ui.xml")
    return ET.fromstring(sh("exec-out", "cat", "/sdcard/ui.xml"))
def nodes(root=None):
    root = root or dump()
    for n in root.iter("node"):
        m = re.findall(r"\d+", n.get("bounds", ""))
        if len(m) == 4:
            x1, y1, x2, y2 = map(int, m)
            yield {"text": n.get("text", ""), "desc": n.get("content-desc", ""), "id": n.get("resource-id", ""),
                   "cx": (x1 + x2) // 2, "cy": (y1 + y2) // 2, "b": (x1, y1, x2, y2), "click": n.get("clickable") == "true",
                   "checked": n.get("checked"), "sel": n.get("selected")}
def tap(x, y): sh("shell", "input", "tap", str(x), str(y))
def find(pat, root=None, by="text"):
    for n in nodes(root):
        if re.search(pat, n[by] or "", re.I): return n
def tap_text(pat, by="text", wait=0):
    n = find(pat, by=by)
    if n: tap(n["cx"], n["cy"]); time.sleep(wait)
    return n
def texts():
    return [n["text"] or n["desc"] for n in nodes() if n["text"] or n["desc"]]
if __name__ == "__main__":
    for t in texts(): print(t)
