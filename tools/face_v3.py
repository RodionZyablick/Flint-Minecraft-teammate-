#!/usr/bin/env python3
"""Animate only the eye tiles on the user's unmodified skin. No replacement art."""
from pathlib import Path
from PIL import Image
S = 4
root = Path(__file__).resolve().parents[1]
textures = root / 'src/main/resources/assets/flint/textures/entity'
base = Image.open(textures/'flint.png').convert('RGBA').resize((64*S,64*S),Image.Resampling.NEAREST)
outer = (40,45)
styles = {
    # Offsets are expressed in subpixels of the original one-square highlight.
    'tender': { 'dy':0, 'h':4, 'w':4, 'lid':0 },
    'alert':  { 'dy':0, 'h':5, 'w':4, 'lid':0 },
    'curious':{ 'dy':1, 'h':4, 'w':4, 'lid':0 },
    'uneasy': { 'dy':3, 'h':3, 'w':3, 'lid':2 },
    'joy':    { 'dy':3, 'h':2, 'w':4, 'lid':2 },
    'sad':    { 'dy':4, 'h':3, 'w':4, 'lid':1 },
}
def atlas_for(mood, look):
    cfg = styles[mood]
    out = base.copy()
    for eye, h in enumerate(outer):
        ix = 2 if eye==0 else 0
        on = base.getpixel(((h+ix)*S,12*S))
        black = base.getpixel(((h+1)*S,12*S))
        assert on[:3] == (232,232,232) and black == (0,0,0,255)
        # Preserve the original gray L-shaped rim, black pupil, and outside
        # layers. Move the same original square on the inside of that rim.
        out.paste(black, ((h+ix)*S,12*S,(h+ix+1)*S,13*S))
        lo,hi = ((h+1)*S,(h+3)*S) if eye==0 else (h*S,(h+2)*S)
        x0 = max(lo, min(hi-cfg['w'], (h+ix)*S + look))
        y0 = 12*S+cfg['dy']
        out.paste(on, (x0, y0, x0+cfg['w'], y0+cfg['h']))
        if cfg['lid']:
            # Keep the corner block, but the same eyelid covers a little more
            # of the aperture, never filling in a new round sclera.
            rim = h if eye==0 else h+2
            out.paste(black, (rim*S,12*S,(rim+1)*S,12*S+cfg['lid']))
    return out
def verify(out):
    for y in range(out.height):
        for x in range(out.width):
            if not (12*S<=y<14*S and any(h*S<=x<(h+3)*S for h in outer)):
                assert out.getpixel((x,y))==base.getpixel((x,y)),(x,y)
for mood in styles:
    looks=[(1,0)] if mood=='joy' else [(0,-2),(1,0),(2,2)]
    for v,look in looks:
        # Forward tenderness centers the same square a fraction toward
        # the middle of each eye, to give it a soft look without a head swap.
        out=atlas_for(mood,look)
        if mood=='tender' and v==1:
            for eye,h in enumerate(outer):
                mark=(h+(2 if eye==0 else 0))*S
                color=base.getpixel((mark,12*S))
                out.paste((0,0,0,255),(mark,12*S,mark+S,13*S))
                mark+=-1 if eye==0 else 1
                out.paste(color,(mark,12*S,mark+S,13*S))
        verify(out)
        out.save(textures/f'flint_{mood}_{v}.png',optimize=True)
print('PASS: all mood textures stay inside the original outer eye tiles.')
