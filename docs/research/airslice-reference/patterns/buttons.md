# Patterns — Buttons

State set per `05`. Recipes:

## Primary (one per view region)
Web: `.btn-primary { background:var(--blue); color:#fff; height:44px;
border-radius:12px; font-weight:600; }` pressed: `--blue-deep`.
Desktop: accent fill, hover lighten, pressed deepen. Android: filled
`Button` from Material theme.

## Secondary
Surface-2 fill + hairline; text-1; pressed surface-3. Used for everything
that isn't the screen's one primary verb.

## Destructive
`--red` fill; always behind a confirm dialog; haptic on Android confirm.

## Icon buttons
≥44×44 hit area with 20 px glyph (web) / 48 dp (Android); tooltip/title
required (desktop tooltip mandatory); aria-label required; destructive
icon-only is banned.

## With states
- loading: spinner swaps the label, width kept (no layout jump), control
  stays interactable (click cancels where cancel exists).
- disabled: 38 % opacity, pointer-events none; reason via tooltip when
  non-obvious.
- After press: no dead time — either the UI changes immediately or a
  progress channel appears (`patterns/loading-and-progress.md`).

## Keyboard
Enter/Space activate (web); Space activates focused control; desktop Enter
activates the default button of a dialog.

## Don't
- No ghost/bordered-on-borderless mixes in one toolbar (pick one family).
- No button-within-button (card CTA rows are flat rows, not nested).
