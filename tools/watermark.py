#!/usr/bin/env python3
"""The author's mark: a white cat in round glasses typing on a laptop, the screen shining in the lenses."""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
N = 64
im = Image.new('RGBA', (N, N), (0, 0, 0, 0))
d = ImageDraw.Draw(im)
LINE, FUR, SHADE, PINK = '#20242e', '#fbfaf5', '#d5d9e2', '#f3a3b0'
d.rounded_rectangle((0, 0, 63, 63), 10, fill='#1c2b3a')
d.ellipse((6, 4, 57, 55), fill='#27435a')
# Tail
d.line([(50, 50), (57, 44), (57, 35), (53, 32)], fill=LINE, width=6)
d.line([(50, 50), (57, 44), (57, 35), (54, 33)], fill=FUR, width=3)
# Body
d.ellipse((13, 34, 50, 66), fill=FUR, outline=LINE)
# Ears
for ear, inner in (((13, 24), (14, 5), (28, 14)), ((16, 17), (17, 10), (23, 14))), (((50, 24), (49, 5), (35, 14)), ((47, 17), (46, 10), (40, 14))):
    d.polygon(ear, fill=FUR, outline=LINE)
    d.polygon(inner, fill=PINK)
# Head
d.ellipse((10, 11, 53, 44), fill=FUR, outline=LINE)
d.polygon([(14, 22), (15, 16), (28, 13), (35, 13), (48, 16), (49, 22), (40, 24), (24, 24)], fill=FUR)
for x in (29, 32, 35): d.line((x, 13, x, 16), fill=SHADE)
# Cheeks, nose, mouth, whiskers
d.rectangle((14, 34, 17, 35), fill=PINK); d.rectangle((46, 34, 49, 35), fill=PINK)
d.rectangle((31, 33, 32, 33), fill=PINK); d.point([(30, 35), (31, 34), (32, 34), (33, 35), (29, 34), (34, 34)], fill=LINE)
for y, dy in ((31, -1), (34, 1)):
    d.line((3, y + dy, 11, y), fill=SHADE); d.line((52, y, 60, y + dy), fill=SHADE)
# Glasses with lines of code reflected in them
for x in (15, 34):
    d.ellipse((x, 19, x + 14, 32), fill='#14384a', outline=LINE, width=2)
    for y, a, b, c in ((23, 4, 8, '#7df3d0'), (25, 5, 10, '#ffffff'), (27, 4, 7, '#ffd36b')): d.line((x + a, y, x + b, y), fill=c)
    d.point([(x + 10, 22), (x + 11, 23)], fill='#ffffff')
d.line((29, 24, 34, 24), fill=LINE, width=2)
# Laptop seen from behind, glowing upward
d.rounded_rectangle((15, 42, 48, 58), 2, fill='#aeb8c8', outline=LINE)
d.line((17, 43, 46, 43), fill='#e8fbff')
d.rectangle((12, 58, 51, 60), fill='#7d899c', outline=LINE)
# A paw print instead of a logo
d.ellipse((29, 50, 34, 54), fill=FUR)
for x, y in ((27, 48), (30, 46), (33, 46), (36, 48)): d.rectangle((x - (x > 31), y, x + 1 - (x > 31), y + 1), fill=FUR)
# Typing paws on both sides
for x in (9, 45):
    d.ellipse((x, 51, x + 9, 59), fill=FUR, outline=LINE)
    d.point([(x + 3, 57), (x + 6, 57)], fill=LINE)
im.save(ROOT / 'src/main/resources/assets/flint/textures/gui/watermark.png', optimize=True)
big = im.resize((256, 256), Image.Resampling.NEAREST)
big.save(ROOT / 'src/main/resources/flint_logo.png', optimize=True)
