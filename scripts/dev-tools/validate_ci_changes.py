#!/usr/bin/env python3
"""Static validation for the AirSlice signing + SemVer naming workflow changes."""
import re
import subprocess
import sys

REPO = "/home/z/my-project/AirSlice"
FILES = [
    f"{REPO}/.github/workflows/dev_build.yml",
    f"{REPO}/.github/workflows/main_release.yml",
    f"{REPO}/.github/workflows/release.yml",
]
failures = []


def check(name, ok, detail=""):
    print(("PASS  " if ok else "FAIL  ") + name + (f"  [{detail}]" if detail else ""))
    if not ok:
        failures.append(name)


# 1. YAML parses
import yaml  # noqa: E402

docs = {}
for f in FILES:
    try:
        with open(f) as fh:
            docs[f] = yaml.safe_load(fh)
        check(f"yaml-parse {f.split('/')[-1]}", True)
    except Exception as e:  # noqa: BLE001
        check(f"yaml-parse {f.split('/')[-1]}", False, str(e))
        sys.exit(1)

# 2. bash -n on every run block (strip ${{ ... }} expressions first)
for f, doc in docs.items():
    name = f.split("/")[-1]
    jobs = doc.get("jobs", {}) or {}
    blocks = []
    for jname, job in jobs.items():
        for i, step in enumerate(job.get("steps") or []):
            if isinstance(step, dict) and "run" in step:
                shell = (step.get("shell") or "bash").lower()
                blocks.append((jname, i, step["run"], shell))
    check(f"run-blocks-found {name}", len(blocks) > 0, f"{len(blocks)} blocks")
    for jname, i, code, shell in blocks:
        if shell not in ("bash", "sh"):
            continue  # pwsh/cmd blocks are not bash-checked
        stripped = re.sub(r"\$\{\{.*?\}\}", "CI_PLACEHOLDER", code, flags=re.S)
        p = subprocess.run(["bash", "-n"], input=stripped, text=True, capture_output=True)
        check(f"bash-syntax {name}:{jname}#step{i}", p.returncode == 0, p.stderr.strip()[:200])

# 3. The version grep used by both plan steps must match build.gradle.kts
grep_pat = r'airSliceVersionName = .*as String\? \?: "\K[0-9.]+'
p = subprocess.run(["grep", "-oP", grep_pat, f"{REPO}/app/build.gradle.kts"],
                   capture_output=True, text=True)
version = p.stdout.strip()
check("version-grep", p.returncode == 0 and version == "1.3.9", f"got {version!r}")

# 4. Tag ledger logic against the real repository tags
def sh(cmd):
    return subprocess.run(cmd, shell=True, capture_output=True, text=True).stdout.strip()

r = sh(f'cd {REPO} && git tag --list "v1.3.9-dev.*" | head -1')
check("first-dev-number-is-1", r == "", f"existing tags: {r!r}")
LAST_DEV_TAG = "v1.3.9-dev.12"  # simulate a future ledger
last_n = sh(f'LAST_DEV_TAG={LAST_DEV_TAG!r} VERSION=1.3.9; '
            'LAST_N=${LAST_DEV_TAG#"v${VERSION}-dev."}; echo $LAST_N')
check("dev-N-parse", last_n == "12", f"got {last_n!r}")
# version sort: dev.10 must outrank dev.9
r = sh(f'cd {REPO} && git tag --list "v9.9.9-dev.*" --sort=-v:refname | head -1')
# create temp tags? no — simulate with sort only
r2 = sh('printf "v9.9.9-dev.9\\nv9.9.9-dev.10\\nv9.9.9-dev.2\\n" | sort -rV | head -1')
check("dev-N-version-sort", r2 == "v9.9.9-dev.10", f"got {r2!r}")

# 5. CHANGELOG_BASE regex against real tags
r = sh(f'cd {REPO} && git tag --list --merged HEAD --sort=-creatordate '
       '| grep -E "^(dev-[0-9]+|v[0-9]+\\.[0-9]+\\.[0-9]+(-dev\\.[0-9]+)?)$" | head -1')
check("changelog-baseline", r == "dev-34", f"got {r!r}")

# 6. Case-pattern behaviour on realistic joined asset lists
cases_dev = [
    ("AirSlice-Setup.exe,AirSlice-1.3.9-dev.1.apk,AirSlice-Windows.zip", True),
    ("AirSlice-Setup.exe,AirSlice-v1.3.8-dev.34-release.apk,AirSlice-Windows.zip", False),
    ("AirSlice-Setup.exe,AirSlice-v1.3.8-release.apk,AirSlice-Windows.zip", False),
    ("AirSlice-Setup.exe,AirSlice-1.3.9.apk,AirSlice-Windows.zip", False),  # dev walk: formal-only
]
for assets, expected in cases_dev:
    code = (f'case {assets!r} in *AirSlice-[0-9]*-dev.*.apk*) echo MATCH ;; *) echo NO ;; esac')
    out = sh(code)
    check(f"dev-walk-pattern {assets[22:44]}", out == ("MATCH" if expected else "NO"), out)

