# 09 — Responsive web design (guest)

Reference: `datasets/01-webui.md` (viewport-paired rows) — the same page is
verified at 360 / 768 / 1280 px before any guest change ships.

## Breakpoints (behavior-driven, not device-driven)

| Range | Behavior |
| --- | --- |
| <480 px | single column browsing, dock becomes bottom bar, header collapses to title + menu; grid 2 columns for media |
| 480–767 px | 2–3 columns; sheets full-width; filters chip-row scrolls |
| 768–1099 px | 3–4 columns; side-by-side list+preview where applicable |
| ≥1100 px | 4+ columns; hover affordances (checkbox on tile, tooltips); dock centered floating |

Viewport units: `100dvh` (not `vh`), `env(safe-area-inset-*)` respected on
header/dock — mobile browsers with dynamic toolbars must not clip the dock.

## Layout invariants (checked in QA)

1. Dock never overlaps the last grid row: content bottom-padding equals
   dock height + safe inset (the dock-redesign work established this).
2. Modal/dock z-order: `--z-modal (40) > --z-floating (30) > --z-header
   (20)`; PIN submit always above dock (fixed via z-token scale).
3. No horizontal scroll at any width ≥320 px (body `overflow-x: hidden` is
   a guard, not a fix — the layout must genuinely fit).
4. Text never clips buttons at 200 % browser zoom / font scale.
5. Touch targets ≥44 px at every width (pointer coarse vs fine is detected
   for hover-dependent affordances: hover-only features get touch
   equivalents — long-press → context menu on mobile web).

## Media & performance

- Thumbnails: `loading="lazy"` + `decoding="async"`, sized by grid
  container (no reflow on load), `object-fit: cover`.
- Images request server-downscaled variants (thumbnail pipeline) — full
  files load only in the viewer.
- Animations respect `prefers-reduced-motion` (global override in
  `style.css`).

## Testing loop

`scripts/dev-tools/mock_airslice_v2.py` + headless browser at the three
widths; screenshots archived under `docs/screenshots/`; CI desktop-visual
workflow covers the Windows side. Regressions in width-specific behavior
get a screenshot diff before/after in the PR description.
