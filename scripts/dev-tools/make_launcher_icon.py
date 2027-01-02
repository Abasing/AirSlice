#!/usr/bin/env python3
"""Finetune the uploaded AirSlice artwork into a full Android launcher set.

- adaptive background: the artwork's blue gradient with the glyph/wave
  inpainted and smoothed, full-bleed 432x432 (the launcher mask crops it)
- adaptive foreground: white device glyph + cyan stream wave extracted with a
  SINGLE shared transform so they stay perfectly aligned, centered in the
  adaptive safe zone, on transparency
- adaptive monochrome: single-channel silhouette for themed icons
- legacy ic_launcher_final / ic_launcher_final_round at every density
- in-app ic_app_logo.webp refreshed from the same artwork
"""
import numpy as np
import cv2
from PIL import Image, ImageDraw
import os

SRC = os.path.join(os.path.dirname(__file__), "assets", "launcher_master.png")
RES = "/home/z/my-project/AirSlice/app/src/main/res"

art = Image.open(SRC).convert("RGB")
arr = np.asarray(art).astype(np.float32)
h, w, _ = arr.shape

# ---------------------------------------------------------------- masks ----
r, g, b = arr[:, :, 0], arr[:, :, 1], arr[:, :, 2]
minc = np.minimum(np.minimum(r, g), b)
maxc = np.maximum(np.maximum(r, g), b)

# White glyph (device outlines + play button): bright and low saturation.
# Solid core with a thin anti-aliased skirt so the strokes stay crisp.
white_alpha = np.clip((minc - 132.0) / 46.0, 0.0, 1.0)
white_alpha[(maxc - minc) > 90.0] *= 0.2  # strongly colored px are not glyph

# Wave seed: bright cyan ridges that are far from white
wave_seed = (b > 160) & (b - r > 80) & (g > 80) & (white_alpha < 0.3)
wave_seed_u8 = (wave_seed.astype(np.uint8) * 255)
wave_seed_u8 = cv2.dilate(wave_seed_u8, np.ones((5, 5), np.uint8), iterations=2) > 0

# ---------------------------------------------------------------- inpaint --
fill_mask = ((white_alpha > 0.15) | wave_seed).astype(np.uint8) * 255
fill_mask = cv2.dilate(fill_mask, np.ones((9, 9), np.uint8), iterations=2)
inp = cv2.inpaint(arr.astype(np.uint8), fill_mask, 11, cv2.INPAINT_TELEA)
# heavy smoothing: the background layer is a soft glossy gradient, so all
# inpaint ghosting washes out while the diagonal sheen survives
bg_smooth = cv2.GaussianBlur(inp.astype(np.float32), (0, 0), 14.0)

# ------------------------------------------------------- adaptive layers ---
AD = 432  # 108dp @ xxxhdpi

# The white glyph (devices + play button) is extracted from the artwork; the
# stream wave is REDRAWN as a clean luminous ribbon — automatic extraction
# cannot separate it from the background sheen, and a hand-fitted curve reads
# crisper at launcher sizes anyway.
ys, xs = np.where(white_alpha > 0.06)
x0, x1, y0, y1 = xs.min(), xs.max() + 1, ys.min(), ys.max() + 1
glyph = white_alpha[y0:y1, x0:x1]
gh, gw = glyph.shape
print("glyph box:", gw, "x", gh)

TARGET = 300  # px on the 432 canvas (75dp) — inside every mainstream mask
scale = min(TARGET / gw, TARGET / gh)
nw, nh = max(1, int(round(gw * scale))), max(1, int(round(gh * scale)))
ox = (AD - nw) // 2
oy = (AD - nh) // 2

glyph_a = cv2.resize(glyph, (nw, nh), interpolation=cv2.INTER_AREA).clip(0, 1)

# ------------------------------------------------------------- wave --------
# Bezier ribbon in glyph-local coordinates (0..1 across the glyph box),
# flowing from inside the phone screen up over the play button and out to
# the monitor edge — mirroring the uploaded artwork.
P0 = (0.26, 0.60)
P1 = (0.50, 0.24)
P2 = (0.70, 0.82)
P3 = (1.00, 0.48)


def bezier(t):
    mt = 1 - t
    x = mt**3 * P0[0] + 3 * mt**2 * t * P1[0] + 3 * mt * t**2 * P2[0] + t**3 * P3[0]
    y = mt**3 * P0[1] + 3 * mt**2 * t * P1[1] + 3 * mt * t**2 * P2[1] + t**3 * P3[1]
    return x, y


def bezier_tan(t):
    mt = 1 - t
    dx = 3 * mt**2 * (P1[0] - P0[0]) + 6 * mt * t * (P2[0] - P1[0]) + 3 * t**2 * (P3[0] - P2[0])
    dy = 3 * mt**2 * (P1[1] - P0[1]) + 6 * mt * t * (P2[1] - P1[1]) + 3 * t**2 * (P3[1] - P2[1])
    return dx, dy


