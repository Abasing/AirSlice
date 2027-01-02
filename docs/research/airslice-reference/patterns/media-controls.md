# Patterns — Media controls

Layout per `15`; recipes per platform:

## Guest web (ArtPlayer)
- Chrome: bottom gradient only under the control bar (no full-frame
  gradient); controls 48 px touch-safe; auto-hide after 3 s idle while
  playing, always visible when paused/interacting.
- Buttons: play/pause · seek ±10 s (touch) · speed · audio (server-picked
  for MP4) · subtitle + offset · aspect/fill · flip · screenshot · PiP ·
  fullscreen. Keyboard per `15`.
- HEVC warning banner replaces the video area (not a modal): "Sound only —
  your browser can't decode this video" + desktop-app hint.

## Android (Media3/NextPlayer)
- Player sheet: decoder switch (Auto/HW/SW/FFmpeg), audio + subtitle
  pickers (embedded + sidecar), speed, aspect; gestures: double-tap seek,
  swipe for brightness/volume; PiP via plain Activity state.
- Keep the engine switch honest — the UI reflects which decoder actually
  rendered the last frame where the engine exposes it.

## Desktop (mpv)
- Transport bar auto-hides with the cursor; timeline shows buffered range;
  Esc exits fullscreen; F fit/fill, M mirror (camera), Space pause,
  ←/→/↑/↓ seek/volume; the bar never blocks the picture when idle.

## Live Camera viewer
Full-bleed black canvas, aspect preserved; controls pill auto-hides;
Fit/Fill, Mirror, Torch, Rotate (`R`), Record (`C`, amber dot while
active), Switch (`S`); single-viewer policy message when occupied.

## Continuity
Resume prompt when a saved position exists ("Resume 12:41?") — never
auto-jump silently; position saved continuously during playback (all
platforms).

## Don't
- Controls inside the video's safe area on notched screens (insets).
- Custom volume sliders that fight the platform's hardware keys.
- Modal popups inside the player for non-fatal notices (banners only).
