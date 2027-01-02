#!/usr/bin/env python3
"""Faithful Python mirror of BrandedQrRasterizer.kt (same constants, same math,
same paint order) plus the real uploaded AirSlice master icon as the embedded
logo. Renders the branded QR, decodes it with zxing-cpp/pyzbar, and saves a
preview PNG so the design can be eyeballed before the Kotlin lands.

This is a DESIGN + SCANNABILITY preview only — the shipped implementation is
the Kotlin rasterizer, which unit tests cover via decode round-trip.
"""
import math
import sys
import os
from PIL import Image



# ---------------------------------------------------------------- style ----
BACKGROUND = 0xFFFFFFFF
BODY_INK = 0xFF141A2A
EYE_INK = 0xFF2563EB
QUIET = 4
CARD_F = 0.20
LOGO_F = 0.15
CARD_R = 0.30
MODULE_R = 0.46


def encode(payload):
    """Encode with the same settings as the app's QrMatrixEncoder: ECC H,
    raw symbol grid with NO quiet zone (the renderer draws its own 4-module
    margin). add_quiet_zones=False mirrors zxing's MARGIN=0."""
    import zxingcpp
    b = zxingcpp.create_barcode(payload, zxingcpp.BarcodeFormat.QRCode, ec_level='H')
    img = b.to_image(scale=1, add_quiet_zones=False)
    w = img.shape[1]
    pil = Image.frombytes("L", (img.shape[1], img.shape[0]), bytes(img))
    px = pil.load()
    return w, [[px[x, y] < 128 for x in range(w)] for y in range(w)]


def inside_round_rect(px, py, l, t, r, b, rtl, rtr, rbr, rbl):
    if px < l or px > r or py < t or py > b:
        return False
    if rtl > 0 and px < l + rtl and py < t + rtl:
        return dist2(px, py, l + rtl, t + rtl) <= rtl * rtl
    if rtr > 0 and px > r - rtr and py < t + rtr:
        return dist2(px, py, r - rtr, t + rtr) <= rtr * rtr
    if rbr > 0 and px > r - rbr and py > b - rbr:
        return dist2(px, py, r - rbr, b - rbr) <= rbr * rbr
    if rbl > 0 and px < l + rbl and py > b - rbl:
        return dist2(px, py, l + rbl, b - rbl) <= rbl * rbl
    return True


def dist2(ax, ay, bx, by):
    return (ax - bx) ** 2 + (ay - by) ** 2


def paint(buf, w, x0f, y0f, x1f, y1f, color, inside):
    h = len(buf) // w
    px0 = max(0, int(x0f) - 1)
    py0 = max(0, int(y0f) - 1)
    px1 = min(w, int(x1f) + 1)
    py1 = min(h, int(y1f) + 1)
    cr = (color >> 16) & 0xFF
    cg = (color >> 8) & 0xFF
    cb = color & 0xFF
    for py in range(py0, py1):
        for px in range(px0, px1):
            hit = 0
            for sy in range(3):
                sy_ = py + (sy + 0.5) / 3.0 - 0.5
                for sx in range(3):
                    sx_ = px + (sx + 0.5) / 3.0 - 0.5
                    if inside(sx_, sy_):
                        hit += 1
            if hit == 0:
                continue
            cov = hit / 9.0
            idx = py * w + px
            dr, dg, db = buf[idx]
            buf[idx] = (int(cr * cov + dr * (1 - cov)),
                        int(cg * cov + dg * (1 - cov)),
                        int(cb * cov + db * (1 - cov)))


