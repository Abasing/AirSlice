#!/usr/bin/env python3
"""Validate AirSlice workflow YAML and the bash syntax of every run block."""
import subprocess, sys, tempfile, os, re
import yaml  # pyyaml may be missing; fall back below

WF = "/home/z/my-project/AirSlice/.github/workflows"
ok = True

for name in sorted(os.listdir(WF)):
    path = os.path.join(WF, name)
    text = open(path).read()
    # YAML parse
    try:
        data = yaml.safe_load(text)
        print(f"[YAML OK] {name}")
    except Exception as e:
        print(f"[YAML FAIL] {name}: {e}")
        ok = False
        continue
    # bash syntax for every run block
    jobs = (data or {}).get("jobs", {}) or {}
    for jname, job in jobs.items():
        steps = job.get("steps", []) or []
        for i, step in enumerate(steps):
            if not isinstance(step, dict):
                continue
            run = step.get("run")
            if not run:
                continue
            shell = step.get("shell", "bash")
            if shell not in (None, "bash", "sh"):
                continue
            # strip ${{ }} expressions which bash -n cannot know
            cleaned = re.sub(r"\$\{\{[^}]*\}\}", "EXPR", run)
            with tempfile.NamedTemporaryFile("w", suffix=".sh", delete=False) as f:
                f.write(cleaned)
                tmp = f.name
            r = subprocess.run(["bash", "-n", tmp], capture_output=True, text=True)
            os.unlink(tmp)
            if r.returncode != 0:
                ok = False
                print(f"[BASH FAIL] {name}/{jname} step#{i} '{step.get('name','')}'")
                print(r.stderr)
            else:
                print(f"[BASH OK] {name}/{jname} step#{i}")

# cross-checks
dev = yaml.safe_load(open(f"{WF}/dev_build.yml"))
main = yaml.safe_load(open(f"{WF}/main_release.yml"))
rel = yaml.safe_load(open(f"{WF}/release.yml"))

assert "workflow_call" in rel.get(True, rel) or "workflow_call" in rel["on"], "release.yml must be workflow_call"
for w, label in ((dev, "dev_build"), (main, "main_release")):
    caller = w["jobs"]["release"]
    assert caller["uses"] == "./.github/workflows/release.yml", f"{label} must call release.yml"
    assert caller.get("secrets") == "inherit", f"{label} must inherit secrets"
    withs = caller["with"]
    for k in ("tag", "title", "body", "prerelease", "make_latest", "generate_notes",
              "build_android", "build_windows", "apk_task", "apk_name", "run_tests"):
        assert k in withs, f"{label} missing with.{k}"
print("[CALLS OK] dev_build/main_release wire all release.yml inputs")

# release.yml declares every input the callers pass
rel_on = rel["on"] if "on" in rel else rel[True]
declared = set(rel_on["workflow_call"]["inputs"].keys())
passed = set(dev["jobs"]["release"]["with"].keys()) | set(main["jobs"]["release"]["with"].keys())
missing = passed - declared
assert not missing, f"release.yml missing declared inputs: {missing}"
print("[INPUTS OK] every passed input is declared")

print("ALL CHECKS PASSED" if ok else "FAILURES PRESENT")
sys.exit(0 if ok else 1)
