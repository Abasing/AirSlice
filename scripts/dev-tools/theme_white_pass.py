#!/usr/bin/env python3
"""Second theme pass: flip Color.White/Black uses that must follow the theme.

Keeps true constants (QR card, text on accent buttons, video overlays,
segmented-control thumb) and flips everything painted on the canvas/cards.
Line numbers refer to the files as of the first theme pass.
"""
HOME = "app/src/main/java/com/anasdev/airslice/presentation/ui/screens/HomeScreen.kt"
GUEST = "app/src/main/java/com/anasdev/airslice/presentation/ui/screens/GuestActivity.kt"

# Global content replacements (HomeScreen) — safe because every occurrence flips.
home_replacements = [
    ("color = if (isServerRunning) Color.White else AppColors.TextSecondary,",
     "color = if (isServerRunning) AppColors.TextPrimary else AppColors.TextSecondary,"),
    ("Brush.verticalGradient(listOf(AppColors.Surface2, Color(0xFF161618)))",
     "Brush.verticalGradient(listOf(AppColors.Surface2, AppColors.DeepInk))"),
    (".border(1.dp, Color.White.copy(alpha = ringAlpha * 0.3f), CircleShape)",
     ".border(1.dp, AppColors.TextPrimary.copy(alpha = ringAlpha * 0.3f), CircleShape)"),
    ("color = Color.White\n", "color = AppColors.TextPrimary\n"),
    ("color = Color(0xFF121214),", "color = AppColors.DeepInk,"),
    ("tint = Color.White.copy(alpha = 0.85f)", "tint = AppColors.TextPrimary.copy(alpha = 0.85f)"),
    ("valueColor: Color = Color.White,", "valueColor: Color = AppColors.TextPrimary,"),
    ("color = Color.White,\n", "color = AppColors.TextPrimary,\n"),
    ("else Color.White.copy(alpha = 0.08f),", "else AppColors.TextPrimary.copy(alpha = 0.08f),"),
    ("color = if (selected) Color.White else AppColors.TextSecondary,",
     "color = if (selected) AppColors.TextPrimary else AppColors.TextSecondary,"),
    ("color = Color.White.copy(alpha = 0.09f),", "color = AppColors.TextPrimary.copy(alpha = 0.09f),"),
    ("tint = Color.White.copy(alpha = 0.6f)", "tint = AppColors.TextPrimary.copy(alpha = 0.6f)"),
    ("tint = Color.White.copy(alpha = 0.9f)", "tint = AppColors.TextPrimary.copy(alpha = 0.9f)"),
    ("AppColors.IosGreen else Color.White,", "AppColors.IosGreen else AppColors.TextPrimary,"),
    ("                Color.White\n", "                AppColors.TextPrimary\n"),
    ("color = Color.White.copy(alpha = 0.8f)", "color = AppColors.TextSecondary"),
    ("color = Color.Black,", "color = AppColors.canvas,"),
]

src = open(HOME).read()
for old, new in home_replacements:
    if old not in src:
        print(f"MISS: {old[:60]!r}")
    src = src.replace(old, new)
open(HOME, "w").write(src)

# GuestActivity: line-addressed flip for the top-bar arrow; content flips for text.
lines = open(GUEST).read().splitlines(keepends=True)
assert "tint = Color.White" in lines[375], lines[375]
lines[375] = lines[375].replace("tint = Color.White", "tint = AppColors.TextPrimary")
src = "".join(lines)
src = src.replace("color = Color.White,\n", "color = AppColors.TextPrimary,\n")
src = src.replace("color = Color.White\n", "color = AppColors.TextPrimary\n")
open(GUEST, "w").write(src)
print("done")
