#!/usr/bin/env python3
"""Scan source files for emoji and pictograph characters used in UI strings."""
import os
import re
import sys

ROOT = sys.argv[1] if len(sys.argv) > 1 else '/home/z/my-project/AirSlice'
# Emoji / pictograph / dingbat / misc-symbol ranges
EMOJI_RE = re.compile(
    '['
    '\U0001F000-\U0001FAFF'   # emoji blocks (symbols, transport, etc.)
    '\U00002600-\U000027BF'   # misc symbols + dingbats
    '\U00002B00-\U00002BFF'   # misc symbols and arrows
    '\U0000FE00-\U0000FE0F'   # variation selectors
    '\U0001F1E6-\U0001F1FF'   # regional indicators (flags)
    '\U00002190-\U000021FF'   # arrows block subset (skip? arrows are legit in code, filter later)
    '\U00002000-\U0000206F'   # general punctuation (ellipsis chars etc.)
    ']'
)

# Ranges that are legitimate in code (arrows used in comments are still suspicious;
# report everything, humans filter).
hits = {}
for dirpath, dirnames, filenames in os.walk(ROOT):
    dirnames[:] = [d for d in dirnames if d not in {'.git', 'build', '.gradle', 'node_modules', '.idea'}]
    for fn in filenames:
        if not fn.endswith(('.kt', '.kts', '.xml', '.html', '.js', '.css', '.java', '.md')):
            continue
        if fn.endswith('.md'):
            continue
        p = os.path.join(dirpath, fn)
        try:
            with open(p, encoding='utf-8', errors='ignore') as f:
                for i, line in enumerate(f, 1):
                    m = EMOJI_RE.search(line)
                    if m:
                        hits.setdefault(p, []).append((i, line.strip()[:160]))
        except OSError:
            continue

for p, lines in sorted(hits.items()):
    print(f'=== {p} ({len(lines)} hits)')
    for i, line in lines[:40]:
        print(f'  L{i}: {line}')
if not hits:
    print('NO EMOJI FOUND')
