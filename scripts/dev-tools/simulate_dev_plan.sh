#!/usr/bin/env bash
# Dry-run of the dev_build.yml plan script against the LIVE repo state.
# Emulates `gh release download` with curl (repo is public).
set -uo pipefail
cd /home/z/my-project/AirSlice

TOKEN=$(git -C /home/z/my-project/AirSlice remote get-url origin | sed -n "s|https://[^:]*:\([^@]*\)@github.com/.*|\1|p")
API="https://api.github.com/repos/Abasing/AirSlice"
REPO="Abasing/AirSlice"
export GITHUB_REPOSITORY="$REPO"

# Release ledger exactly as the workflow builds it
curl -s -H "Authorization: Bearer $TOKEN" "$API/releases?per_page=100" \
  | jq -r '.[] | [.tag_name, ([.assets[].name] | join(","))] | @tsv' > /tmp/releases.tsv
echo "=== ledger ==="; cat /tmp/releases.tsv

# gh shim: supports `gh release download <tag> --repo R --pattern P --dir D --clobber`
gh() {
  if [ "$1 $2" != "release download" ]; then echo "shim: unsupported: $*"; return 1; fi
  local tag="$3"; shift 3
  local dir=""; local pats=()
  while [ $# -gt 0 ]; do
    case "$1" in
      --repo) shift 2 ;;
      --pattern) pats+=("$2"); shift 2 ;;
      --dir) dir="$2"; shift 2 ;;
      *) shift ;;
    esac
  done
  local rel
  rel=$(curl -s -H "Authorization: Bearer $TOKEN" "$API/releases/tags/$tag") || return 1
  local pat name url
  for pat in "${pats[@]}"; do
    local re
    re=$(printf '%s' "$pat" | sed 's/[.]/\\./g; s/\*/.*/g')
    name=$(jq -r --arg re "^$re\$" '.assets[] | select(.name | test($re)) | .name' <<<"$rel" | head -1)
    [ -n "$name" ] || continue
    url=$(jq -r --arg name "$name" '.assets[] | select(.name == $name) | .browser_download_url' <<<"$rel")
    curl -sL "$url" -o "$dir/$name" || return 1
    echo "  shim: downloaded $name ($(stat -c%s "$dir/$name") bytes)"
  done
  return 0
}
export -f gh 2>/dev/null || true

# Extract the plan run block from dev_build.yml and neutralize its own gh api line
python3 - <<'PY'
import yaml, re
wf = yaml.safe_load(open('.github/workflows/dev_build.yml'))
run = wf['jobs']['plan']['steps'][1]['run']
lines = run.splitlines()
out = []
skip = False
for ln in lines:
    if 'gh api "repos/$REPO/releases' in ln:
        skip = True  # skip the api call and the jq continuation + redirect line
        continue
    if skip:
        if ln.strip().startswith('> /tmp/releases.tsv'):
            skip = False
        continue
    out.append(ln)
open('/tmp/plan_body.sh', 'w').write('\n'.join(out))
PY

export GITHUB_OUTPUT=/tmp/plan_out.txt
: > /tmp/plan_out.txt

echo; echo "=== SCENARIO 1: real HEAD (patch commit) -> expect BUILD both ==="
bash /tmp/plan_body.sh
echo "--- outputs ---"; cat /tmp/plan_out.txt

echo; echo "=== SCENARIO 2: pretend android lc is dev-24 itself -> expect REUSE APK ==="
sed -i 's|lc=$(git log -1 --format=.%H. -- \$APP_PATHS)|lc=16161937d5ea9d2dbad734b11c448907dc48b2ce|' /tmp/plan_body.sh
grep -n "lc=" /tmp/plan_body.sh | head -4
