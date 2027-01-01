# 07 — Microinteractions and feedback

Acknowledge every input **within one frame**; deliver the result when it
arrives; never let the UI lie in between.

## Press & touch

- Guest web: `:active` scale 0.97 + surface step; touch highlight suppressed
  (`-webkit-tap-highlight-color: transparent`) in favor of our own feedback.
- Android: default ripple inside `MaterialTheme` shapes; haptic tick
  (`HapticFeedbackType.TextHandleMove`-class) on commit actions — implemented
  via the haptics setting for copy, server toggle, PIN pad; respects the
  motion/haptics setting.
- Desktop: hover/active visuals in egui; click gives immediate visual state
  change even when the action is async.

## Progress communication

| Operation | Feedback |
| --- | --- |
| Thumbnails load | skeleton tile shimmer → image fade-in 150 ms; no layout shift |
| File listing | progressive rows (NDJSON streaming renders as they arrive) |
| Upload | percent + bytes + ETA, cancel control, error state |
| ZIP batch | indeterminate until size known, then percent |
| Connect | stage text (per `14`), never a bare spinner |

Progress updates throttle: web ~4 Hz DOM writes (no per-chunk reflow),
Android ~4 Hz state emissions, desktop repaint on change only.

## Completion & failure feedback

- Success: state change itself is the feedback (row flips to connected,
  file appears) — plus a light haptic on Android for long operations.
- Failure: inline near the control when local (form error), toast/banner
  when global (upload failed), full-screen state only when the flow is
  dead (session revoked). Every failure text names cause + next action
  (`16-error-…`).

## Empty states

Every list has one: icon-free, one line "what would be here", one line why
it isn't (honest-empty vs permission-limited distinction from the engine
work), one action when applicable. Never an infinite spinner as an empty
state.

## Haptics policy (Android)

- Commit events only: server toggle, PIN entry, copy, approval decision,
  destructive confirm.
- Never on scroll, hover, or passive updates.
- Gated by the user setting AND disabled automatically under battery saver
  (`MotionPreferences`).

## Sound

None. AirSlice is silent; feedback is visual + haptic only.

## Keyboard acknowledgment (web/desktop)

Every control reachable by Tab in DOM order; Enter/Space activate; Escape
closes overlays; `Ctrl+K` opens search (implemented on guest web); player
shortcuts documented in `15`. Focus-visible ring must be visible on every
interactive element (audited in `18-visual-…`).
