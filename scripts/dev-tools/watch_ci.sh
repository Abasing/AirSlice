#!/bin/bash
# Poll AirSlice CI runs until the current Main Release finishes (cap ~9.5 min).
cd /home/z/my-project/AirSlice
TOKEN=$(git remote get-url origin | sed -n 's|https://[^:]*:\([^@]*\)@github.com/.*|\1|p')
RUN_ID=47517751667
for i in $(seq 1 19); do
  RESP=$(curl -s -H "Authorization: token $TOKEN" "https://api.github.com/repos/Abasing/AirSlice/actions/runs/$RUN_ID")
  STATUS=$(echo "$RESP" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["status"], d.get("conclusion"))')
  echo "poll $i: $STATUS"
  case "$STATUS" in
    completed*) break ;;
  esac
  sleep 30
done
echo "---final---"
echo "$RESP" | python3 -c 'import json,sys; d=json.load(sys.stdin); print(d["name"], d["status"], d.get("conclusion"), d["html_url"])'
# Show the release that should have been cut
curl -s -H "Authorization: token $TOKEN" "https://api.github.com/repos/Abasing/AirSlice/releases/latest" | python3 -c '
import json,sys
d = json.load(sys.stdin)
print("LATEST RELEASE:", d.get("tag_name"), "|", d.get("name"))
print("assets:", [a["name"] for a in d.get("assets", [])])
print("body head:", (d.get("body") or "")[:400].replace(chr(10), " / "))
'
