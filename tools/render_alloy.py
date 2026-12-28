"""Render a diamond-cut five-loop alloy and rubber tyre for the launcher.

The face follows the i20 Active wheel proportions. Requires NumPy and Pillow.
"""
from pathlib import Path
import numpy as np
from PIL import Image

OUT = Path(__file__).resolve().parents[1] / "res" / "drawable-nodpi"
N = 512
y, x = np.mgrid[0:N, 0:N].astype(float)
x = (x + .5 - N/2) / (N/2)
y = (y + .5 - N/2) / (N/2)
r = np.hypot(x, y)
a = np.arctan2(y, x)

def smooth(lo, hi, v):
    t = np.clip((v-lo)/(hi-lo), 0, 1)
    return t*t*(3-2*t)

def line_dist(px, py, ax, ay, bx, by):
    t = np.clip(((px-ax)*(bx-ax)+(py-ay)*(by-ay))/((bx-ax)**2+(by-ay)**2),0,1)
    return np.hypot(px-ax-t*(bx-ax), py-ay-t*(by-ay))

# The five broad, slotted spokes join a machined outer lip.
u = r/.735
delta = (a + np.pi/2 + np.pi/5) % (2*np.pi/5) - np.pi/5
radial = u*np.cos(delta)
tangent = u*np.sin(delta)
width = .125 + .110*smooth(.28,.83,radial)
spoke = np.minimum.reduce([width-np.abs(tangent), radial-.20, .97-radial])
slot = np.hypot(tangent, np.maximum.reduce([.52-radial, radial-.79, np.zeros_like(r)]))-.065
spoke = np.minimum(spoke, slot)
face = np.maximum.reduce([.34-u, spoke, .047-np.abs(u-.935)])
bevel = smooth(0,.055,face)
camber = (1-np.clip(np.abs(tangent)/np.maximum(width,.01),0,1)**2)
height = .045*bevel + .025*bevel*np.maximum(0,1-u)
height += .028*bevel*camber*smooth(.34,.50,u)*(1-smooth(.84,.97,u))
dy, dx = np.gradient(height, 2/N, 2/N)
normal = np.stack((-dx,-dy,np.ones_like(r)),axis=-1)
normal /= np.linalg.norm(normal,axis=-1)[...,None]
nx, ny, nz = normal.transpose(2,0,1)
light = np.clip(-.40*nx-.53*ny+.75*nz,0,1)
spec = np.clip(-.26*nx-.35*ny+.90*nz,0,1)**24
reflection = .5+.5*np.sin(2.8*nx-3.6*ny+.7*x)
metal = 63 + 88*light + 46*spec + 29*reflection
metal += 10*np.cos(4*a+1.1)*bevel
rgb = np.stack((metal*.98,metal*1.01,metal*1.04),axis=-1)

# Recessed barrel and finely machined brake rotor.
rotor = 37 + 3*np.cos(85*u) + 8*np.cos(3*a)
rotor *= .65 + .35*np.clip(1-u,0,1)
back = np.stack((rotor*.92,rotor*.98,rotor*1.05),axis=-1)
mix = smooth(-.009,.009,face)[...,None]
rgb = back*(1-mix)+rgb*mix
lip = (u>.905)&(u<.995)
lipshade = 112 + 50*np.cos(a+2.1)+25*np.cos(3*a-.5)
lipshade += 35*np.exp(-((u-.966)/.011)**2)
rgb[lip] = np.stack((lipshade*.98,lipshade*1.01,lipshade*1.04),axis=-1)[lip]

# Four recessed lug nuts and a small polished centre cap.
for k in range(4):
    ang = k*np.pi/2 - np.pi/2
    bx, by = .225*np.cos(ang), .225*np.sin(ang)
    d = np.hypot(x/.735-bx,y/.735-by)
    hole = d < .052
    shade = 32 + 105*smooth(.038,.050,d) + 28*np.clip((bx-x/.735)*14,0,1)
    rgb[hole] = np.stack((shade*.95,shade,shade*1.04),axis=-1)[hole]
cap = u < .135
cs = 42 + 55*(1-u/.135) + 45*np.exp(-((u-.122)/.008)**2)
rgb[cap] = np.stack((cs*.96,cs,cs*1.05),axis=-1)[cap]
# A small slanted centre emblem.
px, py = x/.735, y/.735
emblem = (np.abs(np.hypot(px/.086,py/.055)-1)<.12)
emblem |= (line_dist(px,py,-.050,.035,-.021,-.035)<.008)
emblem |= (line_dist(px,py,.018,.035,.048,-.035)<.008)
emblem |= (line_dist(px,py,-.030,.002,.028,-.010)<.008)
rgb[emblem & cap] = (185,190,194)

# Rubber has a rounded shoulder, embossed sidewall rings and fine tread cuts.
rubber = 20 + 13*np.exp(-((r-.84)/.085)**2) + 9*np.cos(a+2.2)
rubber += 5*np.exp(-((r-.79)/.007)**2)+4*np.exp(-((r-.87)/.006)**2)
tread = smooth(.91,.97,r) * (np.cos(110*a+65*r)>.72)
rubber -= 6*tread
tyre = r > .735
rubber_rgb = np.stack((rubber*.93,rubber*.98,rubber*1.06),axis=-1)
rgb[tyre] = rubber_rgb[tyre]
base = Image.fromarray(np.clip(rgb,0,255).astype("uint8"))
alpha = np.clip((1-r)/.035,0,1)
base.putalpha(Image.fromarray((alpha*255).astype("uint8")))

for scene, tint in {"morning":(1.00,1.02,1.04),"evening":(1.04,.94,.88),"night":(.72,.75,.81)}.items():
    arr = np.asarray(base).copy()
    arr[:,:,:3] = np.clip(arr[:,:,:3].astype(float)*tint,0,255).astype("uint8")
    texture = Image.fromarray(arr)
    for side in ("front","rear"):
        oriented = texture if side == "front" else texture.rotate(17,Image.Resampling.BICUBIC)
        for speed in (0,20,40,80):
            spread = speed/3.6/1.95*360/180
            angles = np.linspace(-spread/2,spread/2,max(1,int(spread/2)+1)) if speed else [0]
            accum = np.zeros((N,N,4),dtype=float)
            for angle in angles:
                accum += np.asarray(oriented.rotate(float(angle),Image.Resampling.BICUBIC),dtype=float)
            result = Image.fromarray(np.clip(accum/len(angles),0,255).astype("uint8"))
            # Prefilter to near display resolution to avoid aliasing when rotating.
            result.resize((64,64),Image.Resampling.LANCZOS).save(
                OUT/f"wheel_motion_{side}_{scene}_{speed}.png",optimize=True)
