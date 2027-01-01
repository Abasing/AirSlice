#!/usr/bin/env python3
"""Theme-token pass: make screens read theme-aware AppColors tokens.

Replaces the static dark-palette identifiers with AppColors.* lookups inside
the given screen files, longest token first (HairlineStrong before Hairline).
Then dumps every remaining Color.White / Color.Black use with context so the
caller can decide which ones must stay (text on accent buttons) and which
must flip with the theme.
"""
import re
import sys

TOKENS = [
    "HairlineStrong", "Hairline",
    "TextPrimary", "TextSecondary", "TextTertiary",
    "IosBlueDeep", "IosBlue", "IosGreen", "IosAmber", "IosRed",
    "OledBlack", "DeepInk", "Surface1", "Surface2", "Surface3",
]

FILES = [
    "app/src/main/java/com/anasdev/airslice/presentation/ui/screens/HomeScreen.kt",
    "app/src/main/java/com/anasdev/airslice/presentation/ui/screens/GuestActivity.kt",
]

report = []
for path in FILES:
    src = open(path).read()
    total = 0
    for tok in TOKENS:
        pattern = re.compile(r"(?<![\w.])" + re.escape(tok) + r"(?![\w])")
        src, n = pattern.subn("AppColors." + tok, src)
        total += n
    # import once, next to the other theme imports
    if "import com.anasdev.airslice.presentation.ui.theme.AppColors" not in src:
        m = re.search(r"(import com\.anasdev\.airslice\.presentation\.ui\.theme\.\w+\n)", src)
        if m:
            src = src.replace(m.group(1), m.group(1) + "import com.anasdev.airslice.presentation.ui.theme.AppColors\n", 1)
        else:
            # fall back: after the last existing import of the theme package
            src = re.sub(r"(package [\w.]+\n)", r"\1\nimport com.anasdev.airslice.presentation.ui.theme.AppColors\n", src, count=1)
    open(path, "w").write(src)
    report.append(f"{path}: {total} token usages themed")

    for i, line in enumerate(src.splitlines(), 1):
        if re.search(r"Color\.(White|Black)\b", line):
            report.append(f"  {path.split('/')[-1]}:{i}: {line.strip()[:150]}")

open("/tmp/theme_report.txt", "w").write("\n".join(report) + "\n")
print("done")
