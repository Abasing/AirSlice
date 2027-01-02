# 15 — Media player experience

## Codec honesty matrix (never promise, never black-screen)

| Container/codec | Guest web | Windows (mpv) | Android (Media3+NextLib) |
| --- | --- | --- | --- |
| H.264/AAC | yes | yes | yes (HW) |
| HEVC/10-bit | audio only unless HW decode; **warning shown, not a spinner** | yes (bundled mpv) | yes (HW + FFmpeg fallback) |
| VP9/AV1 | browser-dependent, detected via `canPlayType` | yes | AV1 HW when present, else FFmpeg |
| DTS/AC3/EAC3/TrueHD | browser-dependent (rare) | yes | FFmpeg fallback |
| SRT/ASS/SSA/VTT | VTT native; SRT/ASS converted/burned via player path | mpv (libass) | libass full styling, PGS/DVB bitmaps |

The README's "Known limits" is the user-facing contract: browser HEVC gets
sound-only with an explicit warning; Windows gets full HEVC via mpv;
Android plays HEVC natively. No silent failures — a video that can't decode
explains itself and offers the platform alternative.

## Controls (parity where the platform allows)

- Play/pause, seek (scrub thumbnails optional), speed, aspect/fill, flip/
  mirror, screenshot, PiP (web/desktop where supported), audio track
  picker (web picks server-side for MP4 because Chromium lacks an
  `audioTracks` API — documented; Android switches natively), subtitle
  picker + offset (web has time offset).
- Keyboard: space play/pause, ←/→ seek, ↑/↓ volume, F fullscreen, M mute/
  mirror (context-dependent), S screenshot, Esc exit — same keys on web
  and desktop where sensible (`15`/`10`).

## Continuity

- Resume position per title, saved continuously, restored on open and
  across reconnections (desktop `resume.rs`, Android Media3 position, web
  localStorage keyed by file identity).
- No re-encode, ever: streaming is byte-range off the original file;
  quality = source quality (README contract).

## Live Camera

- Phone camera → H.264 → desktop viewer (OpenH264) with Fit/Fill, mirror
  (default front), torch, rotate (`R`), record to MP4, shared mirror/torch
  state (phone owns, both sides agree), orientation-following, thermal
  bitrate degradation, single-viewer policy with clear messaging.
- Browser sees a JPEG preview tier (H.264 not deliverable over plain HTTP)
  — stated clearly, preview-only.

## Performance

- Time-to-first-frame target <1 s LAN; seek = instant on multi-GB (range
  request); controls never block on the network; buffer health shown, not
  invented.
- No transcoding introduction is permitted by this handbook (product
  decision).
