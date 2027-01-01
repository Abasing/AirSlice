# 12 — Accessibility

## Contrast

- Body text `--text-1` on any surface: ≥7:1. Secondary `--text-2` on
  surface-1: ≥4.5:1. Meta `--text-3` only for non-essential decoration.
- Accent-on-fill: white on `#0A84FF` ≥3:1 for large/bold; buttons ≥44 px
  tall count as large text (3:1), labels inside pills use white 700.
- Status colors always pair with **text or icon**, never color alone
  (green "Connected" dot also says "Connected").

## Keyboard & focus (web + desktop)

- Full Tab traversal in DOM/egui order; `:focus-visible` ring on web
  (2 px blue, offset 2), egui paints focus outline on widgets.
- Escape closes topmost overlay; dialogs trap focus and restore it on
  close; skip-to-content link on the guest page for long lists.
- Shortcuts never shadow browser/system (no bare single letters except in
  the player, where they're documented; `Ctrl+K` for search).

## Screen readers

- Web: semantic landmarks (`header/nav/main`), `aria-live="polite"` on
  connection status + upload progress, `role="dialog"` + labels on modals,
  icons get `aria-label`s or `aria-hidden` when decorative; filenames are
  real text, not images.
- Android: contentDescription on every actionable; state changes announced
  (`liveRegion` on connection status); Touch targets ≥48 dp; TalkBack
  order matches visual order.
- Desktop: egui widgets carry names for its accesskit integration; window
  title reflects screen.

## Dynamic type & scaling

- Web: page zoom 200 % test, `clamp()` display type, no fixed-height text
  containers (rows grow).
- Android: fontScale 1.3/2.0 QA (settings rows expand, chips wrap/scroll,
  no clipped labels — the flagship hardening pass covered this).
- Desktop: `pixels_per_point` 1.25/1.5 QA.

## Motion & haptics

`prefers-reduced-motion` + the Android `MotionPreferences` gate collapse
animation (per `06`); haptics are optional and off by default under battery
saver.

## Media accessibility

- Player controls reachable by keyboard; captions/subtitles rendered
  through the platform path (web: ArtPlayer VTT; Android: libass);
  subtitle size scaling follows text scale.
- PiP keeps controls accessible; `aria-label`s on player buttons.

## Verification

Guest web a11y spot-checks run with the mock + headless browser (focus
trap assertions exist in the test scripts); Android QA at fontScale 2.0 and
with TalkBack on the main flows is on the manual checklist (not automatable
in CI) — anything not automatable is stated honestly in release notes.
