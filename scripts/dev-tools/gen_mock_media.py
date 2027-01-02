#!/usr/bin/env python3
"""Generate colorful test JPEGs for the mock AirSlice server."""
from PIL import Image, ImageDraw
import os

OUT = os.path.join(os.path.dirname(__file__), "mock_media")
os.makedirs(OUT, exist_ok=True)

colors = [(52, 120, 246), (230, 78, 65), (46, 170, 96), (250, 180, 40),
          (140, 80, 220), (30, 190, 200)]
for i, c in enumerate(colors):
    img = Image.new("RGB", (640, 420), c)
    d = ImageDraw.Draw(img)
    for r in range(40, 300, 40):
        d.ellipse([320 - r, 210 - r, 320 + r, 210 + r],
                  outline=(255, 255, 255), width=4)
    d.rectangle([0, 380, 640, 420], fill=tuple(max(x - 40, 0) for x in c))
    d.text((16, 388), f"MOCK MEDIA {i}", fill=(255, 255, 255))
    img.save(f"{OUT}/img_{i}.jpg", "JPEG", quality=80)
    # A "full view" variant (bigger)
    big = img.resize((1280, 840))
    big.save(f"{OUT}/full_{i}.jpg", "JPEG", quality=80)

print("generated:", sorted(os.listdir(OUT)))