def draw_logo(buf, w, logo_img, x0, y0, side):
    """Bilinear, alpha-premultiplied composite (same math as the Kotlin)."""
    lw, lh = logo_img.size
    la = logo_img.load()
    h = len(buf) // w
    px0 = max(0, int(x0))
    py0 = max(0, int(y0))
    px1 = min(w, int(x0 + side) + 1)
    py1 = min(h, int(y0 + side) + 1)
    sx_ = (lw - 1) / (side - 1)
    sy_ = (lh - 1) / (side - 1)
    for py in range(py0, py1):
        for px in range(px0, px1):
            fx = (px - x0) * sx_
            fy = (py - y0) * sy_
            if fx < 0 or fy < 0 or fx > lw - 1 or fy > lh - 1:
                continue
            xi = min(int(fx), lw - 2)
            yi = min(int(fy), lh - 2)
            tx, ty = fx - xi, fy - yi
            # premultiplied bilinear over alpha
            acc = [0.0, 0.0, 0.0, 0.0]
            for (cx, cy, ww) in ((xi, yi, (1 - tx) * (1 - ty)),
                                 (xi + 1, yi, tx * (1 - ty)),
                                 (xi, yi + 1, (1 - tx) * ty),
                                 (xi + 1, yi + 1, tx * ty)):
                r, g, b, a = la[cx, cy]
                a = a / 255.0
                acc[0] += r * a * ww
                acc[1] += g * a * ww
                acc[2] += b * a * ww
                acc[3] += a * ww
            if acc[3] <= 0:
                continue
            alpha = acc[3]
            r = acc[0] / alpha
            g = acc[1] / alpha
            b = acc[2] / alpha
            idx = py * w + px
            dr, dg, db = buf[idx]
            inv = 1 - alpha
            buf[idx] = (min(255, int(r * alpha + dr * inv)),
                        min(255, int(g * alpha + dg * inv)),
                        min(255, int(b * alpha + db * inv)))


def rasterize(matrix, size_px, logo=None):
    m = len(matrix)
    total = m + QUIET * 2
    cell = size_px / total
    pad = QUIET * cell
    buf = [(255, 255, 255)] * (size_px * size_px)

    radius = MODULE_R * cell
    origins = [(0, 0), (m - 7, 0), (0, m - 7)]

    def in_finder(x, y):
        return any(fx - 1 <= x <= fx + 7 and fy - 1 <= y <= fy + 7 for fx, fy in origins)

    for y in range(m):
        for x in range(m):
            if not matrix[y][x] or in_finder(x, y):
                continue
            l = x > 0 and matrix[y][x - 1]
            r = x < m - 1 and matrix[y][x + 1]
            u = y > 0 and matrix[y - 1][x]
            d = y < m - 1 and matrix[y + 1][x]
            x0 = pad + x * cell
            y0 = pad + y * cell
            rtl = radius if (not u and not l) else 0.0
            rtr = radius if (not u and not r) else 0.0
            rbr = radius if (not d and not r) else 0.0
            rbl = radius if (not d and not l) else 0.0
            paint(buf, size_px, x0, y0, x0 + cell, y0 + cell, BODY_INK,
                  lambda px, py, x0=x0, y0=y0, rtl=rtl, rtr=rtr, rbr=rbr, rbl=rbl:
                  inside_round_rect(px, py, x0, y0, x0 + cell, y0 + cell, rtl, rtr, rbr, rbl))

    for fx, fy in origins:
        bx0, by0 = pad + fx * cell, pad + fy * cell
        bx1, by1 = bx0 + 7 * cell, by0 + 7 * cell
        o_r, i_r = 2.2 * cell, 1.4 * cell
        paint(buf, size_px, bx0, by0, bx1, by1, EYE_INK,
              lambda px, py, bx0=bx0, by0=by0, bx1=bx1, by1=by1, o_r=o_r, i_r=i_r:
              inside_round_rect(px, py, bx0, by0, bx1, by1, o_r, o_r, o_r, o_r) and
              not inside_round_rect(px, py, bx0 + cell, by0 + cell, bx1 - cell, by1 - cell, i_r, i_r, i_r, i_r))
        p0x, p0y = bx0 + 2.1 * cell, by0 + 2.1 * cell
        p1x, p1y = bx1 - 2.1 * cell, by1 - 2.1 * cell
        p_r = 1.25 * cell
        paint(buf, size_px, p0x, p0y, p1x, p1y, EYE_INK,
              lambda px, py, p0x=p0x, p0y=p0y, p1x=p1x, p1y=p1y, p_r=p_r:
              inside_round_rect(px, py, p0x, p0y, p1x, p1y, p_r, p_r, p_r, p_r))

    centre = pad + m * cell / 2.0
    card = CARD_F * size_px
    card_r = CARD_R * card
    cx0 = centre - card / 2.0
    cy0 = cx0
    paint(buf, size_px, cx0, cy0, cx0 + card, cy0 + card, BACKGROUND,
          lambda px, py, cx0=cx0, cy0=cy0, card=card, card_r=card_r:
          inside_round_rect(px, py, cx0, cy0, cx0 + card, cy0 + card, card_r, card_r, card_r, card_r))

    if logo is not None:
        logo_side = LOGO_F * size_px
        inset = (card - logo_side) / 2.0
        draw_logo(buf, size_px, logo, cx0 + inset, cy0 + inset, logo_side)
    return buf


