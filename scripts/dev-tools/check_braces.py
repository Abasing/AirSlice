"""Proper brace-balance check with a Kotlin-ish tokenizer state machine:
handles // comments, /* */ comments, "strings" (with escapes), 'chars'.
Reports the first line where depth goes negative and final balance."""
import sys

def analyze(path):
    src = open(path, encoding="utf-8").read()
    depth = 0
    line = 1
    i = 0
    n = len(src)
    state = None  # None, 'line', 'block', 'str', 'chr'
    block_depth_stack = []
    problems = []
    while i < n:
        ch = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if ch == "\n":
            line += 1
            if state == "line":
                state = None
            i += 1
            continue
        if state is None:
            if ch == "/" and nxt == "/":
                state = "line"; i += 2; continue
            if ch == "/" and nxt == "*":
                state = "block"; i += 2; continue
            if ch == '"':
                state = "str"; i += 1; continue
            if ch == "'":
                state = "chr"; i += 1; continue
            if ch == "{":
                depth += 1
            elif ch == "}":
                depth -= 1
                if depth < 0:
                    problems.append(f"line {line}: depth went negative")
                    depth = 0
            i += 1
        elif state == "line":
            i += 1
        elif state == "block":
            if ch == "*" and nxt == "/":
                state = None; i += 2
            else:
                i += 1
        elif state == "str":
            if ch == "\\":
                i += 2
            elif ch == '"':
                state = None; i += 1
            else:
                i += 1
        elif state == "chr":
            if ch == "\\":
                i += 2
            elif ch == "'":
                state = None; i += 1
            else:
                i += 1
    return depth, problems, line

for f in sys.argv[1:]:
    depth, problems, lines = analyze(f)
    status = "OK" if depth == 0 and not problems else "FAIL"
    print(f"{f.split('/')[-1]}: final depth={depth} {status}")
    for p in problems[:5]:
        print("   ", p)
