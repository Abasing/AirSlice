#!/bin/bash
# Desktop UI smoke suite: drives the real Windows app binary under Xvfb
# with xdotool and asserts the key surfaces render. Run from anywhere;
# the repo is located via AIRSLICE_REPO or the script's grandparent.
#
# Usage: desktop_ui_smoke.sh [port_or_display_suffix]
# Env: AIRSLICE_REPO (default: two dirs up from this script)
#      KEEP_SHOTS=1 to keep the screenshot directory on failure
set -u
REPO="${AIRSLICE_REPO:-$(cd "$(dirname "$0")/../.." && pwd)}"
APP="$REPO/desktop/target/release/airslice-desktop"
[ -x "$APP" ] || { echo "FAIL: app not built — run (cd desktop && cargo build --release)"; exit 2; }

OUT="${SMOKE_OUT:-/tmp/airslice-smoke}"
DISP="${DISPLAY_N:-:95}"
SIZE="${SCREEN_SIZE:-1280x860}"
XDO="env LD_LIBRARY_PATH=/home/z/.local/lib:${LD_LIBRARY_PATH:-} /home/z/.local/bin/xdotool"
$XDO --help >/dev/null 2>&1 || XDO=xdotool

rm -rf "$OUT"; mkdir -p "$OUT"
pkill -f airslice-desktop 2>/dev/null; sleep 0.4

Xvfb "$DISP" -screen 0 "${SIZE}x24" +extension GLX +render -noreset >/tmp/xvfb-smoke.log 2>&1 &
XPID=$!
sleep 1.2
export DISPLAY="$DISP" LIBGL_ALWAYS_SOFTWARE=1 GALLIUM_DRIVER=llvmpipe
export LD_LIBRARY_PATH="/home/z/.local/lib:${LD_LIBRARY_PATH:-}"

pass=0; fail=0
shot() { ffmpeg -loglevel error -f x11grab -video_size "$SIZE" -i "$DISP" -frames:v 1 -y "$OUT/$1.png" >/dev/null 2>&1; }
# A frame with content is >20 KB; a black (dead-surface) frame is ~3.4 KB.
assert_content() { # assert_content <name> <min_bytes>
  local f="$OUT/$1.png" min="${2:-20000}"
  local sz; sz=$(stat -c%s "$f" 2>/dev/null || echo 0)
  if [ "$sz" -ge "$min" ]; then echo "PASS $1 ($sz bytes)"; pass=$((pass+1));
  else echo "FAIL $1 ($sz bytes — black or missing)"; fail=$((fail+1)); fi
}
diag_last() { tail -1 /tmp/diag-smoke.jsonl 2>/dev/null; }
# blue pixels in a band — the batch-bar count and the CTA are the blue inks.
assert_blue_in_band() { # assert_blue_in_band <name> <y0> <y1>
  python3 - "$OUT/$1.png" "$2" "$3" <<'PY'
import sys
from PIL import Image
im = Image.open(sys.argv[1]).convert('RGB')
y0, y1 = int(sys.argv[2]), int(sys.argv[3])
n = 0
for y in range(y0, min(y1, im.height)):
    for x in range(0, im.width, 2):
        r, g, b = im.getpixel((x, y))
        if b > 130 and b - r > 40 and g < b:
            n += 1
print(n)
PY
}

AIRSLICE_DEBUG_CLICKS=1 "$APP" --fake-phone 1234 --selftest "${SELFTEST_SECS:-75}" /tmp/diag-smoke.jsonl >"$OUT/app.log" 2>&1 &
APID=$!
sleep 2.5
WIN=$($XDO search --name AirSlice | head -1)
$XDO windowactivate "$WIN" 2>/dev/null; $XDO windowfocus "$WIN" 2>/dev/null
GEO=$($XDO getwindowgeometry --shell "$WIN" 2>/dev/null); eval "$GEO" 2>/dev/null
OFFX=${X:-0}; OFFY=${Y:-0}
click() { $XDO mousemove --sync $((OFFX+$1)) $((OFFY+$2)) click 1 2>/dev/null; }

# --- 1. browse root renders -----------------------------------------------
sleep 2.0; shot s1-root; assert_content s1-root

# --- 2. folder view renders with thumbnails -------------------------------
click 198 284; sleep 2.0; shot s2-folder; assert_content s2-folder

# --- 3. checkbox selection + batch bar ------------------------------------
click 348 414; sleep 0.7; click 710 414; sleep 0.8; shot s3-batch; assert_content s3-batch
B=$(assert_blue_in_band s3-batch 690 760); if [ "${B:-0}" -gt 40 ]; then echo "PASS batch-bar-blue ($B blue px)"; pass=$((pass+1));
else echo "FAIL batch-bar-blue ($B blue px in dock band)"; fail=$((fail+1)); fi

# --- 4. leave selection + enter folder again ------------------------------
click 455 449; sleep 0.5; shot s4-batch-cleared; assert_content s4-batch-cleared

# --- 5. Videos pill streams a recursive type search -----------------------
click 105 78; sleep 2.4; shot s5-videos; assert_content s5-videos

# --- 6. Back leaves the search --------------------------------------------
click 87 162; sleep 1.6; shot s6-back; assert_content s6-back

# --- 7. host sheet opens (no duplicate title) ------------------------------
click 1031 33; sleep 1.0; shot s7-host; assert_content s7-host

# --- 8. Start Hosting guard (0 folders) shows the toast --------------------
click 560 600; sleep 1.2; shot s8-guard; assert_content s8-guard

# --- 9. Escape closes the sheet --------------------------------------------
$XDO key Escape 2>/dev/null; sleep 0.6; shot s9-closed; assert_content s9-closed

# --- 10. settings sheet -----------------------------------------------------
click 1077 33; sleep 1.0; shot s10-settings; assert_content s10-settings
$XDO key Escape 2>/dev/null; sleep 0.5

# --- diag sanity: app stayed on Browse and the window rect stayed valid ----
D=$(diag_last)
if echo "$D" | rg -q '"app_screen":"Browse"'; then echo "PASS diag-browse"; pass=$((pass+1));
else echo "FAIL diag-browse: $D"; fail=$((fail+1)); fi
if echo "$D" | rg -q '"egui_screen_rect_points":\[[^]]*,[^]]*,[1-9]'; then echo "PASS diag-rect"; pass=$((pass+1));
else echo "FAIL diag-rect: $D"; fail=$((fail+1)); fi

kill $APID 2>/dev/null; wait $APID 2>/dev/null
kill $XPID 2>/dev/null
echo "----"
echo "smoke result: $pass passed, $fail failed (shots in $OUT)"
[ "$fail" -eq 0 ]
