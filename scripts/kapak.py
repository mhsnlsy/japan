#!/usr/bin/env python3
"""EPUB kapağını üretir: content/epub/kapak.jpg (Pillow gerekir, bir kez çalıştırılır)."""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont, ImageFilter
import random

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "content" / "epub" / "kapak.jpg"
F = ROOT / "content" / "epub" / "fonts"
CJK = "/usr/share/fonts/opentype/noto/NotoSerifCJK-Bold.ttc"

W, H = 1600, 2560
PAPER = (244, 238, 226)
INK = (34, 30, 28)
RED = (190, 40, 38)

img = Image.new("RGB", (W, H), PAPER)
# hafif kâğıt dokusu
random.seed(7)
noise = Image.new("L", (W, H))
px = noise.load()
for y in range(0, H, 2):
    for x in range(0, W, 2):
        v = 128 + random.randint(-9, 9)
        px[x, y] = v
noise = noise.filter(ImageFilter.GaussianBlur(1.2))
img = Image.composite(img, Image.new("RGB", (W, H), (226, 218, 202)), noise.point(lambda v: 255 - (v - 110) * 3 if v > 110 else 255))
d = ImageDraw.Draw(img)

# kırmızı güneş
cx, cy, r = 1030, 900, 430
d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=RED)

# dikey 日本 yazısı
fj = ImageFont.truetype(CJK, 230, index=0)
x0 = 250
for i, ch in enumerate("日本"):
    d.text((x0, 420 + i * 270), ch, font=fj, fill=INK)

def f(name, size):
    return ImageFont.truetype(str(F / f"CrimsonText-{name}.ttf"), size)

def center(text, y, font, fill=INK):
    w = d.textlength(text, font=font)
    d.text(((W - w) / 2, y), text, font=font, fill=fill)

d.line((180, 1560, W - 180, 1560), fill=INK, width=4)
center("JAPONYA", 1610, f("SemiBold", 230))
center("Yedi günlük bir rehberin defteri", 1880, f("Italic", 84))
center("Tokyo · Fuji · Hakone · Kyoto · Nara · Kobe · Osaka", 2010, f("Regular", 62))
d.line((180, 2140, W - 180, 2140), fill=INK, width=2)
center("32 durak  ·  tarih, bugün, yakından bakış ve pratik bilgiler", 2200, f("Regular", 52), fill=(90, 80, 72))

img.save(OUT, quality=90)
print("kapak:", OUT)
