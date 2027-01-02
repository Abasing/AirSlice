# Dataset 05 — justmalhar/fluent-dev

- Hub id: `justmalhar/fluent-dev` · License: MIT · Size tag: 1K<n<10K
  (card states 1,646 examples) · Downloads at review: ~170
- Splits: `default/train`, `default/validation`. Probed live; two full
  samples dumped to `/tmp/hf_research/justmalhar_fluent-dev/` via
  `scripts/dev-tools/hf_samples.py`.

## Row schema (verified)

`instruction` (screenshot-to-code prompt with a description line),
`image` (base64 JPEG preview), `code` (self-contained HTML+CSS), `filename`
(`<author>_<adjective>-<animal>-<n>.html` — Uiverse.io provenance),
`category` (Buttons, Toggle-switches, …), `tags`, `colors` (hex palette),
`description`.

## What the examined examples show

1. `shadowfax29_dull-deer-65` — a moon/sun **toggle switch**: 3-line HTML
   (`label.switch > input[checkbox] + span.slider`), CSS transition of
   track + knob colors, palette `#2196f3/#000/#ff0/#fff`. Key technique:
   the entire state change is one class/checked attribute + transitions on
   two surfaces — no JS in the control.
2. `vinodjangid07_clever-bird-35` — a compact **download button** with a
   hover-revealed arrow icon: SVG sized in `em` (`height="1em"` so the icon
   scales with font), light→dark theme transition on hover, palette
   `#d6d6d6/#fff/#464646/#333/#ebebeb`. Key technique: icon metrics tied to
   font size; hover changes one background var and translates the glyph.

## Reusable techniques → AirSlice

1. **CSS-only state transitions** for switches/toggles (checked attribute
   + transition): the guest web UI's switches and the Windows toggle rows
   animate state through a single property change — interruptible and
   reduced-motion-safe, never a scripted animation.
2. **Icons sized in `em`**: glyph metrics follow typography, which is how
   the guest header and dock icons stay aligned across clamp() type
   scaling; adopt `1em`/`1.2em` sizing rules for inline SVG.
3. **Palette discipline per component**: each Uiverse sample declares its
   palette; AirSlice's rule is stricter — components may only reference the
   global tokens (`--blue`, `--surface-2`, `--hairline`), never raw hex.
   The dataset's `colors` field is a reminder that component palettes must
   reconcile with the system palette at adoption time.
4. **Fluent-style surfaces evaluated, not copied**: the dataset is
   Fluent-flavored, but AirSlice keeps its Apple-HIG-derived dark system;
   what transferred is the surface-hierarchy idea (page < card < control)
   and state coverage (hover/active/focus/disabled on every control).

## Anti-patterns (do NOT copy)

- Gimmick motion (sun/moon theatrics, bounce loops) — AirSlice motion is
  state-driven only.
- Per-component invented palettes/gradients that fight the theme.
- HTML structure without states (no focus/disabled styling) — every
  AirSlice control ships the full state set.

## Applicability per platform

- Guest web: direct (CSS patterns).
- Windows: surface/state hierarchy; implement in egui idioms.
- Android: state coverage rules; implement in Compose.

## License/attribution

MIT. Samples derive from Uiverse.io community entries — pattern reference
only; do not copy code or authors' artwork into AirSlice.
