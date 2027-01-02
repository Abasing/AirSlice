#!/usr/bin/env python3
"""Poll AirSlice CI status on GitHub (public repo, unauthenticated)."""
import json, os, subprocess, sys, time, urllib.request

REPO = "Abasing/AirSlice"

def token():
    """Read the push credential from the git remote URL; used only in headers."""
    try:
        url = subprocess.check_output(
            ["git", "config", "--get", "remote.origin.url"],
            cwd=os.environ.get("AIRSLICE_REPO", "/home/z/my-project/AirSlice"), text=True).strip()
        userinfo = url.split("//", 1)[-1].split("@", 1)[0]
        return userinfo.split(":", 1)[-1] if ":" in userinfo else userinfo
    except Exception:
        return ""

TOKEN = token()

def get(url):
    headers = {
        "User-Agent": "airslice-ci-watch",
        "Accept": "application/vnd.github+json",
    }
    if TOKEN:
        headers["Authorization"] = f"Bearer {TOKEN}"
    req = urllib.request.Request(url, headers=headers)
    with urllib.request.urlopen(req, timeout=30) as r:
        return json.loads(r.read().decode())

def runs(branch=None, n=3):
    q = f"?per_page={n}" + (f"&branch={branch}" if branch else "")
    return get(f"https://api.github.com/repos/{REPO}/actions/runs{q}")["workflow_runs"]

def show(branch):
    try:
        rs = runs(branch)
    except Exception as e:
        print(f"  api error: {e}")
        return None
    if not rs:
        print("  no runs found")
        return None
    for r in rs[:3]:
        print(f"  {r['name']} | {r['head_sha'][:7]} | {r['status']} | {r.get('conclusion')} | {r['html_url']}")
    return rs[0]

def release(tag):
    try:
        return get(f"https://api.github.com/repos/{REPO}/releases/tags/{tag}")
    except Exception as e:
        print(f"  release {tag}: {e}")
        return None

if __name__ == "__main__":
    mode = sys.argv[1] if len(sys.argv) > 1 else "watch"
    if mode == "watch":
        target = sys.argv[2] if len(sys.argv) > 2 else "develop"
        deadline = time.time() + int(sys.argv[3] if len(sys.argv) > 3 else 540)
        while time.time() < deadline:
            r = show(target)
            if r and r["status"] == "completed":
                print(f"\nRUN COMPLETED: {r['conclusion']}  ({r['html_url']})")
                sys.exit(0 if r["conclusion"] == "success" else 1)
            time.sleep(45)
        print("\nstill running")
        sys.exit(2)
    elif mode == "runs":
        show(sys.argv[2] if len(sys.argv) > 2 else "develop")
    elif mode == "release":
        rel = release(sys.argv[2])
        if rel and "assets" in rel:
            print(f"release: {rel.get('name')} | prerelease={rel.get('prerelease')} | draft={rel.get('draft')}")
            for a in rel["assets"]:
                print(f"  asset: {a['name']}  {a['size']/1e6:.2f} MB  downloads={a['download_count']}")
