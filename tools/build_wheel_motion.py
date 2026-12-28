"""Build speed-dependent wheel exposure layers from the reference scene images.
Requires Pillow and NumPy. The artwork stays aligned with the source vehicle.
"""
from pathlib import Path
from PIL import Image
import numpy as np
import io
import urllib.request

root = Path(__file__).resolve().parents[1] / "res" / "drawable-nodpi"
source = Path("C:/Users/omdb2/AppData/Local/Temp/caros-wheel-review/wheel.jpg")
if source.exists():
    photo = Image.open(source).convert("RGB")
else:
    url = "https://etimg.etb2bimg.com/photo/watch-all-details-of-hyundai-i20-active/46597459.cms"
    request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    with urllib.request.urlopen(request, timeout=20) as response:
        photo = Image.open(io.BytesIO(response.read())).convert("RGB")
# Rectify the photographed diamond-cut face to a circle.
rim = photo.crop((152, 197, 785, 839)).resize((150, 150), Image.Resampling.LANCZOS)
scale = 4
radius = 20.5
size = int(radius * 2 * scale)
for scene in ("morning", "evening", "night"):
    im = Image.open(root / f"reference_scene_{scene}.png").convert("RGB")
    centers = {"morning": [(88,167.5),(286,167.5)],
               "evening": [(88,167),(286,166.5)],
               "night": [(88.5,167.5),(286.5,167.5)]}[scene]
    for side, (cx, cy) in zip(("front","rear"), centers):
        # Sample a larger area so all rotated exposures have valid pixels.
        crop = im.transform((208,208), Image.Transform.EXTENT,
            (cx-26,cy-26,cx+26,cy+26), Image.Resampling.BICUBIC)
        target = np.asarray(crop, dtype=float)
        yy, xx = np.mgrid[0:208,0:208]
        radius_grid = np.sqrt((xx+.5-104)**2+(yy+.5-104)**2)
        mean = target[radius_grid < 68].mean(axis=0)
        face = np.asarray(rim, dtype=float)
        gain = np.clip(mean / np.maximum(face.mean(axis=(0,1)),1), .55, 1.25)
        wheel = Image.fromarray(np.clip(face*gain,0,255).astype("uint8"))
        if side == "rear":
            wheel = wheel.rotate(17, Image.Resampling.BICUBIC)
        yy, xx = np.mgrid[0:150,0:150]
        radius_grid = np.sqrt((xx+.5-75)**2+(yy+.5-75)**2)
        mask = Image.fromarray((np.clip((75-radius_grid)/2,0,1)*255).astype("uint8"))
        crop.paste(wheel, (29,29), mask)
        yy,xx = np.mgrid[0:size,0:size]
        dist = np.sqrt((xx+.5-size/2)**2+(yy+.5-size/2)**2)/scale
        alpha = np.clip((radius-dist)/1.5,0,1)*255
        for speed in (0,20,40,80):
            # 1/180 s exposure, using 1.95 m tyre circumference.
            spread = speed/3.6/1.95*360/180
            angles = np.linspace(-spread/2,spread/2, max(1, int(spread/2)+1)) if speed else [0]
            acc = np.zeros((size,size,3),dtype=float)
            for angle in angles:
                rotated = crop.rotate(float(angle),Image.Resampling.BICUBIC)
                off=(208-size)//2
                acc += np.asarray(rotated.crop((off,off,off+size,off+size)),dtype=float)
            rgb = Image.fromarray(np.clip(acc/len(angles),0,255).astype("uint8")).convert("RGBA")
            rgb.putalpha(Image.fromarray(alpha.astype("uint8")))
            rgb.save(root / f"wheel_motion_{side}_{scene}_{speed}.png", optimize=True)
