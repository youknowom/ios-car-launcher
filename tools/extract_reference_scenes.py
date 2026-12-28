"""Extract the user-supplied reference scenery. Requires Pillow, NumPy and ffmpeg.
Usage: python tools/extract_reference_scenes.py VIDEO FFMPEG
"""
import subprocess
import sys
import tempfile
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

video, ffmpeg = sys.argv[1:3]
out = Path(__file__).resolve().parents[1] / "res" / "drawable-nodpi"
out.mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory() as tmp:
    subprocess.run([ffmpeg, "-loglevel", "error", "-i", video, "-vf", "fps=2",
                    str(Path(tmp) / "frame-%03d.png")], check=True)
    for name, number in [("morning", 3), ("evening", 10), ("night", 18)]:
        im = Image.open(Path(tmp) / f"frame-{number:03}.png").convert("RGB")
        # Preserve only the car and scenery, never the reference's text or controls.
        a = np.asarray(im, dtype=float)
        scene = np.zeros((246, 784, 3), dtype=np.uint8)
        scene[:, :363] = a[350:596, 132:495].astype(np.uint8)
        for y in range(246):
            start, end = a[350+y, 494], a[350+min(233, max(12, y)), 904]
            t = np.linspace(0, 1, 421)[:, None]
            scene[y, 363:] = np.clip(start * (1-t) + end * t, 0, 255)
        # Interpolate the road through the dash band before drawing moving markings.
        for y in range(198, 220):
            t = (y-197) / 23
            scene[y] = (scene[197].astype(float)*(1-t) + scene[220].astype(float)*t).astype("uint8")
        Image.fromarray(scene).save(out / f"reference_scene_{name}.png", optimize=True)
        for side, cx in [("front", 220), ("rear", 419)]:
            radius = 18
            wheel = im.crop((cx-radius, 517-radius, cx+radius, 517+radius)).convert("RGBA")
            yy, xx = np.mgrid[0:radius*2, 0:radius*2]
            distance = np.sqrt((xx+0.5-radius)**2 + (yy+0.5-radius)**2)
            alpha = np.clip((radius-distance)/1.5, 0, 1)*255
            wheel.putalpha(Image.fromarray(alpha.astype("uint8")))
            wheel.save(out / f"reference_wheel_{side}_{name}.png", optimize=True)
