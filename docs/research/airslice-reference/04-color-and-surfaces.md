# 04 — Color and surfaces

## Surface hierarchy (dark, primary)

```
#000000  canvas (OLED black — battery + contrast)
  #121214  inset wells (code, drop zones, empty-state art)
    #1C1C1E  surface-1: cards, sheets, player chrome
      #2C2C2E  surface-2: controls, inputs, pills
        #3A3A3C  surface-3: pressed/hover states
```

Depth is communicated by **surface lightness + hairlines**, not stacked
shadows. One shadow token exists (`--shadow-card`) and applies only to
floating chrome (dock, sheet, header when scrolled). Cards-inside-cards are
banned: a card's content sits directly on the card.

## Hairlines

- `--hairline` (9 % white) separates siblings; `--hairline-strong` (16 %)
  marks focusable/focused borders. Borders are 1 px; never both shadow and
  border on the same element unless it floats.

## Accent usage

`--blue #0A84FF` is the single interactive accent: filled buttons, links,
selection, focus outline (70 % alpha, 2 px, offset 2), active nav. Green/
amber/red are **status colors** (connected, pending/approval, error/
destructive) and never decorate.

Status mapping across platforms (consistent semantics, `17-cross-…`):
- connected/streaming → green; approval-required → amber; blocked/error →
  red; recording indicator → amber; camera privacy → red.

## Light theme

The guest and Android apps support light; Windows follows system when
egui's theme switch is wired. Light mirrors the same structure (tokens
inverted: canvas `#F2F2F7`, surfaces step lighter→white, hairlines black
9 %, same accent hue family). Hierarchy rules above are theme-agnostic:
**contrast between adjacent surfaces must be visible in both themes** —
QA inspects both before shipping.

## Transparency

Frosted glass (`backdrop-filter: blur + saturate`) is reserved for the
header and dock over scrolling content; blur radius ≤20 px; a solid fallback
background is always declared (Firefox/older Safari). No glass on nested
controls, no large translucent panels (readability first).

## OLED & battery

True black canvas on OLED saves power; large `#1C1C1E` areas are fine, but
full-white text blocks are avoided (halation) — body text is `--text-1`
with `--text-2` for secondary, sized per `02-typography.md`.

## Review checklist

- New color → token or refused; check in both themes.
- New surface → does it respect the depth ladder?
- New accent usage → interactive vs status (never mixed).
- Contrast: text-2 on surface-1 ≥ 4.5:1; disabled text ≥ 3:1 (12-a11y).
