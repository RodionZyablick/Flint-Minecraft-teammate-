#!/usr/bin/env python3
"""Strong emotions told by the glint alone, in Flint's own grays.

The black eye, the gray rim and the white mask of the approved skin stay. No colour, no round eyeballs: both were
tried and rejected as creepy. A glint is up to 8x11 pixels at 4x resolution, bottom-aligned to the mask, written
for the eye on the left of the picture (its outer side is on the left); the other eye is mirrored.
"""
from pathlib import Path
from PIL import Image

S = 4
FOLDER = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/flint/textures/entity'
BLACK, GLINT, SOFT = (0, 0, 0, 255), (232, 232, 232, 255), (134, 134, 134, 255)
# mood: (frames, lowered rim rows)
MOODS = {
    'star': (['...W....|...W....|..WWW...|WWWWWWW.|.WWWWW..|.WWWWW..|.WW.WW..|.W...W..|........',
              '........|...W....|...W....|.WWWWW..|..WWW...|..W.W...|........|......W.|........'], 0),
    'heart': (['.WW.WW..|WWWWWWW.|WWWWWWW.|.WWWWW..|..WWW...|...W....|........|........',
               '........|..W.W...|.WWWWW..|.WWWWW..|..WWW...|...W....|........|........'], 0),
    'surprise': (['..WWW...|.WWWWW..|.WWWWW..|.WWWWW..|.WWWWW..|..WWW...|........|.....WW.|.....WW.|........'], 0),
    'cry': (['........|.WWWW...|.WWWW...|.WWWW...|.....WW.|.....WW.|gg..gg..|WWgWWggW',
             '........|..WWWW..|..WWWW..|..WWWW..|.WW.....|.WW.....|..gg..gg|gWWggWWW'], 0),
    'angry': (['WW......|WWWW....|.WWWWW..|...WWWW.|.....WW.|........|........'], 2),
    'sleepy': (['........|..WWWW..|........|........', '........|gg....gg|.gggggg.|........'], 4),
    'joy': (['...WW...|..WWWW..|.WW..WW.|WW....WW|W......W|........|........'], 0),
    'think': (['.WWWW...|.WWWW...|.WWWW...|.WWWW...|........|........|........|........'], 0),
    'smug': (['WWWWWW..|.WWWW...|........|........|........'], 3),
    'dizzy': (['WW...WW.|.WW.WW..|..WWW...|..WWW...|.WW.WW..|WW...WW.|........'], 0),
}
INK = {'.': BLACK, 'W': GLINT, 'g': SOFT}


def main():
    base = Image.open(FOLDER / 'flint.png').convert('RGBA').resize((64 * S, 64 * S), Image.Resampling.NEAREST)
    for mood, (frames, lid) in MOODS.items():
        for n, frame in enumerate(frames):
            rows = frame.split('|')
            assert all(len(r) == 8 for r in rows) and len(rows) <= 11, (mood, n)
            out = base.copy()
            for left, x0 in ((True, 40 * S), (False, 45 * S)):
                inner = x0 + (S if left else 0)
                out.paste(BLACK, (inner, 12 * S, inner + 8, 14 * S))
                rim = x0 if left else x0 + 8
                if lid: out.paste(BLACK, (rim, 12 * S, rim + S, 12 * S + lid))
                for j, row in enumerate(rows):
                    for i, c in enumerate(row if left else row[::-1]):
                        if c != '.': out.putpixel((inner + i, 14 * S - len(rows) + j), INK[c])
            # Everything outside the two eye tiles and the black fur right above them is the original skin.
            for y in range(out.height):
                for x in range(out.width):
                    if not (45 <= y < 56 and (160 <= x < 172 or 180 <= x < 192)):
                        assert out.getpixel((x, y)) == base.getpixel((x, y))
                    r, g, b, _ = out.getpixel((x, y))
                    if 160 <= x < 192 and 44 <= y < 60: assert r == g == b, 'the eyes stay colourless'
            out.save(FOLDER / f'flint_{mood}_f{n}.png', optimize=True)


main()
