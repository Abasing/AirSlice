# 06 — Animation and motion

Motion exists to **explain state changes**. If removing an animation loses
no information, delete the animation.

## The one easing

`--ease-spring: cubic-bezier(0.22, 1, 0.36, 1)` — decelerating "arrive"
curve. Entrances 250–300 ms, exits 150–200 ms (exit faster than enter).
Press feedback is **instant** (no duration): scale to 0.97 on press, release
springs back 150 ms.

## Canonical durations

| Interaction | Duration |
| --- | --- |
| Press/hover feedback | 0 (press) / 120–150 ms (release) |
| Checkbox/radio/toggle | 150 ms |
| Chip selection slide | 200 ms |
| Sheet/dialog enter/exit | 300/200 ms |
| Screen navigation transition | 250–300 ms |
| Connection stage change | 250 ms crossfade |
| Thumbnail into playback | 300 ms shared-element feel |

Never exceed 400 ms for UI motion; long operations show **progress**, not
longer animations.

## Interruption discipline

All animations are **state-driven, not scripted sequences**: value driven by
the state (Compose `animate*AsState`, web CSS transitions on class changes).
Rapid tapping must never queue or restart sequences — the last state wins
immediately. Avoid JS `setTimeout` choreography; the dock/sheet rework
switched to class-toggled CSS transitions for exactly this reason.

## Enter/exit patterns

- Sheets: slide from bottom edge + fade, backdrop fades 200 ms; exit
  reverses; no bounce.
- Dialogs: scale 0.96→1 + fade 200 ms.
- Screen navigation (Android): slide-follow for forward, slide-reverse for
  back; predictive-back animates the outgoing screen per Material 3.
- Grid items: appear with 150 ms fade + 8 px rise, staggered ≤40 ms per
  index, capped at 5 staggers (long lists skip staggering).

## Reduced motion

`prefers-reduced-motion: reduce` (web) and system settings (Android:
`Settings.Global.ANIMATOR_DURATION_SCALE == 0`, exposed through the
`MotionPreferences` runtime gate; battery-saver also gates motion) collapse
all durations to ~0 **while keeping immediate feedback** — opacity steps
instead of slides, no parallax, no scale. This is implemented as a global
override in `style.css` and the Compose gate; any new animation must be
written so the override reaches it.

## Frame pacing & cost

- Animate only `transform`/`opacity` on web (compositor-only); animating
  `width/height/top/left` is a bug.
- Android: animate derived state via Compose animations (no per-frame
  recomposition of unrelated trees); avoid animating `Modifier.offset`
  read-backs.
- egui: drive continuous animations from a repaint schedule, not a
  full-rate loop; idle UI must not repaint (see `13-rendering-…`).

## Interrupted-motion rule

If a transition can be interrupted mid-flight (user navigates away, sheet
dragged), the exit must start from the **current** interpolated position,
not the origin. CSS transitions and Compose `animate*AsState` give this
for free; custom spring code must read the current value first.
