#!/usr/bin/env python3
"""Structural sanity checks for edited Kotlin/JS/XML files: balanced braces,
parens and brackets (string/comment aware for Kotlin), and resource reference
cross-checks."""
import re
import sys

FILES = [
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/presentation/ui/screens/GuestActivity.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/data/LanDiscoveryScanner.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/service/ServerForegroundService.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/presentation/ui/screens/HomeScreen.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/presentation/ui/screens/SettingsScreen.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/presentation/state/SettingsViewModel.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/data/repository/SettingsRepositoryImpl.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/domain/repository/SettingsRepository.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/presentation/navigation/AppNavigation.kt",
    "/home/z/my-project/AirSlice/app/src/main/java/com/abasing/airslice/data/FileManager.kt",
]


def strip_kotlin(src: str) -> str:
    out = []
    i, n = 0, len(src)
    while i < n:
        c = src[i]
        nxt = src[i + 1] if i + 1 < n else ""
        if c == "/" and nxt == "/":
            j = src.find("\n", i)
            i = n if j < 0 else j
        elif c == "/" and nxt == "*":
            j = src.find("*/", i + 2)
            i = n if j < 0 else j + 2
        elif c == '"':
            # triple-quoted?
            if src.startswith('"""', i):
                j = src.find('"""', i + 3)
                i = n if j < 0 else j + 3
            else:
                i += 1
                while i < n:
                    if src[i] == "\\":
                        i += 2
                        continue
                    if src[i] == '"':
                        i += 1
                        break
                    if src[i] == "\n":  # unterminated on this line — bail
                        break
                    i += 1
        elif c == "'":
            i += 1
            while i < n:
                if src[i] == "\\":
                    i += 2
                    continue
                if src[i] == "'":
                    i += 1
                    break
                i += 1
        else:
            out.append(c)
            i += 1
    return "".join(out)


def check_balance(path: str) -> None:
    src = strip_kotlin(open(path, encoding="utf-8").read())
    stack = []
    pairs = {")": "(", "]": "[", "}": "{"}
    line = 1
    problems = []
    for ch in src:
        if ch == "\n":
            line += 1
        elif ch in "([{":
            stack.append((ch, line))
        elif ch in ")]}":
            if not stack or stack[-1][0] != pairs[ch]:
                problems.append(f"unmatched {ch} near line {line}")
                break
            stack.pop()
    if problems:
        print(f"FAIL {path}: {problems[0]}")
        sys.exit(1)
    if stack:
        print(f"FAIL {path}: unclosed {stack[-1][0]} opened near line {stack[-1][1]}")
        sys.exit(1)
    print(f"OK   {path.split('/')[-1]}")


STRINGS = "/home/z/my-project/AirSlice/app/src/main/res/values/strings.xml"


def check_resources() -> None:
    defined = set(re.findall(r'<string name="([^"]+)"', open(STRINGS, encoding="utf-8").read()))
    kt = " ".join(open(f, encoding="utf-8").read() for f in FILES)
    used = set(re.findall(r"R\.string\.([A-Za-z0-9_]+)", kt))
    missing = sorted(used - defined)
    if missing:
        print(f"FAIL missing string resources: {missing}")
        sys.exit(1)
    print(f"OK   all {len(used)} referenced string resources exist")


for f in FILES:
    check_balance(f)
check_resources()
print("ALL STRUCTURAL CHECKS PASSED")
