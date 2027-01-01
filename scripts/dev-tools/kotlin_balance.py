import sys
import pathlib

def scan(path):
    s = pathlib.Path(path).read_text(errors='ignore')
    i = 0
    n = len(s)
    stack = []
    state = None  # None, 'line', 'block', 'str', 'tmpl'
    tmpl_depth = 0
    pairs = {'}': '{', ')': '(', ']': '['}
    opens = '{(['
    closes = '}])'
    while i < n:
        c = s[i]
        nxt = s[i + 1] if i + 1 < n else ''
        if state is None:
            if c == '/' and nxt == '/':
                state = 'line'
                i += 2
                continue
            if c == '/' and nxt == '*':
                state = 'block'
                i += 2
                continue
            if c == '"':
                state = 'str'
                i += 1
                continue
            if c in opens:
                stack.append(c)
            elif c in closes:
                if not stack or stack[-1] != pairs[c]:
                    return 'MISMATCH at offset %d: %r vs stack %r' % (i, c, stack[-5:])
                stack.pop()
        elif state == 'line':
            if c == '\n':
                state = None
        elif state == 'block':
            if c == '*' and nxt == '/':
                state = None
                i += 2
                continue
        elif state == 'str':
            if c == '\\':
                i += 2
                continue
            if c == '"':
                state = None
            elif c == '$' and nxt == '{':
                state = 'tmpl'
                tmpl_depth = 0
                i += 1
                continue
        elif state == 'tmpl':
            if c == '"':
                # string literal inside the template: skip it whole
                i += 1
                while i < n and s[i] != '"':
                    if s[i] == '\\':
                        i += 1
                    i += 1
                i += 1
                continue
            if c in opens:
                tmpl_depth += 1
            elif c in closes:
                if tmpl_depth == 0:
                    if c != '}':
                        return 'MISMATCH in template at offset %d: %r' % (i, c)
                    state = 'str'
                else:
                    tmpl_depth -= 1
        i += 1
    return 'BALANCED' if not stack else 'UNCLOSED tail %r' % (stack[-5:],)

for path in sys.argv[1:]:
    print(pathlib.Path(path).name, '->', scan(path))
