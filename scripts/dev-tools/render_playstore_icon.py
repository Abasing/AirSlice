#!/usr/bin/env python3
"""Render the AirSlice Play Store listing icon (512x512) with the same clean
broadcast glyph as the in-app launcher vector: white background, #3B82F6
stroke geometry, round caps — Apple-style, no glossy emoji art.

Arc geometry (matches res/drawable/ic_launcher_final_foreground_vector.xml):
every arc is centered on the glyph center; the right arcs span -45deg..+45deg
(PIL angle convention, clockwise, 0 = 3 o'clock) and the left arcs span
135deg..225deg. Endpoint caps are drawn as filled circles for round caps."""
from PIL import Image, ImageDraw

S = 512
scale = S / 108.0
cx = cy = S / 2

BLUE = (59, 130, 246, 255)     # #3B82F6
WHITE = (255, 255, 255, 255)

img = Image.new('RGBA', (S, S), WHITE)
d = ImageDraw.Draw(img)

stroke = 4.9 * scale            # 4.9dp stroke in the 108 viewport
dot_r = 5.6 * scale             # center dot radius


def glyph(draw):
    # Center dot
    draw.ellipse([cx - dot_r, cy - dot_r, cx + dot_r, cy + dot_r], fill=BLUE)
    for radius_dp in (16.8, 28.0):
        R = radius_dp * scale
        off = R * 0.70710678   # endpoint offset = R * cos(45deg)
        w = int(round(stroke))
        box = [cx - R, cy - R, cx + R, cy + R]
        # Right arc: -45 -> +45 through 0 (rightmost point)
        draw.arc(box, start=-45, end=45, fill=BLUE, width=w)
        # Left arc: 135 -> 225 through 180 (leftmost point)
        draw.arc(box, start=135, end=225, fill=BLUE, width=w)
        # Round caps at the four endpoints
        for sx in (-1, 1):
            for sy in (-1, 1):
                ex, ey = cx + sx * off, cy + sy * off
                draw.ellipse([ex - w / 2, ey - w / 2, ex + w / 2, ey + w / 2], fill=BLUE)


glyph(d)
img.convert('RGB').save('/home/z/my-project/AirSlice/app/src/main/ic_launcher_final-playstore.png', 'PNG')
print('wrote /home/z/my-project/AirSlice/app/src/main/ic_launcher_final-playstore.png')

# Adaptive-icon preview: white circle mask over the glyph, like a launcher mask
prev = Image.new('RGBA', (S, S), (238, 240, 244, 255))
icon = Image.new('RGBA', (S, S), WHITE)
glyph(ImageDraw.Draw(icon))
mask = Image.new('L', (S, S), 0)
ImageDraw.Draw(mask).ellipse([56, 56, S - 56, S - 56], fill=255)
prev.paste(icon, (0, 0), mask)
prev.convert('RGB').save('/home/z/my-project/download/launcher_icon_preview_circle.png', 'PNG')
print('wrote /home/z/my-project/download/launcher_icon_preview_circle.png')
