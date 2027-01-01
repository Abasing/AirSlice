# 10 — Desktop UX (Windows, Rust + egui)

Constraint: AirSlice stays **native Rust/egui** — no Electron/Tauri/webview
(mpv handles what browsers can't). The 2026-12 rebuild (PR #4) applied the
guest design system 1:1; egui implements the look, not HTML.

## Window & chrome

- Seamless dark chrome: `#000` canvas, custom-painted title area with the
  app icon + identity; DWM attributes are called with the exact `u32` types
  the API expects (the cast bug class is documented in the log).
- Min window 720×480; content re-flows at any size; `pixels_per_point`
  honored for high-DPI (all sizes logical, no baked pixel assets except
  icons/textures scaled once).

## Island dock & navigation

- The dock is the primary switcher (Library / Connect / Live Camera /
  Settings), centered floating pill, `--surface-1` body, hairline, card
  shadow, 300 ms spring slide between active segments — click targets are
  measured, not eyeballed (the selftest harness clicks pill centers:
  `desktop/fixtures` + `desktop-visual.yml`).
- Keyboard: `Ctrl+K` search, `F11` fullscreen, `Esc` exits
  overlays/fullscreen, player keys per `15`; focus traversal order is
  layout order; all controls have egui `sense` + tooltips.

## Content surfaces

- Library grid: measured tile sizes (160–220 logical), lazy thumbnail
  decode on worker threads (never in `update()`), thumbnails cached and
  invalidated by file mtime; long filenames middle-truncate with tooltip.
- Connect screen: discovered devices as rows (name, address, status color
  per `04`), one primary Connect action, Live Camera shortcut per device.
- Settings: rows with switches (Fluent-style surface hierarchy, Apple-HIG
  tokens), instant apply, persisted via `desktop/src/settings.rs`.

## egui performance rules

1. **No blocking calls in `update()`** — network, disk, decode all live on
   worker channels; UI reads latest snapshot.
2. Repaint on demand: `request_repaint` only when state changed; idle
   windows don't burn CPU (verified in the visual workflow).
3. Texture management: images uploaded once, texture handles cached; no
   per-frame uploads (thumbnail cache hits avoid GPU churn).
4. Scroll areas: virtualized lists for >100 items; clip rectangles set so
   no stray paint escapes.
5. No unnecessary repaint loops from animation timers — animations tick
   while active only.

## Platform integration

- Windows installer + portable zip both ship from CI, self-contained
  (mpv/OpenH264 bundled), theme-matched; no registry writes; app data under
  `%APPDATA%/AirSlice`.
- File dialog, taskbar progress, jump list remain native where wired;
  errors surface as dialogs, never console-only.

## Verification

`desktop-visual.yml` builds the app and runs the fake-camera + click-
harness selftest on every push; screenshots land in `docs/screenshots/`.
Manual QA at 100 %/125 %/150 % scaling, small window, light/dark.
