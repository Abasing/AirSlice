#!/usr/bin/env python3
"""Generate the full AirSlice icon set from the uploaded master export
(file_0000000004a4820891f5bbe096ab0006.png): blue play glyph on white.

Outputs (paths relative to the AirSlice repo root):
  - drawable-nodpi/ic_launcher_final_{fg,bg,mono}.png   (adaptive icon, 432)
  - mipmap-*/ic_launcher_final.png / ic_launcher_final_round.png (+ legacy webp)
  - drawable-*/ic_app_logo.webp                          (white disc + glyph)
  - desktop/assets/app-128.png / app-512.png / app.ico
  - app/src/main/ic_launcher_final-playstore.png         (512, Play listing)
"""
from PIL import Image, ImageDraw
import os

REPO = "/home/z/my-project/AirSlice"
MASTER = os.path.join(os.path.dirname(__file__), "assets", "master_icon_strip.png")


def extract_glyph(master: Image.Image) -> Image.Image:
    """Blue glyph -> transparent RGBA, cropped tight with a 2% margin."""
    master = master.convert("RGB")
    w, h = master.size
    px = master.load()
    minx, miny, maxx, maxy = w, h, 0, 0
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            if not (r > 235 and g > 235 and b > 235):
                minx, miny = min(minx, x), min(miny, y)
                maxx, maxy = max(maxx, x), max(maxy, y)
    pad = int(0.02 * max(maxx - minx, maxy - miny))
    minx, miny = max(0, minx - pad), max(0, miny - pad)
    maxx, maxy = min(w - 1, maxx + pad), min(h - 1, maxy + pad)
    gw, gh = maxx - minx + 1, maxy - miny + 1
    side = max(gw, gh)
    out = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    op = out.load()
    # The master's "white" background is actually a faint blue-tinted
    # gradient (249..254), which would leave a translucent veil. Anything
    # below the cut is background; above it, alpha is rescaled to keep the
    # anti-aliased edge smooth.
    CUT = 24
    for y in range(gh):
        for x in range(gw):
            r, g, b = px[minx + x, miny + y]
            a = 255 - r
            if a <= CUT:
                continue
            a = int((a - CUT) * 255 / (255 - CUT))
            af = a / 255.0
            # un-blend the blue from the white background
            g_u = 255 - (255 - g) / af
            b_u = 255 - (255 - b) / af
            op[x + (side - gw) // 2, y + (side - gh) // 2] = (
                0, max(0, min(255, int(g_u))), max(0, min(255, int(b_u))), a)
    return out


def paste_center(base: Image.Image, art: Image.Image, fraction: float) -> Image.Image:
    side = int(base.size[0] * fraction)
    art = art.resize((side, side), Image.LANCZOS)
    off = ((base.size[0] - side) // 2, (base.size[1] - side) // 2)
    base.alpha_composite(art, off)
    return base


def rounded_square(size: int, radius_frac: float, color=(255, 255, 255, 255)) -> Image.Image:
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    r = int(size * radius_frac)
    d.rounded_rectangle([0, 0, size - 1, size - 1], radius=r, fill=color)
    return im


def circle(size: int, color=(255, 255, 255, 255)) -> Image.Image:
    im = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.ellipse([0, 0, size - 1, size - 1], fill=color)
    return im


def white_silhouette(glyph: Image.Image) -> Image.Image:
    out = Image.new("RGBA", glyph.size, (0, 0, 0, 0))
    px = glyph.load()
    op = out.load()
    for y in range(glyph.size[1]):
        for x in range(glyph.size[0]):
            a = px[x, y][3]
            if a > 0:
                op[x, y] = (255, 255, 255, a)
    return out


def main():
    glyph = extract_glyph(Image.open(MASTER))
    glyph.save("/home/z/my-project/download/airslice_glyph_transparent.png")
    mono = white_silhouette(glyph)

    densities = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}

    # --- adaptive icon layers (432, nodpi) --------------------------------
    fg = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    paste_center(fg, glyph, 0.52)
    fg.save(f"{REPO}/app/src/main/res/drawable-nodpi/ic_launcher_final_fg.png")

    Image.new("RGB", (432, 432), (255, 255, 255)).save(
        f"{REPO}/app/src/main/res/drawable-nodpi/ic_launcher_final_bg.png")

    mono_layer = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
    paste_center(mono_layer, mono, 0.52)
    mono_layer.save(f"{REPO}/app/src/main/res/drawable-nodpi/ic_launcher_final_mono.png")

    # --- legacy launcher PNGs + legacy webps ------------------------------
    for dpi, side in densities.items():
        # rounded-square legacy tile
        tile = rounded_square(side, 0.18)
        paste_center(tile, glyph, 0.70)
        tile.save(f"{REPO}/app/src/main/res/mipmap-{dpi}/ic_launcher_final.png")
        # round legacy tile
        rnd = circle(side)
        paste_center(rnd, glyph, 0.62)
        rnd.save(f"{REPO}/app/src/main/res/mipmap-{dpi}/ic_launcher_final_round.png")
        # legacy webps (unused by the manifest but kept coherent)
        tile.save(f"{REPO}/app/src/main/res/mipmap-{dpi}/ic_launcher.webp", "WEBP", lossless=True)
        rnd.save(f"{REPO}/app/src/main/res/mipmap-{dpi}/ic_launcher_round.webp", "WEBP", lossless=True)

    # --- in-app logo (white disc + glyph), per density --------------------
    logo_sizes = {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}
    for dpi, side in logo_sizes.items():
        disc = circle(side)
        paste_center(disc, glyph, 0.64)
        disc.save(f"{REPO}/app/src/main/res/drawable-{dpi}/ic_app_logo.webp", "WEBP", lossless=True)

    # --- Play Store listing icon ------------------------------------------
    ps = Image.new("RGBA", (512, 512), (255, 255, 255, 255))
    paste_center(ps, glyph, 0.62)
    ps.convert("RGB").save(f"{REPO}/app/src/main/ic_launcher_final-playstore.png")

    # --- desktop assets -----------------------------------------------------
    d512 = rounded_square(512, 0.18)
    paste_center(d512, glyph, 0.66)
    d512.save(f"{REPO}/desktop/assets/app-512.png")
    d128 = d512.resize((128, 128), Image.LANCZOS)
    d128.save(f"{REPO}/desktop/assets/app-128.png")
    d256 = rounded_square(256, 0.18)
    paste_center(d256, glyph, 0.66)
    d256.save(f"{REPO}/desktop/assets/app.ico", format="ICO",
              sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])

    print("icon set regenerated from master export")
    # montage for a quick visual check
    montage = Image.new("RGBA", (1050, 470), (238, 240, 245, 255))
    samples = [
        (fg.resize((300, 300), Image.LANCZOS), "adaptive fg"),
        (rounded_square(300, 0.18), "legacy square"),
        (circle(300), "round"),
    ]
    paste_center(samples[1][0], glyph, 0.70)
    paste_center(samples[2][0], glyph, 0.62)
    for i, (im, _) in enumerate(samples):
        montage.alpha_composite(im, (20 + i * 340, 85))
    disc = circle(300)
    paste_center(disc, glyph, 0.64)
    montage.alpha_composite(disc, (20 + 3 * 340, 85))
    montage.convert("RGB").save("/home/z/my-project/download/airslice_icon_preview.png")
    print("preview saved")


if __name__ == "__main__":
    main()
