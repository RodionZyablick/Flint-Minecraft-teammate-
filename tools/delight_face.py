#!/usr/bin/env python3
"""Widen only the original black eyes, and add tiny achromatic catchlights."""
from pathlib import Path
from PIL import Image
folder=Path(__file__).resolve().parents[1]/'src/main/resources/assets/flint/textures/entity'
base=Image.open(folder/'flint.png').convert('RGBA').resize((256,256),Image.Resampling.NEAREST)
out=base.copy()
for i,h in enumerate((40,45)):
    x=h*4
    gray=base.getpixel((x+(8 if i==0 else 0),48))
    pupil=base.getpixel((x+5,49))
    assert gray[:3]==(232,232,232) and pupil==(0,0,0,255)
    # Flat, large black pixels stay; only the top inner aperture and its glints change.
    start=x+3 if i==0 else x+1
    out.paste(pupil,(start,46,start+7,48))
    gx=x+7 if i==0 else x+2
    out.paste(gray,(gx,47,gx+4,51))
    sx=x+4 if i==0 else x+7
    out.paste((205,205,205,255),(sx,52,sx+2,54))
for y in range(256):
    for x in range(256):
        if not (46<=y<56 and (160<=x<172 or 180<=x<192)):
            assert out.getpixel((x,y))==base.getpixel((x,y)),(x,y)
out.save(folder/'flint_delight.png',optimize=True)
