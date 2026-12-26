#!/usr/bin/env python3
"""The author's mark: a white cat in thin black glasses behind a laptop with a golden tree on the lid.

A 32x32 sprite placed pixel by pixel, like a Minecraft item. The left half is written out, the right half mirrors it.
"""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
INK = {'k': '#1b1e29', 'w': '#ffffff', 's': '#d3d8e6', 'p': '#f29bab', 'q': '#f8c3cb', 'b': '#050608', 'g': '#dbe9f5',
       'e': '#2f3850', 'c': '#5b6b90', 'd': '#39415a', 'm': '#5d6884', 'y': '#ffd75e', 'o': '#d9962b', 'l': '#fff3b8',
       'a': '#1c2338', 'h': '#2a3450', 'v': '#3d4152'}
HALF = '''
................
..kk............
..kwkk..........
..kwwwkk........
..kwppwwk.......
..kwpppwwk..kkkk
..kwppppwwkkwwsw
..kwpppppwwkwwsw
..kwpppppwwkwwsw
..kkwppppwwkwwww
..kwkwwwwwkwwwww
..kwwkkkkkwwwwww
..kwwwbbbbbwwwww
..kwwbgggggbwwww
..bbbgeeeeegbbbb
..kwbgewweegbwww
..kwbgewweegbwww
..kwbgeeeecgbwww
.skwwbgeccgbwwwp
..kkwwbbbbbwwwwk
.s.kqqwwwwwwwkkw
....kkwwwwwwwwww
......kmmmmmmmmm
......kddddddddd
......kddddddddd
......kddddddddd
...kkkkddddddddd
..kwwwwkdddddddd
..kwwwwkdddddddd
..kwkwkwkkkkkkkk
...kkkkkvvvvvvvv
................'''.strip('\n').split('\n')
# Drawn over the lid: the golden tree and the light at its roots.
TREE = {23: '....oyyyyo....', 24: '..oyylyylyyo..', 25: '.oylyyllyylyo.', 26: 'oy.oy.ly.yo.yo', 27: '..o...ly...o..', 28: '....oyllyo....'}
TAIL = [(27, 28), (28, 28), (28, 27), (29, 27), (29, 26), (29, 25), (29, 24), (29, 23), (28, 22), (28, 21)]
SPARKS = {(12, 1): 'y', (19, 2): 'o', (15, 3): 'l', (0, 9): 'o', (31, 12): 'y', (1, 24): 'y', (31, 6): 'o', (0, 28): 'o', (22, 0): 'y'}


def main():
    im = Image.new('RGBA', (32, 32))
    def put(x, y, c): im.putpixel((x, y), tuple(bytes.fromhex(INK[c][1:])) + (255,))
    for y in range(32):
        for x in range(32):
            edge = min(x, 31 - x) + min(y, 31 - y)
            if edge > 1: put(x, y, 'h' if (x - 15.5) ** 2 + (y - 15.5) ** 2 < 190 else 'a')
    for (x, y), c in SPARKS.items(): put(x, y, c)
    for x, y in TAIL:
        for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1)): put(x + dx, y + dy, 'k')
    for x, y in TAIL: put(x, y, 'w')
    assert len(HALF) == 32 and all(len(r) == 16 for r in HALF), [(i, len(r)) for i, r in enumerate(HALF)]
    for y, row in enumerate(HALF):
        for x, c in enumerate(row):
            if c != '.': put(x, y, c); put(31 - x, y, c)
    for y, row in TREE.items():
        for x, c in enumerate(row):
            if c != '.': put(9 + x, y, c)
    im.save(ROOT / 'src/main/resources/assets/flint/textures/gui/watermark.png', optimize=True)
    im.resize((512, 512), Image.Resampling.NEAREST).save(ROOT / 'src/main/resources/flint_logo.png', optimize=True)


main()
