# Patterns — Transitions

All transitions are state-driven and interruptible (`06`). Recipes:

## Sheet (bottom, web/Android)
Enter: translateY(100%→0) 300 ms spring ease + backdrop fade 200 ms; drag
to dismiss (velocity + translation ≥ 1/3 dismisses); exit reverses from
current position. Focus moves in on enter, restores on exit.

## Dialog
Scale 0.96→1 + fade 200 ms; backdrop 150 ms; exit 150 ms. No bounce.

## Screen navigation
Android: forward slide-follow (240 ms), back slide-reverse; predictive
back animates the live screen. Web: view swap with 250 ms fade + 8 px
rise; the target's scroll resets only when context changes (folder nav
keeps list scroll on back via history state).

## Grid item appear
150 ms fade + 8 px rise; stagger 40 ms; cap 5 staggers (long lists skip);
reduced motion → opacity only.

## Photo viewer open
Thumbnail → viewer shared-element feel: start from the tile rect, expand
300 ms spring; close reverses into the tile when visible.

## Connection stage change
Crossfade stage text 250 ms; status color transition 200 ms; the connect
card height animates with content (animateContentSize, Android).

## Dock / segmented switching
Active indicator slides to the new segment 200 ms spring; icons crossfade
— the dock redesign's signature motion.

## Theme change
Colors transition 150 ms (web: `transition: background-color .15s` on
surfaces; Android: no animation across theme switch — instant is correct).

## Don't
- Enter animations on screens users reach via back (back is a return, not
  an arrival).
- Transition on `height`/layout properties on web.
- Queued transitions after rapid navigation (last state wins instantly).