WAVE_H = 0.20  # ribbon thickness relative to glyph height
core = np.zeros((nh, nw), np.float32)
glow = np.zeros((nh, nw), np.float32)
steps = 220
pts = []
for i in range(steps + 1):
    t = i / steps
    bx, by = bezier(t)
    dx, dy = bezier_tan(t)
    norm = max(1e-6, (dx**2 + dy**2) ** 0.5)
    nx, ny = -dy / norm, dx / norm
    # taper: slightly slimmer toward both ends
    taper = 0.55 + 0.45 * np.sin(np.pi * min(1.0, max(0.0, t)) ** 0.8)
    half = WAVE_H * 0.5 * taper * nh
    cx, cy = bx * nw, by * nh
    pts.append((cx, cy, nx, ny, half))
    for s in (-1, 1):
        ex = int(round(cx + s * nx * half))
        ey = int(round(cy + s * ny * half))
        cv2.line(
            core,
            (int(round(cx)), int(round(cy))),
            (ex, ey),
            1.0,
            1,
        )
# thicken via distance-ish blur stack: wide soft glow + tight core
glow = cv2.GaussianBlur(core, (0, 0), max(2.0, WAVE_H * nh * 0.28))
core = cv2.GaussianBlur(core, (0, 0), 1.1)
core = np.clip(core * 1.8, 0, 1)
wave_alpha_canvas = np.zeros((AD, AD), np.float32)
wave_alpha_canvas[oy:oy + nh, ox:ox + nw] = np.clip(core + glow * 0.55, 0, 1)

wave_rgb = np.zeros((AD, AD, 3), np.float32)
# luminous cyan ribbon with a vertical crest gradient: pale highlight on top
# edge, deep electric blue toward the bottom edge
top_cyan = np.array([150.0, 224.0, 255.0])
mid_cyan = np.array([64.0, 180.0, 255.0])
low_blue = np.array([18.0, 120.0, 244.0])
for yy in range(AD):
    t = yy / max(1, AD - 1)
    if t < 0.5:
        c = top_cyan + (mid_cyan - top_cyan) * (t / 0.5)
    else:
        c = mid_cyan + (low_blue - mid_cyan) * ((t - 0.5) / 0.5)
    wave_rgb[yy, :, 0] = c[0]
    wave_rgb[yy, :, 1] = c[1]
    wave_rgb[yy, :, 2] = c[2]

wave_layer = np.zeros((AD, AD, 4), np.float32)
wave_layer[:, :, 0] = wave_rgb[:, :, 0]
wave_layer[:, :, 1] = wave_rgb[:, :, 1]
wave_layer[:, :, 2] = wave_rgb[:, :, 2]
wave_layer[:, :, 3] = wave_alpha_canvas * 255.0

# White glyph alpha placed on the full canvas
glyph_canvas = np.zeros((AD, AD), np.float32)
glyph_canvas[oy:oy + nh, ox:ox + nw] = glyph_a

# Foreground = cyan ribbon UNDER the white glyph
fg = np.zeros((AD, AD, 4), np.float32)
fg[:, :, :3] = wave_layer[:, :, :3] * (wave_layer[:, :, 3:4] / 255.0)
fg[:, :, 3:4] = wave_layer[:, :, 3:4]
ga = glyph_canvas[..., None]  # 0..1
fg[:, :, :3] = 255.0 * ga + fg[:, :, :3] * (1 - ga)
fg[:, :, 3] = np.maximum(fg[:, :, 3], glyph_canvas * 255.0)
fg = fg.clip(0, 255).astype(np.uint8)

# Monochrome silhouette (themed icons): glyph + wave as one white shape
mono = np.zeros((AD, AD, 4), np.uint8)
mono[:, :, 0] = 255
mono[:, :, 1] = 255
mono[:, :, 2] = 255
mono[:, :, 3] = (np.maximum(glyph_canvas, wave_alpha_canvas).clip(0, 1) * 255).astype(np.uint8)

# Background: synthetic glossy gradient reconstructed from the artwork's
# sampled corners — vivid blue at top-left and bottom-right, deep navy at the
# other two corners — plus a soft diagonal sheen and gentle edge vignette.
TL = np.array([0.0, 88.0, 242.0])
TR = np.array([0.0, 30.0, 151.0])
BL = np.array([0.0, 28.0, 151.0])
BR = np.array([0.0, 134.0, 253.0])

xs_c, ys_c = np.meshgrid(np.linspace(0, 1, AD), np.linspace(0, 1, AD))
tx = xs_c  # 0 at left, 1 at right
ty = ys_c
bg = (
    TL[None, None, :] * (1 - tx)[..., None] * (1 - ty)[..., None]
    + TR[None, None, :] * tx[..., None] * (1 - ty)[..., None]
    + BL[None, None, :] * (1 - tx)[..., None] * ty[..., None]
    + BR[None, None, :] * tx[..., None] * ty[..., None]
)

