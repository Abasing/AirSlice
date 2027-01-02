# 00 — Product philosophy

AirSlice is a local-network media and file ecosystem: the phone hosts, the
world watches — in a browser, in the native Windows app, or in the Android
app itself. It must feel like **one product with three native accents**, not
three applications.

## The feel standard

- **Alive, not decorated.** The UI communicates state continuously: a device
  appearing is announced by motion, a transfer shows real bytes and
  throughput, a connection shows its actual stage. Animation never happens
  for its own sake; every animation maps to a state transition.
- **Honest.** No fake progress, no invented percentages, no spinner where we
  should say what failed. HEVC-in-browser says "sound only, no picture"
  instead of spinning. An empty folder says why it is empty (permission vs
  truly empty) — implemented in the engine, not the docs.
- **Immediate.** Press feedback lands on the first frame (scale/ripple),
  even when the operation behind it takes seconds. Nothing waits on the
  network before acknowledging the user.
- **Continuing, not restarting.** Reconnects resume: browsing state is kept,
  playback resumes at position, sessions survive Wi-Fi hiccups through
  cache-first resilience (implemented in the guest client and host engine).
- **Native accents.** Windows obeys Windows conventions (keyboard, DPI,
  Fluent-adjacent chrome), Android obeys Android (Material 3, insets,
  predictive back, haptics), the browser obeys the web (focus rings, native
  scrollbars, PiP). Shared semantics, native implementation.

## Non-negotiables

1. Streaming stays byte-range off storage; multi-GB files never load whole
   into memory (phone or PC).
2. The original file is never re-encoded. Playback limitations are
   explained, not hidden.
3. Security surface stays tight: PIN/approval pairing for everything, no
   unauthenticated route that reveals user data (the `/api/storage` gate and
   the blocklist work established this).
4. A change lands only with its verification: mock-driven browser test,
   screenshot, or CI selftest — plus the docs updated.

## Judging a change

Before merging, ask: does the surface still feel alive, honest, immediate?
Does it speak the same design language as the other two surfaces? Did we
look at the rendered result, not just the diff?
