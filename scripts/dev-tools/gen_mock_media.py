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

# The video fixture for /api/stream: a tiny real MP4 (h264 160x90 +
# two silent AAC tracks, 60 s long so the playback-resume memory can be
# exercised for real — saves need >= 5 s of playback and restores need a
# saved position > 20 s with duration > saved + 15). Black frames keep it
# at ~40 KB. Regenerated only if missing.
mp4 = os.path.join(OUT, "bunny.mp4")
if not os.path.exists(mp4):
    import subprocess
    subprocess.run([
        "ffmpeg", "-y",
        "-f", "lavfi", "-i", "color=c=black:size=160x90:rate=4:duration=60",
        "-f", "lavfi", "-i", "anullsrc=r=22050:cl=mono:duration=60",
        "-f", "lavfi", "-i", "anullsrc=r=22050:cl=mono:duration=60",
        "-map", "0:v", "-map", "1:a", "-map", "2:a",
        "-c:v", "libx264", "-preset", "ultrafast", "-profile:v", "baseline",
        "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "12k",
        "-movflags", "+faststart", mp4,
    ], check=True, capture_output=True)

print("generated:", sorted(os.listdir(OUT)))