# glossy diagonal sheen band (soft white sweep like the artwork's glass)
sheen_pos = (xs_c + ys_c) / 2.0
sheen = np.clip(1.0 - np.abs(sheen_pos - 0.42) / 0.30, 0, 1) ** 2.2
sheen_alpha = (sheen * 0.16)
bg = bg * (1 - sheen_alpha[..., None]) + 255.0 * sheen_alpha[..., None]

# subtle vignette so the masked edge keeps depth
edge = np.sqrt((xs_c - 0.5) ** 2 + (ys_c - 0.5) ** 2) / 0.707
vign = 1.0 - 0.18 * np.clip((edge - 0.55) / 0.45, 0, 1)
bg *= vign[..., None]

bg_img = Image.fromarray(bg.clip(0, 255).astype(np.uint8))

os.makedirs(f"{RES}/drawable-nodpi", exist_ok=True)
Image.fromarray(fg).save(f"{RES}/drawable-nodpi/ic_launcher_final_fg.png")
Image.fromarray(mono).save(f"{RES}/drawable-nodpi/ic_launcher_final_mono.png")
bg_img.save(f"{RES}/drawable-nodpi/ic_launcher_final_bg.png")

# ------------------------------------------------------- legacy mipmaps ----
# content bbox of the blue square inside the black frame
ys2, xs2 = np.where(minc > 30)
bx0, bx1, by0, by1 = xs2.min(), xs2.max() + 1, ys2.min(), ys2.max() + 1
sq = art.crop((bx0, by0, bx1, by1))
side = max(sq.size)
canvas = Image.new("RGB", (side, side), (0, 0, 0))
canvas.paste(sq, ((side - sq.size[0]) // 2, (side - sq.size[1]) // 2))
master = canvas.resize((512, 512), Image.LANCZOS).convert("RGBA")

RADIUS = int(512 * 0.215)


def rounded_mask(size, radius):
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=255)
    return m


def circle_mask(size):
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    d.ellipse([0, 0, size - 1, size - 1], fill=255)
    return m


rounded_master = master.copy()
rounded_master.putalpha(rounded_mask(512, RADIUS))
round_master = master.copy()
round_master.putalpha(circle_mask(512))

DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
for dpi, size in DENSITIES.items():
    d = f"{RES}/mipmap-{dpi}"
    os.makedirs(d, exist_ok=True)
    for old in ["ic_launcher_final.webp", "ic_launcher_final_round.webp",
                "ic_launcher_final_foreground.webp", "ic_launcher_final_foreground_round.webp"]:
        p = os.path.join(d, old)
        if os.path.exists(p):
            os.remove(p)
    rounded_master.resize((size, size), Image.LANCZOS).save(f"{d}/ic_launcher_final.png")
    round_master.resize((size, size), Image.LANCZOS).save(f"{d}/ic_launcher_final_round.png")

# ------------------------------------------------- in-app logo (webp) ------
LOGO = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
for dpi, size in LOGO.items():
    rounded_master.resize((size, size), Image.LANCZOS).save(
        f"{RES}/drawable-{dpi}/ic_app_logo.webp", "WEBP", quality=92)

# ---------------------------------------------------------------- preview --
prev = Image.new("RGB", (AD * 2 + 60, AD + 40), (24, 24, 28))
comp_fg = Image.fromarray(fg)
for idx, mask_kind in enumerate(["circle", "squircle"]):
    canvas_p = Image.new("RGBA", (AD, AD), (0, 0, 0, 0))
    canvas_p.paste(bg_img.resize((AD, AD)), (0, 0))
    canvas_p.alpha_composite(comp_fg)
    m = Image.new("L", (AD, AD), 0)
    dm = ImageDraw.Draw(m)
    if mask_kind == "circle":
        dm.ellipse([24, 24, AD - 24, AD - 24], fill=255)
    else:
        dm.rounded_rectangle([12, 12, AD - 12, AD - 12], radius=int(AD * 0.27), fill=255)
    out = Image.new("RGBA", (AD, AD), (24, 24, 28, 255))
    out.paste(canvas_p, (0, 0), m)
    prev.paste(out.convert("RGB"), (20 + idx * (AD + 20), 20))
# small-size sanity strip (48/96/192 like launcher grid)
strip = Image.new("RGB", (3 * 200 + 40, 200), (24, 24, 28))
for i, s in enumerate([48, 96, 192]):
    tile = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    tile.paste(bg_img.resize((s, s)), (0, 0))
    tile.alpha_composite(comp_fg.resize((s, s), Image.LANCZOS))
    mm = Image.new("L", (s, s), 0)
    dmm = ImageDraw.Draw(mm)
    dmm.rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.24), fill=255)
    t2 = Image.new("RGBA", (s, s), (24, 24, 28, 255))
    t2.paste(tile, (0, 0), mm)
    strip.paste(t2.convert("RGB"), (20 + i * 200, 4))
full = Image.new("RGB", (prev.width, prev.height + strip.height), (24, 24, 28))
full.paste(prev, (0, 0))
full.paste(strip, (0, prev.height))
full.save("/home/z/my-project/scripts/icon_preview.png")
print("icon set written; wave fg union scaled", nw, "x", nh, "at", ox, oy)