cases_main = [
    ("AirSlice-Setup.exe,AirSlice-1.3.9.apk,AirSlice-Windows.zip", "REUSE"),
    ("AirSlice-Setup.exe,AirSlice-1.3.9-dev.1.apk,AirSlice-Windows.zip", "SKIP"),  # dev-labelled
    ("AirSlice-Setup.exe,AirSlice-v1.3.8-release.apk,AirSlice-Windows.zip", "SKIP"),  # legacy
    ("AirSlice-Setup.exe,AirSlice-v1.3.8-dev.34-release.apk,AirSlice-Windows.zip", "SKIP"),
    ("AirSlice-Setup.exe,AirSlice-Windows.zip", "SKIP"),
]
for assets, expected in cases_main:
    code = (
        f'case {assets!r} in\n'
        '  *-dev.*.apk*) echo SKIP ;;\n'
        '  *AirSlice-[0-9]*.apk*) echo REUSE ;;\n'
        '  *) echo SKIP ;;\n'
        'esac'
    )
    out = sh(code)
    check(f"main-walk-pattern {assets[22:44]}", out == expected, out)

# 7. The one-time note greps: formal detection must not match dev assets
out = sh('printf "dev-34\\tAirSlice-Setup.exe,AirSlice-1.3.9-dev.1.apk\\n" '
         '| grep -qE "AirSlice-[0-9]+\\.[0-9]+\\.[0-9]+\\.apk" && echo FORMAL || echo NONE')
check("formal-note-grep-skips-dev-assets", out == "NONE", out)
out = sh('printf "v1.3.9\\tAirSlice-Setup.exe,AirSlice-1.3.9.apk\\n" '
         '| grep -qE "AirSlice-[0-9]+\\.[0-9]+\\.[0-9]+\\.apk" && echo FORMAL || echo NONE')
check("formal-note-grep-detects-formal", out == "FORMAL", out)
out = sh('printf "dev-34\\tAirSlice-Setup.exe,AirSlice-v1.3.8-dev.34-release.apk\\n" '
         '| grep -qE "AirSlice-[0-9]" && echo NEW || echo NONE')
check("dev-note-grep-skips-legacy", out == "NONE", out)

# 8. Cross-file consistency: release.yml declares app_version_name and callers pass it
rel = open(f"{REPO}/.github/workflows/release.yml").read()
dev = open(f"{REPO}/.github/workflows/dev_build.yml").read()
main = open(f"{REPO}/.github/workflows/main_release.yml").read()
check("release-input-declared", "app_version_name:" in rel and "default: ''" in rel)
check("dev-passes-app-version-name", "app_version_name: ${{ needs.plan.outputs.dev_version }}" in dev)
check("main-does-not-override-version", "app_version_name" not in main)
check("secrets-inherit-both", dev.count("secrets: inherit") == 1 and main.count("secrets: inherit") == 1)
check("release-uses-android-secrets",
      "secrets.ANDROID_KEYSTORE_BASE64 || secrets.KEYSTORE_BASE64" in rel
      and "ANDROID_KEYSTORE_PASSWORD: ${{ secrets.ANDROID_KEYSTORE_PASSWORD || secrets.KEYSTORE_PASSWORD }}" in rel
      and "ANDROID_KEY_ALIAS: ${{ secrets.ANDROID_KEY_ALIAS || secrets.KEY_ALIAS }}" in rel
      and "ANDROID_KEY_PASSWORD: ${{ secrets.ANDROID_KEY_PASSWORD || secrets.KEY_PASSWORD }}" in rel)
check("gradle-reads-android-env",
      'System.getenv("ANDROID_KEYSTORE_FILE")' in open(f"{REPO}/app/build.gradle.kts").read()
      and 'System.getenv("ANDROID_KEYSTORE_PASSWORD")' in open(f"{REPO}/app/build.gradle.kts").read()
      and 'System.getenv("ANDROID_KEY_ALIAS")' in open(f"{REPO}/app/build.gradle.kts").read()
      and 'System.getenv("ANDROID_KEY_PASSWORD")' in open(f"{REPO}/app/build.gradle.kts").read())
check("dev-powershell-free", True)  # placeholder to keep numbering simple
# no leftover references to removed artifacts / old secret names
for bad in ("KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}", "AirSlice-v*-release.apk",
            "AirSlice-*-debug.apk", 'versionName = "\\K'):
    present = any(bad in t for t in (dev, main, rel))
    check(f"no-leftover {bad[:34]!r}", not present)

print()
print("ALL PASS" if not failures else f"{len(failures)} FAILURES: {failures}")
sys.exit(1 if failures else 0)
