#!/usr/bin/env python3
"""Animated eyes for the strong emotions, in Flint's own grays.

The feeling is told by the shape of the eye: two lids open, slant, squint or droop, the white fills what is open and the
black pupil moves inside. Only delight and tenderness also draw something in the pupil.
Every mood starts with two closing frames, so one feeling blinks into the next, and then loops.
No colour: that was tried and rejected as creepy.

An eye is a 12x20 tile at 4x resolution (skin rows 3 to 7, the last one is the scarf), written for the eye on the left
of the picture, with its outer side on the left; the other eye is mirrored.
"""
from math import pi, sin
from pathlib import Path
from PIL import Image

S, W, H, EYE = 4, 12, 20, 16
FOLDER = Path(__file__).resolve().parents[1] / 'src/main/resources/assets/flint/textures/entity'
BLACK, GLINT, SOFT, TEAR, EDGE = 0, 236, 134, 255, 60
RIM_TOP, RIM, LID = 134, 200, 222

STARS = ['...WW...|...WW...|.WWWWWW.|WWWWWWWW|.WWWWWW.|.WWWWWW.|.WW..WW.|WW....WW', '........|...WW...|...WW...|.WWWWWW.|..WWWW..|..WWWW..|.WW..WW.|........',
         '........|........|...WW...|..WWWW..|..WWWW..|...WW...|........|........']
HEARTS = ['.WW.WW..|WWWWWWW.|WWWWWWW.|.WWWWW..|..WWW...|...W....', '........|.WW.WW..|.WWWWW..|..WWW...|...W....|........']
HAPPY = '...WW...|..WWWW..|.WW..WW.|WW....WW'
DOT, BIG = 'WW|WW', 'WWWW|WWWW|WWWW|WWWW'


def wave(p, k=0.0): return sin(2 * pi * (p + k))


def step(p, values): return values[int(p * len(values) + .01)]


def eye(up, low, pupil, glint=None, at=(0, 0), extra=()):
    """up(x), low(x): the lids; pupil: x, y, width, height of the black inside the white; glint drawn from `at`."""
    px = [[BLACK if y < EYE else None for _ in range(W)] for y in range(H)]
    x0, y0, w, h = pupil
    for x in range(W):
        top, floor = round(up(x)), round(low(x))
        for y in range(max(0, top), min(EYE, floor)):
            corner = (x in (x0, x0 + w - 1)) and (y in (y0, y0 + h - 1)) and x0 + w < W
            if x0 <= x < x0 + w and y0 <= y < y0 + h and not corner: continue
            px[y][x] = LID if y >= 12 else RIM_TOP if y < top + 3 and x < 5 else RIM
    for j, row in enumerate((glint or '').split('|')):
        for i, c in enumerate(row):
            x, y = at[0] + i, at[1] + j
            if c == 'W' and 0 <= x < W and round(up(x)) <= y < min(EYE, round(low(x))): px[y][x] = GLINT
    for x, y, c in extra:
        if 0 <= x < W and 0 <= y < H: px[y][x] = c
    return px


def shape(rows, x0, y0, ink):
    return [(x0 + i, y0 + j, ink[c]) for j, row in enumerate(rows.split('|')) for i, c in enumerate(row) if c != '.']


def star(p, _):
    n = step(p, [0, 0, 1, 2, 1, 0])
    return eye(lambda x: 1 - wave(p), lambda x: 16, (3, 0, 9, 13 - round(.6 * wave(p))), STARS[n], (4, 4))


def lids_up(p, much):
    """Cheeks pushing the lower lid into an arch, the way a real smile does."""
    return lambda x: 12.4 - (much + wave(p)) * sin(pi * (x + .5) / 12)


def smile(p, glint, at, much, up):
    px = eye(lambda x: up, lambda x: 16, (4, 0, 8, 16))
    for x, y, c in shape(glint, *at, {'W': GLINT}): px[y][x] = c
    arch = lids_up(p, much)
    for x in range(W):
        for y in range(round(arch(x)), EYE): px[y][x] = LID
    return px


def heart(p, _): return smile(p, HEARTS[step(p, [0, 0, 1, 0, 1, 1])], (4, 2), 2.2, 4)


def joy(p, _): return smile(p, HAPPY, (4, 4 - round(.5 + .5 * wave(p))), 2.8, 6)


def surprise(p, _):
    # White all around a small trembling pupil.
    shake = step(p, [0, 1, 0, 0, -1, 0])
    small = step(p, [0, 0, 0, 1, 0, 0])
    return eye(lambda x: 3 - (2 < x < 10), lambda x: 16, (4 + shake + small, 5 + small, 6 - 2 * small, 8 - 2 * small), DOT, (5 + shake + small, 6 + small))


