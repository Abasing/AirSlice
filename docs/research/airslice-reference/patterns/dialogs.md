# Patterns — Dialogs

Sizing per `03` (max-width 420–480 px web, radius 24 sheets / 16 dialogs).

## Web recipe
- `role="dialog" aria-modal="true"`, focus trapped (Tab cycles inside),
  focus restored to invoker on close; Escape + backdrop click close
  (except destructive confirms: buttons only).
- Enter = 250 ms scale+fade in, exit 200 ms; body scroll locked while open
  (class on `body`), scrollbar width compensated to avoid layout shift.
- The PIN modal keeps z above the dock (`--z-modal`); the submit button is
  inside the dialog, never beneath floating chrome (historical bug).

## Android recipe
- `AlertDialog` for confirms (destructive in `--red`); `ModalBottomSheet`
  for pickers/pairing; predictive back dismisses; keyboard insets
  respected (IME pushes the sheet, never under it); no stacked modals
  deeper than one.

## Desktop recipe
- egui modal area: dim backdrop, centered panel; Esc closes; Enter
  confirms; focus on the primary control; the window resizes gracefully
  (panel re-centers, never clips).

## Content rules
- Title = the decision ("Approve Pixel 9?"), body = consequences, actions
  = verbs ("Approve", "Not now") — never "OK/Cancel" for meaningful
  choices.
- Destructive confirm repeats the object name ("Remove 3 files?").
- One primary action per dialog, styled per `patterns/buttons.md`.

## Don't
- Dialog chains (max 1 decision per overlay; sequences go to a sheet
  flow).
- Dialogs inside dialogs on web/desktop.
- Toasts that require acknowledgment of multiple stacked toasts — toast
  queue replaces, not stacks.
