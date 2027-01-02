#!/usr/bin/env bash
# Poll the AirSlice GitHub Actions run for a given commit until completion.
set -euo pipefail
REPO="Abasing/AirSlice"
SHA="$1"
cd /home/z/my-project/AirSlice
AUTH=$(git remote get-url origin | grep -oE '//[^@]+@' | sed 's#//##; s#@$##')
TOKEN="${AUTH#*:}"
MAX_SECONDS="${2:-480}"
INTERVAL=30

deadline=$(( $(date +%s) + MAX_SECONDS ))
RUN_ID=""
while [ "$(date +%s)" -lt "$deadline" ]; do
  if [ -z "$RUN_ID" ]; then
    RUN_ID=$(curl -s -H "Authorization: Bearer $TOKEN" \
      "https://api.github.com/repos/$REPO/actions/runs?head_sha=$SHA" \
      | python3 -c "
import json,sys
d=json.load(sys.stdin)
runs=[r for r in d.get('workflow_runs',[])]
print(runs[0]['id'] if runs else '')
")
  fi
  if [ -z "$RUN_ID" ]; then
    echo "$(date +%H:%M:%S) no run found yet for $SHA"
    sleep "$INTERVAL"; continue
  fi
  STATUS=$(curl -s -H "Authorization: Bearer $TOKEN" \
    "https://api.github.com/repos/$REPO/actions/runs/$RUN_ID" \
    | python3 -c "
import json,sys
d=json.load(sys.stdin)
print(d.get('status',''), d.get('conclusion') or '-')
")
  echo "$(date +%H:%M:%S) run $RUN_ID: $STATUS"
  case "$STATUS" in
    *success*) echo "RUN_ID=$RUN_ID RESULT=success"; exit 0 ;;
    *"-"$'\n'completion*) ;;
  esac
  if [[ "$STATUS" == *"failure"* || "$STATUS" == *"cancelled"* || "$STATUS" == *"timed_out"* ]]; then
    echo "RUN_ID=$RUN_ID RESULT=$STATUS"; exit 2
  fi
  sleep "$INTERVAL"
done
echo "TIMEOUT after ${MAX_SECONDS}s — RUN_ID=$RUN_ID"
exit 3
