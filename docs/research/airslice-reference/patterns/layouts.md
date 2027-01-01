# Patterns — Layouts

Layout families (from `datasets/04` review) used in AirSlice, one recipe
each:

## Media grid (guest browse, desktop library)
Web: `display:grid; grid-template-columns:repeat(auto-fill,minmax(150px,1fr)); gap:12px;`
tile = cover-cropped thumbnail + 2-line label block. Desktop: measured
columns, virtualized when >100 items. Android: `LazyVerticalGrid(GridCells.Adaptive(150.dp))`.

## Status deck (host home)
One hero card (server state, address/QR entry) + device section + activity
section, vertical flow, 16 px rhythm, sections never nested in cards.

## Two-pane browser (desktop wide)
List pane (min 280 logical px, resizable) + detail pane; collapse to single
pane + back stack under 900 px width.

## Detail sheet (player metadata, file details)
Bottom sheet (web/Android) or side drawer (desktop): title, meta rows,
actions; max-height 85 %, scrollable body, sticky action bar.

## Settings list
Grouped rows: label + control trailing, description line under label;
56–72 px rows; section headers; no cards inside.

## Connect/pair screen
Single column, QR dominant, PIN entry beneath, approval list appended as
cards; nothing else competes.

Rules: 4/8/12/16/24/32 spacing only; safe insets one owner per edge;
overflow = wrap → scroll → adaptive (`03`).
