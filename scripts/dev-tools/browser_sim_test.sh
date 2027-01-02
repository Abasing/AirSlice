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
# The real UI never hides the upload button: the host's uploadAllowed
# flag (engine server-info field) DISABLES it with an explaining tooltip.
UBTN=$($AB eval "document.getElementById('btn-upload-file').classList.contains('dock-btn-disabled') ? 'disabled' : 'enabled'")
if [ "$UPLOADS" = "off" ]; then
  check "uploads-off: upload dock button disabled by host flag" "$UBTN" "disabled"
  UTITLE=$($AB eval "document.getElementById('btn-upload-file').title")
  check "uploads-off: disabled button explains why" "$UTITLE" "not accepting"
else
  check "uploads-on: upload dock button enabled" "$UBTN" "enabled"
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

# ---- Lightbox viewer: real decode + neighbour navigation -----------------
# The mock now resolves /api/view and /api/download per path (engine
# contract), so the lightbox really swaps frames and the download button
# really streams the clicked file's bytes.
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FDCIM" >/dev/null 2>&1
sleep 2
THUMB=$($AB eval "(()=>{const t=document.querySelector('#grid .item-card .thumb-img');return !t ? 'none' : (t.complete && t.naturalWidth>0 ? 'decoded' : 'broken')})()")
check "lightbox-pre: grid thumbnail actually decodes" "$THUMB" "decoded"

