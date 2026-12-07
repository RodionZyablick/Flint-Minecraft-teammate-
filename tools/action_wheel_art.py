"""Generate original ring UI textures; shared angular rules with FlintRadialLayout."""
from pathlib import Path
from math import atan2, cos, pi, sin, hypot
from PIL import Image
size=240
root=Path('src/main/resources/assets/flint/textures/gui/action')
root.mkdir(parents=True,exist_ok=True)
for count in (2,3,5,6):
    half=pi/count
    points=[]
    for y in range(size):
      for x in range(size):
        dx=(x+.5-size/2)/(size/2); dy=(y+.5-size/2)/(size/2)
        r=hypot(dx,dy)
        a=atan2(dy,dx)+pi/2
        i=int((a+half)//(2*half))%count
        angular=abs(atan2(sin(a-i*2*half),cos(a-i*2*half)))/half
        points.append((r,i,angular))
    for focus in range(-1,count):
      px=[]
      for r,i,angular in points:
        if r<.30 or r>=1 or angular>=.91:
            px.append((0,0,0,0));continue
        active=i==focus
        edge=r<.315 or r>.981 or angular>.884
        t=(r-.30)/.70
        if active:
            if edge: rgb=(202,184,129)
            else: rgb=(int(37+26*t),int(64+24*t),int(60+15*t))
        else:
            if edge: rgb=(76,96,96)
            else: rgb=(int(22+8*t),int(32+10*t),int(37+11*t))
        px.append((*rgb,248 if active or edge else 240))
      im=Image.new('RGBA',(size,size))
      im.putdata(px)
      im.save(root/f'{count}_{focus+1}.png',optimize=True)
