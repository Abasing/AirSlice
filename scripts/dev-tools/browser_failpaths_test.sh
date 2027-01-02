#!/bin/bash
# AirSlice failure-path browser tests: the host-side rejections a guest
# can hit, driven in a real browser against the faithful mock.
#   MODE=block  — MOCK_BLOCK=on: listings answer 403 DEVICE_BLOCKED and the
#                 UI must stop pretending to browse (dedicated blocked card).
#   MODE=limit  — MOCK_LIMIT=strict: /api/login refuses with DEVICE_LIMIT and
#                 the pairing sheet must surface the server's exact reason.
# Usage: browser_failpaths_test.sh <port> <mode:block|limit>
set -u
PORT="$1"; MODE="$2"
OUT=/tmp/render/fail-$MODE
mkdir -p "$OUT"
PASS=0; FAIL=0

cd "$(dirname "$0")"
if [ "$MODE" = "block" ]; then
  MOCK_PORT="$PORT" MOCK_PIN=on MOCK_BLOCK=on python3 mock_airslice_v2.py > /tmp/mock-fail-$MODE.log 2>&1 &
else
  MOCK_PORT="$PORT" MOCK_PIN=on MOCK_LIMIT=strict python3 mock_airslice_v2.py > /tmp/mock-fail-$MODE.log 2>&1 &
fi
MOCKPID=$!
sleep 1.2

check() { # name, actual, expected-substring
  local name="$1" actual="$2" expected="$3"
  if echo "$actual" | grep -qF "$expected"; then
    echo "PASS  $name"; PASS=$((PASS+1))
  else
    echo "FAIL  $name  (wanted '$expected', got: $(echo "$actual" | head -c 220))"; FAIL=$((FAIL+1))
  fi
}

AB="agent-browser"
$AB close >/dev/null 2>&1
$AB set viewport 1440 900 >/dev/null 2>&1
$AB open "http://127.0.0.1:$PORT/" >/dev/null 2>&1
sleep 2.5

if [ "$MODE" = "limit" ]; then
  # ---- Host guest limit reached ------------------------------------------
  MODAL=$($AB eval "document.getElementById('login-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "limit: pairing sheet shown" "$MODAL" "visible"
  $AB fill "#pin-input" "1234" >/dev/null 2>&1
  $AB click "#btn-login" >/dev/null 2>&1
  sleep 1.5
  ERR=$($AB eval "document.getElementById('login-error').innerText")
  check "limit: server reason surfaced verbatim" "$ERR" "guest limit is reached"
  MODAL2=$($AB eval "document.getElementById('login-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "limit: sheet stays open for retry" "$MODAL2" "visible"
  GRIDTXT=$($AB eval "document.getElementById('grid') ? document.getElementById('grid').innerText.slice(0,80) : 'NO-GRID'")
  check "limit: grid stays empty" "$GRIDTXT" ""
  $AB screenshot "$OUT/1-limit.png" >/dev/null 2>&1
else
  # ---- Device blocked mid-session -----------------------------------------
  $AB fill "#pin-input" "1234" >/dev/null 2>&1
  $AB click "#btn-login" >/dev/null 2>&1
  sleep 2.5
  MODAL=$($AB eval "document.getElementById('login-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "block: pairing succeeds (login is not the gated surface)" "$MODAL" "hidden"
  GRIDHTML=$($AB eval "document.getElementById('grid').innerHTML")
  check "block: dedicated blocked card renders" "$GRIDHTML" "perm-warning-card perm-warning-solo"
  check "block: card tells the guest what happened" "$GRIDHTML" "blocked by the host"
  CNT=$($AB eval "document.getElementById('item-count').innerText")
  check "block: item count reports zero" "$CNT" "0 items"
  $AB screenshot "$OUT/2-blocked.png" >/dev/null 2>&1
fi

echo "----------------------------------------"
echo "RESULT($MODE): PASS=$PASS FAIL=$FAIL"
kill $MOCKPID 2>/dev/null
$AB close >/dev/null 2>&1
exit 0
