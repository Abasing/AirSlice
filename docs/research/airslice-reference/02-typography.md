# 02 — Typography

## Families

- **Guest web**: `-apple-system, BlinkMacSystemFont, "SF Pro Display",
  "SF Pro Text", "Inter", "Segoe UI", system-ui, sans-serif` — native font
  per OS, zero download, identical metrics feel. No webfont embedding.
- **Windows/egui**: egui's default proportional font (Inter embedded);
  CJK/Arabic coverage comes from the fallback chain configured at startup.
  Test with the Arabic guest strings before shipping text changes.
- **Android**: platform default (Roboto/Samsung One) via Material 3
  typography slots; no bundled font.

## Weights (used sparingly)

- 400 body · 500 emphasized body/labels · 600 section titles · 700 display.
  Never below 400; never two weights within one sentence.

## Size ramp + line height

| Role | Web | Android (sp) | egui | Line height |
| --- | --- | --- | --- | --- |
| Display | 28–34 `clamp()` | 28–34 | 26–32 | 1.15 |
| Section title | 20 | 20 | 19 | 1.25 |
| Body | 15–16 | 15–16 | 15 | 1.4 |
| Secondary | 13 | 13 | 13 | 1.35 |
| Label/meta | 11–12, +0.4px tracking | 11–12 | 12 | 1.3 |

Letter-spacing: web body carries `-0.011em` (set on `body`); labels take
positive tracking; numeric readouts use tabular numerals where the platform
supports it (`font-variant-numeric: tabular-nums` on web; `Number` styles
in Compose; monospace for throughput on desktop).

## Scaling rules

1. Web text scales with `clamp(min, vw-based, max)` for display sizes only;
   body sizes are fixed px but the whole page respects browser zoom.
2. Android respects the system font scale — never hardcode `dp` for text;
   layouts must survive 130–200 % (tested with `fontScale` in visual QA).
3. egui uses `pixels_per_point`; all text sizes are logical, never baked
   textures.

## Truncation & multiline

- Filenames: single line, ellipsis **from the middle** where the platform
  allows (middle-truncation keeps extensions visible) — guest grid tiles
  and desktop grid labels; Android uses `TextOverflow.Ellipsis` on one line
  in cards, two lines max in sheets.
- Metadata lines: one line, ellipsis; full text in the detail sheet.
- Never truncate error messages — wrap them (see `16-error-…`).

## Baseline & dynamic content

- Numeric readouts (throughput, counts) right-align and use tabular figures
  so digits don't jitter.
- Buttons with dynamic text keep min-width from padding, not fixed width;
  Arabic expansion (typically +25–30 %) must never clip — verify with the
  bilingual strings in `app/src/main/res/values-ar/`.
- Empty states and headings never all-caps for whole sentences (CJK/Arabic
  have no case; caps English reads as shouting).
