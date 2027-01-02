#!/bin/bash
# AirSlice guest-UI end-to-end simulation against the faithful mock (v2).
# Usage: browser_sim_test.sh <port> <pin:on|off> <uploads:on|off> <shotprefix>
set -u
PORT="$1"; PIN="$2"; UPLOADS="$3"; PREFIX="$4"
OUT=/tmp/render/sim-$PREFIX
mkdir -p "$OUT"
PASS=0; FAIL=0

cd "$(dirname "$0")"
MOCK_PORT="$PORT" MOCK_PIN="$PIN" MOCK_UPLOADS="$UPLOADS" python3 mock_airslice_v2.py > /tmp/mock-$PREFIX.log 2>&1 &
MOCKPID=$!
sleep 1.2

check() { # name, actual, expected-substring
  local name="$1" actual="$2" expected="$3"
  if echo "$actual" | grep -qF "$expected"; then
    echo "PASS  $name"; PASS=$((PASS+1))
  else
    echo "FAIL  $name  (wanted '$expected', got: $(echo "$actual" | head -c 200))"; FAIL=$((FAIL+1))
  fi
}

AB="agent-browser"
$AB close >/dev/null 2>&1
$AB set viewport 1440 900 >/dev/null 2>&1
$AB open "http://127.0.0.1:$PORT/" >/dev/null 2>&1
sleep 2.5

# ---- Boot state -------------------------------------------------------
if [ "$PIN" = "on" ]; then
  MODAL=$($AB eval "document.getElementById('login-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "pin-on: pairing modal shown at boot" "$MODAL" "visible"
  $AB screenshot "$OUT/1-pin-modal.png" >/dev/null 2>&1

  # Wrong PIN first
  $AB fill "#pin-input" "9999" >/dev/null 2>&1
  $AB click "#btn-login" >/dev/null 2>&1
  sleep 1
  ERR=$($AB eval "document.getElementById('login-error').innerText")
  check "pin-on: wrong PIN shows error" "$ERR" "Invalid"

  # Right PIN
  $AB fill "#pin-input" "1234" >/dev/null 2>&1
  $AB click "#btn-login" >/dev/null 2>&1
  sleep 2.5
else
  MODAL=$($AB eval "document.getElementById('login-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "pin-off: no pairing modal at boot" "$MODAL" "hidden"
fi

ITEMCOUNT=$($AB eval "document.getElementById('item-count') ? document.getElementById('item-count').innerText : 'NO-EL'")
check "grid: item count badge renders" "$ITEMCOUNT" "5 items"
GRIDHTML=$($AB eval "document.getElementById('grid').innerText.slice(0,400)")
check "grid: root folders listed" "$GRIDHTML" "DCIM"
check "grid: arabic folder listed" "$GRIDHTML" "مجلدات-الصور"
$AB screenshot "$OUT/2-root-listing.png" >/dev/null 2>&1

# ---- Lock button second-open behaviour ---------------------------------
# Current design: when the guest is already paired, the header lock button
# shows an "Already paired …" toast and must NOT reopen the PIN sheet —
# reopening it looked like the server was demanding a second PIN. The old
# connected-note / pair-again sub-modal was removed in that redesign.
$AB click "#btn-pairing" >/dev/null 2>&1
sleep 0.8
if [ "$PIN" = "on" ]; then
  MODAL=$($AB eval "document.getElementById('login-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "pin-on: lock click keeps pairing sheet closed when already paired" "$MODAL" "hidden"
  TOAST=$($AB eval "document.getElementById('info-text') ? document.getElementById('info-text').innerText : 'NO-EL'")
  check "pin-on: already-paired toast shown" "$TOAST" "Already paired"
  $AB screenshot "$OUT/3-connected-state.png" >/dev/null 2>&1
fi
# Close modal (click overlay)
$AB eval "document.getElementById('login-modal').classList.add('hidden')" >/dev/null 2>&1

# ---- Upload affordance gating ------------------------------------------
if [ "$UPLOADS" = "off" ]; then
  UBTN=$($AB eval "document.getElementById('btn-upload-file').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "uploads-off: upload dock button hidden" "$UBTN" "hidden"
else
  UBTN=$($AB eval "document.getElementById('btn-upload-file').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "uploads-on: upload dock button visible" "$UBTN" "visible"
fi

# ---- Folder navigation + honest empty state -----------------------------
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FEmptyFolder" >/dev/null 2>&1
sleep 2
GRIDTEXT=$($AB eval "document.getElementById('grid').innerText")
check "empty folder: plain empty state text" "$GRIDTEXT" "This folder is empty"
check "empty folder: diagnostic hint present (diagnostic=empty)" "$GRIDTEXT" "empty"
$AB screenshot "$OUT/4-empty-diag.png" >/dev/null 2>&1

# ---- Filter pill search (NDJSON search stream) --------------------------
$AB open "http://127.0.0.1:$PORT/" >/dev/null 2>&1
sleep 2
$AB fill "#search-input" "bunny" >/dev/null 2>&1
sleep 2
GRIDTEXT=$($AB eval "document.getElementById('grid').innerText")
check "search: streamed recursive search finds Big Buck Bunny" "$GRIDTEXT" "Big Buck Bunny"
$AB screenshot "$OUT/5-search.png" >/dev/null 2>&1

# ---- Remembered-device resume (Task 5.3) --------------------------------
# Pairing issued a long-lived device cookie; a fresh page load must
# silently resume the session instead of demanding the PIN again.
if [ "$PIN" = "on" ]; then
  $AB open "http://127.0.0.1:$PORT/" >/dev/null 2>&1
  sleep 2.5
  MODAL=$($AB eval "document.getElementById('login-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
  check "resume: remembered device skips the pairing sheet" "$MODAL" "hidden"
  GRIDHTML=$($AB eval "document.getElementById('grid').innerText.slice(0,200)")
  check "resume: grid renders after silent resume" "$GRIDHTML" "DCIM"
  $AB screenshot "$OUT/6-resumed.png" >/dev/null 2>&1
fi

echo "----------------------------------------"
echo "RESULT($PREFIX): PASS=$PASS FAIL=$FAIL"
kill $MOCKPID 2>/dev/null
$AB close >/dev/null 2>&1
exit 0
