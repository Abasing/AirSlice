# 05 — Components and controls

Every interactive control ships with its **complete state set**:

| State | Visual rule |
| --- | --- |
| default | base token |
| hover | surface step lighter (+1 step), 120 ms |
| pressed | surface-3 or scale 0.97 (guest/Android) |
| focus-visible | 2 px `--blue` outline, offset 2 (web), focus ring (Compose), egui outline |
| disabled | 38 % opacity, no pointer events, cursor default |
| loading | spinner replaces label OR progress on the control itself; control stays put |
| selected | accent fill or check, announced to a11y tree |

Missing states are defects. The Fluent-dev dataset review (`datasets/05`)
informed this table: components without disabled/focus styling were the
dominant quality gap in that corpus.

## Component inventory & rules

### Buttons
- Primary: accent fill, white text — **one per view region**.
- Secondary: surface-2 + hairline.
- Destructive: `--red` fill, confirm dialog, haptic on Android.
- Min height 44 px (web), 48 dp (Android), 28 px logical (egui, plus
  padding to hit ≥32 effective).

### Pills / chips (dock, filters, device-limit chips)
- Icon 20 px + label 13 px; horizontal scroll when overflow (no wrap on the
  dock); selected = accent tint + accent text, unselected = surface-2.
- `SlidingChipRow` on Android is the reference for sliding selection.

### Inputs (PIN, rename, search)
- Label above (never placeholder-as-label), helper text below, error text
  in `--red` with the cause (see `16`), clear (×) affordance, submit
  disabled until valid, Enter submits, autocomplete=off on PIN.

### Cards / tiles (media grid)
- Thumbnail (aspect-preserved, cover crop), name row (middle-truncate),
  meta row (size · duration) in `--text-2`; selection checkbox only on
  hover/long-press to keep the default view clean (guest grid behavior).

### Lists & rows
- 56–72 px rows, 16 px gutters, leading icon 24 px, trailing action ≤1 per
  row (more goes to long-press/context menu); sticky headers only where
  sections exist (settings groups).

### Sheets & dialogs
- See `03-layout-and-geometry.md` sizing; enter/exit per
  `patterns/transitions.md`; focus trapped, return on close.

### Switches / toggles
- CSS-checked transition or Compose `Switch`; label + optional description;
  state announced; haptic tick on Android change (per `11`).

### Tooltips & badges
- Desktop: hover tooltip 400 ms delay, Esc/hide on scroll. Web: `title`
  only for non-critical hints. Badges are counts (device count, transfer
  queue) and never decorative.

## Anti-requirements

- No fake links, no decorative "cards" wrapping single texts, no icon-only
  destructive actions, no icon-font emoji glyphs (the emoji-census work
  removed these) — icons come from the platform icon set (Material
  Symbols on Android via `material-icons-extended`, custom SVG set on web).
