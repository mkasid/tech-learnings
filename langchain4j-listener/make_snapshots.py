"""Render real run output and real listener code into PNGs (text read verbatim from disk)."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont
D = Path(__file__).parent / "langchain4j-listener"
OUT = Path(__file__).parent.parent / "output"
F = ImageFont.truetype("C:/Windows/Fonts/consola.ttf", 24); B = ImageFont.truetype("C:/Windows/Fonts/consolab.ttf", 24)
LH = 33
def panel(title, lines, path, hi=()):
    w = max(900, 60 + max(len(l) for l in lines) * 13); h = 110 + LH * len(lines)
    img = Image.new("RGB", (w, h), (24, 26, 31)); d = ImageDraw.Draw(img)
    d.rectangle([0, 0, w, 40], fill=(44, 47, 55))
    for i, c in enumerate([(255, 95, 86), (255, 189, 46), (39, 201, 63)]): d.ellipse([16+i*26, 12, 32+i*26, 28], fill=c)
    d.text((120, 6), title, font=B, fill=(200, 200, 200)); y = 60
    for l in lines:
        col = (140, 180, 255) if l.startswith("==") else (255, 140, 120) if "error=" in l or "failures=1" in l else (215, 215, 215)
        d.text((24, y), l.replace("\t", "    "), font=F, fill=col); y += LH
    img.save(path); print(path, img.size)
run = (D / "run-output.txt").read_text(encoding="utf8").rstrip("\n").splitlines()
panel("run output", run, OUT / "snapshot-1.png")
src = (D / "src/main/java/demo/MeterListener.java").read_text(encoding="utf8").splitlines()
body = [l for l in src if not l.startswith("import")][1:]
panel("MeterListener.java", [l for l in body if l.strip()], OUT / "snapshot-2.png")