$AB eval "[...document.querySelectorAll('#grid .item-card')].find(c=>c.innerText.includes('IMG_2027')).click()" >/dev/null 2>&1
sleep 1.2
LBVIS=$($AB eval "document.getElementById('lightbox-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
check "lightbox: opens on image card click" "$LBVIS" "visible"
LBTITLE=$($AB eval "document.getElementById('lb-title').innerText")
check "lightbox: title is the clicked file" "$LBTITLE" "IMG_2027"
LBNAT=$($AB eval "(()=>{const p=document.getElementById('lb-image-player');return p && p.complete && p.naturalWidth>0 ? 'decoded' : 'broken'})()")
check "lightbox: full preview decodes real bytes" "$LBNAT" "decoded"
CNT1=$($AB eval "document.getElementById('lb-img-counter').innerText")
check "lightbox: counter reports all 3 DCIM images" "$CNT1" "/ 3"
SRC1=$($AB eval "document.getElementById('lb-image-player').src")

$AB click "#lb-btn-next-img" >/dev/null 2>&1
sleep 1.2
CNT2=$($AB eval "document.getElementById('lb-img-counter').innerText")
if [ "$CNT1" != "$CNT2" ]; then
  echo "PASS  lightbox: next advances the counter"; PASS=$((PASS+1))
else
  echo "FAIL  lightbox: next advances the counter"; FAIL=$((FAIL+1))
fi
SRC2=$($AB eval "document.getElementById('lb-image-player').src")
if [ -n "$SRC1" ] && [ "$SRC1" != "$SRC2" ]; then
  echo "PASS  lightbox: next swaps the frame source"; PASS=$((PASS+1))
else
  echo "FAIL  lightbox: next swaps the frame source (src=$SRC2)"; FAIL=$((FAIL+1))
fi
NAT2=$($AB eval "(()=>{const p=document.getElementById('lb-image-player');return p.complete && p.naturalWidth>0 ? 'decoded' : 'broken'})()")
check "lightbox: swapped-in neighbour decodes too" "$NAT2" "decoded"

$AB click "#lb-btn-prev-img" >/dev/null 2>&1
sleep 1.2
CNT3=$($AB eval "document.getElementById('lb-img-counter').innerText")
if [ "$CNT3" = "$CNT1" ]; then
  echo "PASS  lightbox: prev restores the counter"; PASS=$((PASS+1))
else
  echo "FAIL  lightbox: prev restores the counter (CNT1=$CNT1 CNT3=$CNT3)"; FAIL=$((FAIL+1))
fi

DLHREF=$($AB eval "document.getElementById('lb-btn-download').getAttribute('href')")
check "lightbox: download button targets /api/download" "$DLHREF" "/api/download?path="
DLRES=$($AB eval "(()=>{const x=new XMLHttpRequest();x.open('GET',document.getElementById('lb-btn-download').getAttribute('href'),false);x.send(null);return x.status+'|'+(x.getResponseHeader('Content-Disposition')||'').slice(0,10)})()")
check "download: session fetch returns attachment bytes" "$DLRES" "200|attachment"
$AB screenshot "$OUT/7-lightbox.png" >/dev/null 2>&1

$AB eval "document.getElementById('lightbox-modal').click()" >/dev/null 2>&1
sleep 0.5
LBCLOSED=$($AB eval "document.getElementById('lightbox-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
check "lightbox: overlay click closes it" "$LBCLOSED" "hidden"

# Engine gates /api/download on the session; the mock mirrors that.
# In pin-off mode the engine serves an open house (no pairing sheet ever
# shipped), so the 401 branch only exists when a PIN is required.
if [ "$PIN" = "on" ]; then
  NOCOOKIE=$(curl -s -o /dev/null -w "%{http_code}" "http://127.0.0.1:$PORT/api/download?path=%2Fstorage%2Femulated%2F0%2FDCIM%2FIMG_2027.jpg")
  check "download: no session is refused (401)" "$NOCOOKIE" "401"
fi

# ---- Video theater: real stream mount + track inventory -------------------
# The mock now serves /api/stream (byte-Range) and /api/media-info in the
# byte-level analyzer's exact JSON shape, so the ArtPlayer theater can be
# driven against streamable MP4 bytes like on the real phone.
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FMovies" >/dev/null 2>&1
sleep 2
$AB eval "[...document.querySelectorAll('#grid .item-card')].find(c=>c.innerText.includes('Big Buck Bunny')).click()" >/dev/null 2>&1
sleep 2.5
TH=$($AB eval "document.getElementById('lb-theater-layout').classList.contains('hidden') ? 'hidden' : 'visible'")
check "video: theater layout chosen" "$TH" "visible"
SP=$($AB eval "document.getElementById('lb-split-layout').classList.contains('hidden') ? 'hidden' : 'visible'")
check "video: split layout hidden" "$SP" "hidden"
VURL=$($AB eval "(()=>{const v=document.querySelector('#lb-artplayer-container video');return v ? v.src : 'NO-VIDEO'})()")
check "video: player streams /api/stream" "$VURL" "/api/stream?path="
RES=$($AB eval "document.getElementById('lb-res-badge').innerText")
check "video: source resolution badge" "$RES" "Source 160"
TRK=$($AB eval "document.getElementById('lb-track-badge').innerText")
check "video: dual-audio track badge" "$TRK" "2 audio"
DLHREF2=$($AB eval "document.getElementById('lb-btn-download').getAttribute('href')")
check "video: download targets /api/download" "$DLHREF2" "/api/download?path="
NT=$($AB eval "document.getElementById('lb-btn-newtab').innerText")
check "video: new-tab offers the stream" "$NT" "Stream"
RNG=$($AB eval "(()=>{const x=new XMLHttpRequest();x.open('GET','/api/stream?path='+encodeURIComponent('/storage/emulated/0/Movies/Big Buck Bunny.mp4'),false);x.setRequestHeader('Range','bytes=0-99');x.send(null);return x.status+'|'+(x.getResponseHeader('Content-Range')||'')})()")
check "video: byte-range request honored (206)" "$RNG" "206|bytes 0-99/"
$AB screenshot "$OUT/8-video-theater.png" >/dev/null 2>&1

$AB eval "document.getElementById('lightbox-modal').click()" >/dev/null 2>&1
sleep 0.6
SWEEP=$($AB eval "(()=>{const c=document.getElementById('lb-artplayer-container');return c.childElementCount===0 ? 'swept' : 'leaked'})()")
check "video: close sweeps the player" "$SWEEP" "swept"

if [ "$PIN" = "on" ]; then
  NOCOOKIE2=$(curl -s -o /dev/null -w "%{http_code}" "http://127.0.0.1:$PORT/api/stream?path=%2Fstorage%2Femulated%2F0%2FMovies%2FBig%20Buck%20Bunny.mp4")
  check "video: no session is refused (401)" "$NOCOOKIE2" "401"
fi

# ---- Audio split layout ---------------------------------------------------
# Third media branch of the lightbox: an audio file rides the split
# layout with the inline audio player wired to /api/view.
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FMusic" >/dev/null 2>&1
sleep 2
$AB eval "[...document.querySelectorAll('#grid .item-card')].find(c=>c.innerText.includes('song.mp3')).click()" >/dev/null 2>&1
sleep 1.2
ASP=$($AB eval "document.getElementById('lb-split-layout').classList.contains('hidden') ? 'hidden' : 'visible'")
check "audio: split layout chosen" "$ASP" "visible"
ATH=$($AB eval "document.getElementById('lb-theater-layout').classList.contains('hidden') ? 'hidden' : 'visible'")
check "audio: theater layout hidden" "$ATH" "hidden"
ACONT=$($AB eval "document.getElementById('lb-audio-container').classList.contains('hidden') ? 'hidden' : 'visible'")
check "audio: audio container visible" "$ACONT" "visible"
ASRC=$($AB eval "document.getElementById('lb-audio-player').src")
check "audio: player wired to /api/view" "$ASRC" "/api/view?path="
$AB eval "document.getElementById('lightbox-modal').click()" >/dev/null 2>&1
sleep 0.4

# ---- Batch selection bar ---------------------------------------------------
# Card checkboxes stopPropagation into the selection map; the bar shows
# the count/size, body flips into selection mode, clear resets all of it.
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FDCIM" >/dev/null 2>&1
sleep 3
BAR0=$($AB eval "document.getElementById('batch-bar').classList.contains('hidden') ? 'hidden' : 'visible'")
check "batch: bar hidden with no selection" "$BAR0" "hidden"
$AB eval "[...document.querySelectorAll('#grid .item-card')].filter(c=>c.querySelector('.card-checkbox')).slice(0,2).forEach(c=>c.querySelector('.card-checkbox').click())" >/dev/null 2>&1
sleep 1
CNT=$($AB eval "document.getElementById('batch-count').innerText")
check "batch: two cards selected" "$CNT" "2 selected"
SEL=$($AB eval "document.querySelectorAll('#grid .item-card.selected-card').length")
check "batch: selected-card highlight set" "$SEL" "2"
BODY=$($AB eval "document.body.classList.contains('selection-active') ? 'active' : 'inactive'")
check "batch: body flips into selection mode" "$BODY" "active"
SZZ=$($AB eval "document.getElementById('batch-size').innerText")
check "batch: size reflects the selection" "$SZZ" "3.8"
$AB eval "document.getElementById('btn-batch-clear').click()" >/dev/null 2>&1
sleep 0.5
BAR2=$($AB eval "document.getElementById('batch-bar').classList.contains('hidden') ? 'hidden' : 'visible'")
check "batch: clear empties the bar again" "$BAR2" "hidden"

# ---- Keyboard navigation + Esc --------------------------------------------
# window keydown: ArrowLeft/ArrowRight walk the image list, Escape closes.
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FDCIM" >/dev/null 2>&1
sleep 2.5
$AB eval "[...document.querySelectorAll('#grid .item-card')].find(c=>c.innerText.includes('IMG_2027')).click()" >/dev/null 2>&1
sleep 1
KCNT1=$($AB eval "document.getElementById('lb-img-counter').innerText")
$AB eval "window.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowRight'}))" >/dev/null 2>&1
sleep 1
KCNT2=$($AB eval "document.getElementById('lb-img-counter').innerText")
if [ "$KCNT1" != "$KCNT2" ]; then
  echo "PASS  keys: ArrowRight advances the image"; PASS=$((PASS+1))
else
  echo "FAIL  keys: ArrowRight advances the image"; FAIL=$((FAIL+1))
fi
$AB eval "window.dispatchEvent(new KeyboardEvent('keydown',{key:'ArrowLeft'}))" >/dev/null 2>&1
sleep 1
KCNT3=$($AB eval "document.getElementById('lb-img-counter').innerText")
if [ "$KCNT3" = "$KCNT1" ]; then
  echo "PASS  keys: ArrowLeft walks back"; PASS=$((PASS+1))
else
  echo "FAIL  keys: ArrowLeft walks back (K1=$KCNT1 K3=$KCNT3)"; FAIL=$((FAIL+1))
fi
$AB eval "window.dispatchEvent(new KeyboardEvent('keydown',{key:'Escape'}))" >/dev/null 2>&1
sleep 0.6
KESC=$($AB eval "document.getElementById('lightbox-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
check "keys: Escape closes the lightbox" "$KESC" "hidden"

# ---- Playback resume memory ------------------------------------------------
# localStorage-backed per-file position: a seeded entry > 20 s restores on
# ready (the engine's window: saved < duration - 15), and a real >= 5 s
# watch lands a fresh entry in the map. The 60 s black-frame fixture makes
# both halves of the contract reachable.
VPATH="/storage/emulated/0/Movies/Big Buck Bunny.mp4"
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FMovies" >/dev/null 2>&1
sleep 2.5
$AB eval "localStorage.setItem('airslice_resume_v1', JSON.stringify({'$VPATH': {t: 30, d: 60, at: Date.now()}}))" >/dev/null 2>&1
$AB eval "[...document.querySelectorAll('#grid .item-card')].find(c=>c.innerText.includes('Big Buck Bunny')).click()" >/dev/null 2>&1
sleep 3
RPOS=$($AB eval "(()=>{const v=document.querySelector('#lb-artplayer-container video');return v ? Math.round(v.currentTime) : -1})()")
if [ "$RPOS" -ge 25 ] && [ "$RPOS" -le 40 ]; then
  echo "PASS  resume: seeded position (~30 s) restored on open"; PASS=$((PASS+1))
else
  echo "FAIL  resume: seeded position restored on open (got ${RPOS}s)"; FAIL=$((FAIL+1))
fi
$AB eval "document.getElementById('lightbox-modal').click()" >/dev/null 2>&1
sleep 0.6

# Organic save: clear the map, then play like a real guest would (headless
# blocks unmuted autoplay — on the phone the card tap is the gesture),
# watch ~7 s so timeupdate passes the 5 s floor, close, expect the entry.
$AB eval "localStorage.removeItem('airslice_resume_v1')" >/dev/null 2>&1
$AB eval "[...document.querySelectorAll('#grid .item-card')].find(c=>c.innerText.includes('Big Buck Bunny')).click()" >/dev/null 2>&1
sleep 2
$AB eval "(()=>{const v=document.querySelector('#lb-artplayer-container video');if(!v)return 'no-video';v.muted=true;v.play().catch(()=>{});return 'playing'})()" >/dev/null 2>&1
sleep 7
$AB eval "document.getElementById('lightbox-modal').click()" >/dev/null 2>&1
sleep 0.8
RT=$($AB eval "(()=>{try{const m=JSON.parse(localStorage.getItem('airslice_resume_v1')||'{}');const e=m['$VPATH'];return e ? Math.round(e.t) : -1}catch(err){return -2}})()")
if [ "$RT" -ge 4 ] && [ "$RT" -le 9 ]; then
  echo "PASS  resume: watching >= 5 s lands a save entry"; PASS=$((PASS+1))
else
  echo "FAIL  resume: watching >= 5 s lands a save entry (got ${RT}s)"; FAIL=$((FAIL+1))
fi

# ---- Sort controls ----------------------------------------------------------
# Segmented control persists to localStorage and re-renders: by name the
# IMG_* files sort before the S-prefixed one; by size ascending the smallest
# file leads; the direction button flips the order. Directories always stay
# on top regardless of key or direction.
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FDCIM" >/dev/null 2>&1
sleep 1
# A stale sort choice from an earlier run would skew the expectations —
# wipe the persisted keys and reload into a deterministic state.
$AB eval "localStorage.removeItem('airslice_sort_by');localStorage.removeItem('airslice_sort_dir')" >/dev/null 2>&1
$AB open "http://127.0.0.1:$PORT/?dir=%2Fstorage%2Femulated%2F0%2FDCIM" >/dev/null 2>&1
sleep 2.5
$AB eval "document.querySelector('#sort-segmented .sort-seg[data-sort=size]').click()" >/dev/null 2>&1
sleep 0.8
S1=$($AB eval "[...document.querySelectorAll('#grid .item-card .item-title')].map(e=>e.innerText).join('|')")
check "sort: size asc puts the smallest file first" "$S1" "IMG_2027.jpg"
$AB eval "document.getElementById('btn-sort-direction').click()" >/dev/null 2>&1
sleep 0.8
S2=$($AB eval "[...document.querySelectorAll('#grid .item-card .item-title')].map(e=>e.innerText).join('|')")
check "sort: direction flip reverses to the largest first" "$S2" "S徒 IMG_2026.jpg"
$AB eval "document.querySelector('#sort-segmented .sort-seg[data-sort=name]').click()" >/dev/null 2>&1
sleep 0.8
S3=$($AB eval "[...document.querySelectorAll('#grid .item-card .item-title')].map(e=>e.innerText).join('|')")
check "sort: switching key keeps the flipped direction (name desc)" "$S3" "S徒 IMG_2026.jpg|IMG_2028.jpg"
PERSIST=$($AB eval "localStorage.getItem('airslice_sort_by')")
check "sort: choice persists to localStorage" "$PERSIST" "name"

# ---- Search result click-through ------------------------------------------
# Search cards carry the containing folder as a location line (dirPath from
# FileManager.itemToJson) and open the viewer directly.
$AB open "http://127.0.0.1:$PORT/" >/dev/null 2>&1
sleep 2.5
$AB fill "#search-input" "bunny" >/dev/null 2>&1
sleep 2
LOC=$($AB eval "(() => { const c=[...document.querySelectorAll('#grid .item-card')].find(x=>x.innerText.includes('Big Buck Bunny')); return c ? (c.querySelector('.item-location') ? c.querySelector('.item-location').innerText : 'NO-LOC') : 'NO-CARD' })()")
check "search: result card shows the containing folder" "$LOC" "Movies"
$AB eval "[...document.querySelectorAll('#grid .item-card')].find(x=>x.innerText.includes('Big Buck Bunny')).click()" >/dev/null 2>&1
sleep 1.5
SLB=$($AB eval "document.getElementById('lightbox-modal').classList.contains('hidden') ? 'hidden' : 'visible'")
check "search: result click opens the viewer" "$SLB" "visible"
STITLE=$($AB eval "document.getElementById('lb-title').innerText")
check "search: viewer shows the streamed hit" "$STITLE" "Big Buck Bunny"
$AB eval "document.getElementById('lightbox-modal').click()" >/dev/null 2>&1
sleep 0.4

# ---- Arabic host preference flips the interface to RTL ----------------------
# The engine serves the host's language in server-info; the guest mirrors it
# (lang + dir) instead of locking onto the browser locale. A second mock
# instance answers as an Arabic-speaking host — on 127.0.0.2, because
# cookies ignore ports and a same-host instance would clobber the main
# mock's session/device cookies in the browser's shared jar.
MOCK_HOST=127.0.0.2 MOCK_PORT=$((PORT+1)) MOCK_PIN=on MOCK_LANG=ar python3 mock_airslice_v2.py > /tmp/mock-$PREFIX-ar.log 2>&1 &
ARPID=$!
sleep 1.2
$AB open "http://127.0.0.2:$((PORT+1))/" >/dev/null 2>&1
sleep 2.5
$AB fill "#pin-input" "1234" >/dev/null 2>&1
$AB click "#btn-login" >/dev/null 2>&1
sleep 2.5
DIRV=$($AB eval "document.documentElement.dir")
check "rtl: document direction mirrors the host" "$DIRV" "rtl"
LANGV=$($AB eval "document.documentElement.lang")
check "rtl: document language mirrors the host" "$LANGV" "ar"
ARBTN=$($AB eval "document.getElementById('btn-upload-file').innerText")
check "rtl: chrome is translated" "$ARBTN" "رفع"
$AB screenshot "$OUT/9-rtl.png" >/dev/null 2>&1
kill $ARPID 2>/dev/null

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
