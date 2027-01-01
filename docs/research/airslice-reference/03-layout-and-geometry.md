# 03 — Layout and geometry

## Spacing scale

4 / 8 / 12 / 16 / 24 / 32 (px on web, dp on Android, logical points in
egui). Nothing else. Half-steps (6, 10) are errors; where they seem
necessary the component is over-stuffed.

## Component sizes

| Component | Size |
| --- | --- |
| Dock pill (guest) | height ≥44 px, icon 20 px, gap 8 |
| Header height (guest) | 56 px content + safe-area padding |
| Card (media tile) | width from grid, aspect from media, label block 40–56 px |
| Sheet (guest/Android) | max-height 85 % viewport, drag handle, 24 radius |
| Dialog (web/desktop) | max-width 420–480 px, padding 20/24 |
| Settings row (Android) | 56–72 dp |
| Desktop grid tile | 160–220 px logical, fluid columns ≥140 |

## Grid behavior

- Guest media grid: `repeat(auto-fill, minmax(150px, 1fr))` with 12 px
  gutter; collapses to 2 columns at 360 px, list rows below 480 px for
  browse results when tiles would be <120 px wide.
- Desktop grid: measured columns (`tile_min = 160`), re-flow on resize,
  scrollbar-aware width (never clip under the bar).
- Android: `LazyVerticalGrid` with `GridCells.Adaptive(150.dp)`.

## Constraints & overflow

1. Every scrollable region owns its scroll: no nested scroll traps; the
   header/dock stay fixed while content scrolls under them.
2. Overflow is solved by **wrapping → scrolling → adaptive layout → content
   priority**, never by shrinking controls below minimums.
3. Long filenames/paths: middle-truncate, tooltip/ sheet shows the full
   string; row heights grow in lists, never in grids.
4. Bidi: Arabic labels keep LTR numerals inside RTL runs (`dir="auto"` on
   web; `unicodeWrap` on Android); icons don't mirror inside directional
   rows unless semantic (back/forward).

## Safe areas & insets

- Guest: `env(safe-area-inset-*)` on header/dock; `100dvh` not `100vh`.
- Android: edge-to-edge enforced; WindowInsets consumed per-screen
  (status bar under transparent header, nav bar above the dock); no
  `Modifier.statusBarsPadding()` double-padding — one owner per inset.
- Windows: window chrome handled by the seamless title area; content never
  extends under resize borders.

## Dialogs & sheets sizing

- Web: max-width `min(480px, calc(100vw - 32px))`, centered, radius 24,
  close on backdrop + Escape, focus trap.
- Android: bottom sheet for pickers/confirm flows, dialog for destructive
  confirmations; predictive-back dismisses, never commits.
- Desktop: modal area inside the window, Esc closes, focus returns to the
  invoker.