# ------------------------------------------------------------- app icon ----
def extract_glyph():
    """Blue glyph from the white-bg master -> transparent RGBA square."""
    master = Image.open(os.path.join(os.path.dirname(__file__), "assets", "master_icon_strip.png")).convert("RGB")
    w, h = master.size
    px = master.load()
    minx, miny, maxx, maxy = w, h, 0, 0
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            if not (r > 235 and g > 235 and b > 235):
                minx, miny = min(minx, x), min(miny, y)
                maxx, maxy = max(maxx, x), max(maxy, y)
    pad = 8
    minx, miny = max(0, minx - pad), max(0, miny - pad)
    maxx, maxy = min(w - 1, maxx + pad), min(h - 1, maxy + pad)
    gw, gh = maxx - minx + 1, maxy - miny + 1
    side = max(gw, gh)
    out = Image.new("RGBA", (side, side), (0, 0, 0, 0))
    op = out.load()
    for y in range(gh):
        for x in range(gw):
            r, g, b = px[minx + x, miny + y]
            # alpha from the red channel (glyph is pure blue, bg is white)
            a = 255 - r
            if a <= 0:
                continue
            a = min(255, a)
            # un-blend the blue from the white background
            af = a / 255.0
            g_u = 255 - (255 - g) / af if af > 0.02 else g
            b_u = 255 - (255 - b) / af if af > 0.02 else b
            op[x + (side - gw) // 2, y + (side - gh) // 2] = (
                0, max(0, min(255, int(g_u))), max(0, min(255, int(b_u))), a)
    return out


def render_qr(payload, size, logo=None):
    m, matrix = encode(payload)
    buf = rasterize(matrix, size, logo)
    img = Image.new("RGB", (size, size))
    img.putdata(buf)
    return img


def decode(img):
    import zxingcpp
    results = zxingcpp.read_barcodes(img)
    return results[0].text if results else None


def main():
    glyph = extract_glyph()
    glyph_big = glyph.resize((512, 512), Image.LANCZOS)

    payloads = [
        "http://192.168.1.10:8080",
        "http://192.168.43.1:8080?token=e3b0c44298fc1c149afbf4c8996fb924",
        "http://10.10.10.5:9091?token=5f8a9b2c1d3e4f5061728394a5b6c7d8",
        "http://192.168.42.129:8080?token=8f14e45fceea167a5a36dedd4bea2543",
        "http://192.168.49.1:8080?token=0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    ]
    ok = True
    for p in payloads:
        img = render_qr(p, 1024, glyph_big)
        got = decode(img)
        status = "OK " if got == p else "FAIL"
        if got != p:
            ok = False
            print(f"{status}  {p!r}  ->  {got!r}")
        else:
            print(f"{status}  {p[:60]}")
    # worst case: opaque square logo
    opaque = Image.new("RGBA", (512, 512), (59, 130, 246, 255))
    for p in payloads:
        img = render_qr(p, 1024, opaque)
        got = decode(img)
        if got != p:
            ok = False
            print(f"FAIL(opaque)  {p!r} -> {got!r}")
    print("opaque-square logos:", "all decodable" if ok else "FAILURES ABOVE")

    # previews for visual inspection
    hero = render_qr(payloads[1], 1024, glyph_big)
    hero.save("/home/z/my-project/download/branded_qr_preview.png")
    small = render_qr(payloads[1], 512, glyph.resize((256, 256), Image.LANCZOS))
    canvas = Image.new("RGB", (1024 + 24 + 512 + 24 + 512, 1024), (238, 240, 245))
    canvas.paste(hero, (12, 12))
    canvas.paste(small, (1024 + 24, 12))
    logoless = render_qr(payloads[1], 512)
    canvas.paste(logoless, (1024 + 24 + 512 + 36, 12))
    canvas.save("/home/z/my-project/download/branded_qr_sizes.png")
    print("previews saved")
    sys.exit(0 if ok else 1)


if __name__ == "__main__":
    main()
