#!/usr/bin/env python3
"""Kotlin-aware bracket balance scanner (line/brace/paren/bracket, string & comment aware)."""
import sys

def scan(path):
    src = open(path, encoding='utf-8').read()
    stack = []
    line = 1
    i, n = 0, len(src)
    state = None  # None | 'line_comment' | 'block_comment' | 'string' | 'raw_string' | 'char'
    while i < n:
        c = src[i]
        nxt = src[i+1] if i + 1 < n else ''
        if state is None:
            if c == '/' and nxt == '/':
                state = 'line_comment'; i += 2; continue
            if c == '/' and nxt == '*':
                state = 'block_comment'; i += 2; continue
            if src.startswith('\"\"\"', i):
                state = 'raw_string'; i += 3; continue
            if c == '\"':
                state = 'string'; i += 1; continue
            if c == '\'':
                state = 'char'; i += 1; continue
            if c == '\n':
                line += 1
            elif c in '([{':
                stack.append((c, line))
            elif c in ')]}':
                if not stack:
                    return f"{path}:{line}: unmatched closing '{c}'"
                o, ol = stack.pop()
                if '([{'.index(o) != ')]}'.index(c):
                    return f"{path}:{line}: mismatched '{c}' closes '{o}' from line {ol}"
        elif state == 'line_comment':
            if c == '\n':
                state = None; line += 1
        elif state == 'block_comment':
            if c == '*' and nxt == '/':
                state = None; i += 2; continue
            if c == '\n':
                line += 1
        elif state == 'string':
            if c == '\\':
                i += 2; continue
            if src.startswith('${', i):
                # Kotlin string template: scan the embedded expression with a
                # brace counter (nested strings inside are handled by
                # recursion-free approximation: treat quotes inside the
                # template as escaped-expression context).
                depth = 1
                i += 2
                while i < n and depth > 0:
                    ch = src[i]
                    if ch == '{':
                        depth += 1
                    elif ch == '}':
                        depth -= 1
                    elif ch == '"':
                        # skip a plain string inside the template
                        i += 1
                        while i < n and src[i] != '"':
                            if src[i] == '\\':
                                i += 1
                            i += 1
                    elif ch == '\n':
                        line += 1
                    i += 1
                continue
            if c == '\"':
                state = None
            elif c == '\n':
                line += 1
        elif state == 'raw_string':
            if src.startswith('\"\"\"', i):
                state = None; i += 3; continue
            if c == '\n':
                line += 1
        elif state == 'char':
            if c == '\\':
                i += 2; continue
            if c == '\'':
                state = None
        i += 1
    if stack:
        o, ol = stack[-1]
        return f"{path}: unclosed '{o}' from line {ol}"
    return f"{path}: balanced OK"

if __name__ == '__main__':
    for p in sys.argv[1:]:
        print(scan(p))
