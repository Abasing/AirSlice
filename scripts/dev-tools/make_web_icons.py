#!/usr/bin/env python3
"""Generate web identity assets from the AirSlice master icon:
- favicon.png (64px, white rounded tile + glyph)
- apple-touch-icon.png (180px)
- icon-192.png / icon-512.png (maskable-friendly white tile)
And print an SVG path trace of the glyph for the header brand-mark.
"""
import os
from PIL import Image, ImageDraw
import numpy as np
from skimage import measure

MASTER = os.path.join(os.path.dirname(__file__), "assets", "web_icons_master.png")
OUT = "/home/z/my-project/AirSlice/app/src/main/assets/web"

img = Image.open(MASTER).convert("RGBA")
W, H = img.size
print("master:", img.size)

# The bare glyph is the leftmost mark; use it as the source silhouette.
# Find the three icon instances by scanning blue pixels' column bands.
a = np.array(img)
blue = (a[:, :, 2] > 140) & (a[:, :, 0] < 120) & (a[:, :, 1] < 140)
cols = blue.any(axis=0)
# find contiguous column runs
runs = []
start = None
for x, v in enumerate(cols):
    if v and start is None:
        start = x
    elif not v and start is not None:
        runs.append((start, x)); start = None
if start is not None:
    runs.append((start, len(cols)))
print("glyph column runs:", runs)

# leftmost run = bare glyph
x0, x1 = runs[0]
band = blue[:, x0:x1]
rows = band.any(axis=1)
y0, y1 = np.argmax(rows), len(rows) - np.argmax(rows[::-1])
glyph = a[y0:y1, x0:x1]
print("bare glyph box:", (x0, y0, x1, y1), "size:", glyph.shape)

# Trace the glyph contours (upper triangle + lower bar) on the alpha of blue mask
mask = (glyph[:, :, 2] > 140) & (glyph[:, :, 0] < 120) & (glyph[:, :, 1] < 140)
contours = measure.find_contours(mask.astype(float), 0.5)
contours = sorted(contours, key=len, reverse=True)[:2]
print("contours found:", [len(c) for c in contours])

# Simplify each contour with Douglas-Peucker-ish: use measure.approximate_polygon
paths = []
gh, gw = mask.shape
for c in contours:
    approx = measure.approximate_polygon(c, tolerance=1.5)
    pts = [(x / gw, y / gh) for y, x in approx]  # normalized 0..1
    paths.append(pts)
    print("simplified pts:", len(pts))

# Build SVG path strings in a 64x64 viewBox with glyph inset 14..50 x 12..52
def norm_to_vb(pts):
    out = []
    for (fx, fy) in pts:
        X = 12 + fx * (52 - 12)
        Y = 10 + fy * (54 - 10)
        out.append((round(X, 1), round(Y, 1)))
    return out

d_strings = []
for pts in paths:
    vb = norm_to_vb(pts)
    d = "M" + " L".join(f"{x},{y}" for x, y in vb) + " Z"
    d_strings.append(d)
    print("PATH:", d)

# Compose favicon assets: white rounded tile + glyph
def make_tile(size, radius_ratio=0.24):
    tile = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(tile)
    r = int(size * radius_ratio)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=r, fill=(255, 255, 255, 255))
    # paste glyph (silhouette in brand blue) centered at 62% of tile
    g = Image.new("RGBA", (gw, gh), (0, 0, 0, 0))
    blue_arr = np.zeros((gh, gw, 4), dtype=np.uint8)
    blue_arr[:, :, 0] = 0x00
    blue_arr[:, :, 1] = 0x50
    blue_arr[:, :, 2] = 0xFC
    blue_arr[:, :, 3] = mask * 255
    g = Image.fromarray(blue_arr, "RGBA")
    target = int(size * 0.62)
    gw_scaled = int(gw * target / gh)
    g = g.resize((gw_scaled, target), Image.LANCZOS)
    tile.alpha_composite(g, ((size - gw_scaled) // 2, (size - target) // 2))
    return tile

make_tile(64).save(f"{OUT}/favicon.png")
make_tile(180).save(f"{OUT}/apple-touch-icon.png")
make_tile(192).save(f"{OUT}/icon-192.png")
print("saved favicon.png, apple-touch-icon.png, icon-192.png")