def cry(p, _):
    # The lid slants down to the outside and the lower one trembles. A drop swells on it and runs down the cheek.
    n = int(p * 8 + .01)
    low = lambda x: 16
    drop = [shape('.TT.|.TT.', 0, 13, {'T': TEAR}), shape('kTTk|kTTk|.kk.', 0, 12, {'T': TEAR, 'k': EDGE}),
            shape('.kk.|kTTk|kTTk|.kk.', 0, 13, {'T': TEAR, 'k': EDGE}), shape('.TT.|kTTk|kTTk|.kk.', 0, 14, {'T': TEAR, 'k': EDGE}),
            shape('.TT.|.TT.|kTTk|kTTk', 0, 16, {'T': TEAR, 'k': EDGE}), shape('.TT.|.TT.', 0, 18, {'T': TEAR}), [], []][n]
    return eye(lambda x: 9.4 - x * .62, low, (4, 0, 8, 12 + (n % 2)), BIG, (6 + n % 2, 6), drop)


def angry(p, _):
    # Lids meet in a hard slant towards the nose; the pupil is pressed against them.
    tight = .5 * wave(p)
    return eye(lambda x: 1.4 + .85 * x + tight, lambda x: 15.4 - tight, (5, 0, 5, 12), DOT, (6, 9))


def sleepy(p, _):
    # Slowly sinking, a jerk awake, sinking again.
    top = step(p, [8, 9, 10, 11, 12, 14, 14, 9])
    return eye(lambda x: top - .12 * x, lambda x: 16 if top < 14 else 15.4 + (3 < x < 9), (4, 0, 8, 14), DOT if top < 11 else None, (5, 11))


def think(p, second):
    # Looks up and aside; the second eye is narrowed.
    dx = step(p, [1, 1, 1, 2, 4, 4, 4, 2])
    dx = 5 - dx if second else dx
    return eye((lambda x: 6 + .1 * x) if second else (lambda x: 1 + .1 * x), lambda x: 16 if not second else 15, (1 + dx, 0, 7, 10), 'WWW|WWW|WWW', (3 + dx, 7 if second else 4))


def smug(p, second):
    # Heavy flat lid, the lower one raised at the outer corner, a slow look to the side and back.
    dx = step(p, [1, 1, 2, 4, 4, 4, 4, 2])
    dx = 5 - dx if second else dx
    return eye(lambda x: 8 - (2 if second else 0), lambda x: 14.2 + .16 * x, (1 + dx, 0, 7, 13), 'WWW|WWW', (3 + dx, 9 - (2 if second else 0)))


def dizzy(p, second):
    # The eye itself is a wobbling cross.
    px = eye(lambda x: 16, lambda x: 0, (0, 0, 0, 0))
    tilt = 1.6 * wave(p + (.25 if second else 0))
    for y in range(3, 15):
        for x in range(W):
            u, v = x - 5.5, (y - 8.5)
            a = u + tilt * v / 6
            b = v - tilt * u / 6
            if abs(abs(a) - abs(b)) < 1.35: px[y][x] = LID if y > 8 else RIM
    return px


MOODS = {'star': (6, star), 'heart': (6, heart), 'surprise': (6, surprise), 'cry': (8, cry), 'angry': (4, angry),
         'sleepy': (8, sleepy), 'joy': (6, joy), 'think': (8, think), 'smug': (8, smug), 'dizzy': (6, dizzy)}


def closing(px, lid):
    """The same eye while the upper lid passes over it."""
    out = [row[:] for row in px]
    for y in range(EYE):
        if y < lid: out[y] = [BLACK] * W
    if lid >= 12:
        for y in range(12, EYE): out[y] = [BLACK] * W
        for x in range(1, 11): out[12 + (3 < x < 9)][x] = SOFT
    return out


def main():
    for old in FOLDER.glob('flint_*_f*.png'): old.unlink()
    base = Image.open(FOLDER / 'flint.png').convert('RGBA').resize((64 * S, 64 * S), Image.Resampling.NEAREST)
    for mood, (count, draw) in MOODS.items():
        loops = [[draw(i / count, second) for i in range(count)] for second in (False, True)]
        for n in range(count + 2):
            out = base.copy()
            for second in (False, True):
                px = loops[second][n - 2] if n > 1 else closing(loops[second][0], 13 - 5 * n)
                for y in range(H):
                    for x in range(W + S):
                        # The outer edge wraps around to the side of the head by one skin pixel.
                        v = px[y][max(0, x - S)]
                        if v is None: continue
                        for layer in (8, 40):
                            at = (layer + 8) * S + S - 1 - x if second else layer * S - S + x
                            out.putpixel((at, 11 * S + y), (v, v, v, 255))
            out.save(FOLDER / f'flint_{mood}_f{n}.png', optimize=True)


if __name__ == '__main__':
    main()
