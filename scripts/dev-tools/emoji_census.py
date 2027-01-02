#!/usr/bin/env python3
"""Definitive non-ASCII character census: every unique non-ASCII char, grouped,
with file:line locations. Catches literal emojis, XML entities that decode to
emoji, and emoji-presentation codepoints Android renders as color glyphs."""
import os
import sys
import re
import html

ROOT = sys.argv[1] if len(sys.argv) > 1 else '/home/z/my-project/AirSlice'
EXTS = {'.kt', '.kts', '.xml', '.html', '.js', '.css', '.java', '.properties', '.yml', '.yaml', '.md', '.txt', '.json'}

# Blocks known to render as emoji presentation on Android even without FE0F
SUSPECT = re.compile(
    '['
    '\U00002300-\U000023FF'   # misc technical: hourglass, media controls
    '\U000025A0-\U000025FF'   # geometric shapes: triangles, squares, circles
    '\U00002600-\U000027BF'   # misc symbols + dingbats
    '\U00002B00-\U00002BFF'
    '\U00002190-\U000021FF'   # arrows
    '\U0001F000-\U0001FAFF'   # emoji proper
    '\U0000FE00-\U0000FE0F'   # variation selectors
    ']'
)

def entity_decode_pass(text):
    # Find numeric entities that decode into suspect range
    out = []
    for m in re.finditer(r'&#(x[0-9A-Fa-f]+|\d+);', text):
        cp = int(m.group(1)[1:], 16) if m.group(1).startswith('x') else int(m.group(1))
        if SUSPECT.match(chr(cp)) or 0x1F000 <= cp <= 0x1FAFF or 0x2300 <= cp <= 0x27BF or 0x25A0 <= cp <= 0x25FF:
            out.append((cp, m.start()))
    return out

census = {}
for dirpath, dirnames, filenames in os.walk(ROOT):
    dirnames[:] = [d for d in dirnames if d not in {'.git', 'build', '.gradle', '.idea', 'node_modules', 'reused-android'}]
    for fn in filenames:
        ext = os.path.splitext(fn)[1].lower()
        if ext not in EXTS:
            continue
        p = os.path.join(dirpath, fn)
        try:
            src = open(p, encoding='utf-8', errors='ignore').read()
        except OSError:
            continue
        rel = os.path.relpath(p, ROOT)
        # 1. literal non-ASCII chars in suspect blocks
        for i, line in enumerate(src.splitlines(), 1):
            for m in SUSPECT.finditer(line):
                # skip pure arrows used in comments/code (-> style is ASCII; → is stylistic)
                ch = m.group(0)
                census.setdefault(rel, {}).setdefault(f'U+{ord(ch):04X} {ch}', []).append(i)
        # 2. numeric XML entities decoding into suspect blocks
        for cp, pos in entity_decode_pass(src):
            line_no = src.count('\n', 0, pos) + 1
            census.setdefault(rel, {}).setdefault(f'ENTITY &#x{cp:X} {chr(cp)}', []).append(line_no)

if not census:
    print('CLEAN: no emoji-presentation characters, no emoji entities anywhere.')
else:
    for p in sorted(census):
        print(f'=== {p}')
        for ch, lines in sorted(census[p].items()):
            ls = ','.join(map(str, lines[:12]))
            more = '' if len(lines) <= 12 else f' (+{len(lines)-12} more)'
            print(f'  {ch}  x{len(lines)}  L{ls}{more}')
