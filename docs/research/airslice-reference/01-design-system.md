# 01 — Design system

The **guest web client is the reference implementation**
(`app/src/main/assets/web/style.css`). Windows (egui) and Android (Compose)
port these semantics; when a value conflicts, the guest web values win unless
the platform forces a deviation (documented in `10`/`11`).

## Token sheet (as implemented)

### Color — dark (primary theme)

| Token | Value | Use |
| --- | --- | --- |
| `--bg-oled` | `#000000` | page canvas |
| `--surface-1` | `#1C1C1E` | cards, sheets |
| `--surface-2` | `#2C2C2E` | controls, inputs |
| `--surface-3` | `#3A3A3C` | pressed/hover surfaces |
| `--surface-deep` | `#121214` | wells, code, inset areas |
| `--hairline` | `rgba(255,255,255,.09)` | borders, separators |
| `--hairline-strong` | `rgba(255,255,255,.16)` | focused borders |
| `--blue` | `#0A84FF` | primary accent, links, selection |
| `--blue-deep` | `#0071E3` | pressed accent |
| `--green` | `#30D158` | success / connected |
| `--amber` | `#FF9F0A` | warning / partial |
| `--red` | `#FF453A` | error / destructive |
| `--text-1` | `#FFFFFF` | primary text |
| `--text-2` | `#8E8E93` | secondary text |
| `--text-3` | `#636366` | tertiary/meta text |

(iOS system palette. Light theme mirrors with the same structure — tokens
only, no per-component hex. Event/status colors are semantic: never reuse
`--red` for "recording" aesthetics; recording is amber.)

### Geometry

| Token | Value | Use |
| --- | --- | --- |
| `--radius-card` | `16px` | cards, thumbnails, dialogs |
| `--radius-sheet` | `24px` | bottom sheets, modals |
| spacing scale | 4 / 8 / 12 / 16 / 24 / 32 | all margins/paddings |
| touch target | ≥44 px (guest), ≥48 dp (Android), ≥24 px egui + padding | minimum |

### Motion

| Token | Value | Use |
| --- | --- | --- |
| `--ease-spring` | `cubic-bezier(.22,1,.36,1)` | entrances, sheets, transitions |
| durations | 150–250 ms (controls), 300 ms (sheets/screens) | fast-out, no slow-ins |
| reduced motion | `prefers-reduced-motion` → durations ~0, fades only | global override |

### Elevation & z-index

Shadows are single-token (`--shadow-card: 0 14px 32px rgba(0,0,0,.65)`) and
only on floating surfaces. Z-order is a fixed scale: `--z-header:20`,
`--z-floating:30`, `--z-modal:40` — nothing else stacks arbitrarily; the
dock/PIN-submit occlusion bug class is banned by construction.

## Platform mappings

- **Windows/egui**: `visuals` derive from the same values — window bg
  `#000`, panels `#1C1C1E`, widget hover `#2C2C2E`, selection `#0A84FF`
  at 32 % alpha, corner radius 16 on cards/6 on controls, one easing curve
  in the animation helper. No per-widget color invention.
- **Android/Compose**: colors via `Color(0xFF...)` mirroring the table
  inside a single `AirSliceTheme` file; shapes use 16/24 dp; motion uses
  `tweenSpec(150..300, easing = CubicBezierEasing(0.22f,1f,0.36f,1f))`;
  haptics per `11-android-ux.md`.

## Type ramp (summary; details in `02-typography.md`)

Display/hero ~28–34px, section title ~20, body 15–16, secondary 13,
meta/label 11–12 with increased tracking, all `clamp()`-scaled on web;
`sp` with dynamic-type support on Android; `TextStyle` points on desktop.

## Governance

- New values never appear inline; they join the token sheet or are refused.
- The `theme_token_pass.py` / `theme_white_pass.py` dev-tools check token
  consistency in the web assets — run them after style changes.
- A cross-platform change = guest web first, then egui, then Compose, in
  one commit series so the system never forks.
