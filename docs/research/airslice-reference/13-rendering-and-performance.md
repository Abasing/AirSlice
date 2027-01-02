# 13 — Rendering and performance

Measure first; optimize only what a number justifies.

## Baselines (as measured / targeted)

| Metric | Baseline | Target |
| --- | --- | --- |
| Guest page first paint | served from phone, single HTML+CSS+JS | <400 ms LAN |
| Time to first thumbnail | on scroll into view | <300 ms LAN |
| Video start (byte-range) | instant scrub on multi-GB | <1 s to controls |
| Desktop UI idle CPU | egui repaint-on-demand | ~0 % idle |
| Phone memory during 10 GB stream | flat (streaming) | bounded buffers |

## Guest web

- One HTML, one CSS, one JS (no build step, no framework); ArtPlayer as the
  single vendor file. DOM updates batched: listing renders incrementally
  from NDJSON chunks (progressive rendering, not wait-for-all).
- Thumbnails: lazy + async decode, LRU memory cache, in-flight dedupe,
  cancellation on scroll-away; server serves downsampled WebP (2–16 KB)
  via the CRLF-correct keep-alive path (the root-cause fix that made small
  responses survive the 16 KB patcher buffer).
- Event handlers delegated per list container (not per-tile listeners);
  IntersectionObserver drives preloading of neighbors.
- Long tasks avoided: sort/filter on requestIdleCallback for >1k rows;
  no layout thrash (batch reads then writes).

## Android

- Compose stability: immutable data classes for grid items, `key()` on
  lazy items, no unstable lambdas per item (method refs).
- Thumbnail pipeline: LRU + in-flight dedupe + cancel + downsampled decode
  (same pattern as web), Coil-free to keep dependencies minimal.
- Playback: platform decoder first, FFmpeg fallback only when needed;
  foreground service owns the streaming server; no work on main thread.

## Desktop (egui)

- Worker channels for FS scans, thumbnail decode, network; UI updates on
  latest snapshot only.
- Thumbnail textures cached by (path, mtime); decode at display size ×DPI,
  never full-res upload.
- Repaint scheduling: active animation/request only; verify with the
  visual harness that idle CPU ≈ 0.

## Networking efficiency

- Byte-range streams with bounded buffers; no whole-file reads (desktop
  host engine streams from disk, phone serves via NIO zero-ish-copy).
- Keep-alive with correct CRLF framing + `finishRequest()` drain safety
  net; regression tests lock this (`harness_*.js`, JUnit in the engine).
- Poll intervals: approval polling backs off; no fixed 100 ms loops.

## Profiling hooks available

- Chrome DevTools performance + coverage (mock server), Android
  `LayoutInspector`/`perfetto` on device (manual), desktop `--debug` paint
  rectangles (egui debug overlay) in local builds.
