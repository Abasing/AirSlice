# 11 — Android UX (Kotlin + Compose)

Constraint: stays fully native (no webview). Host and guest share one APK;
NextPlayer engine (Media3 + NextLib) owns playback.

## Material 3 & system behavior

- Edge-to-edge enforced on Android 15/16 flagships; insets owned per-screen
  (header draws under status bar; dock/sheets clear the nav bar; no double
  padding — one consumer per inset, validated in the flagship work).
- Predictive back: overlays animate out, pops never commit destructive
  actions; back closes sheet → dialog → folder → screen in `08`'s order.
- Gesture nav: content extends under the gesture bar; buttons keep ≥48 dp.
- Dark/light from system; tokens mirror `01-design-system.md`.

## Compose conventions

1. State hoisting: screens take state classes + lambdas; no business logic
   in composables; `HomeViewModel`-style ViewModels hold host state.
2. `LocalView.current` and similar composables are read **only in
   composable context** — never inside onClick lambdas (CI-caught bug
   class; the LocalView regression burned a CI cycle and is now a review
   gate).
3. Coroutines: `ensureActive()` only on a `CoroutineScope` receiver;
   lifecycle-aware collection (`repeatOnLifecycle`); no GlobalScope.
4. Motion: `animate*AsState` with the shared easing
   `CubicBezierEasing(0.22f, 1f, 0.36f, 1f)`; durations per `06`.
5. `AnimatedVisibility` inside `Row` needs the fully-qualified
   `androidx.compose.animation.AnimatedVisibility` import (historical trap).

## Touch & haptics

- Ripple on everything tappable; press scale per `06`; haptics gated by
  the haptics setting + battery saver (`MotionPreferences`).
- Long-press opens the context menu (rename/share/remove) with
  `combinedClickable`; no swipe-to-delete on destructive items without a
  confirm.

## Host-side specifics

- Server toggle gives immediate switch state + persistent notification
  with Stop; the notification never lies about the server state.
- QR pairing sheet: QR + PIN + "approve" list; 1-tap approval; paired tabs
  never re-prompt (approval-poll reset work); device limit enforcement
  surfaces a clear "vault is full" state with per-device action.
- Device audit: past devices with localized, color-coded event labels —
  same semantics as RecentActivity (shared `NameDialog`).

## Guest-side specifics

- Browse screen: filter chips (All/Video/Photo/Audio/Docs) horizontally
  scrollable (`SlidingChipRow`), grid thumbnails with LRU loader,
  preloading of neighbors, photo viewer with enter/exit transitions.
- Player: NextPlayer sheet exposes decoder switch (Auto/HW/SW/FFmpeg),
  audio/subtitle pickers, speed/aspect — per `15`.

## Lifecycle & reliability

- Foreground service keeps host alive; camera streaming continues with the
  app backgrounded; rotation doesn't drop sessions (state in ViewModel,
  not activity).
- Process death preserves: pairing state, resume positions (per-title,
  Media3 `PositionInfo`), filter selection.
- Doze/network transitions: reconnection per `14-networking-…`.

## Strings & localization

Every user-facing string in EN + AR (`values-ar/`), plurals correct,
placeholders positional; RTL safe (auto-mirrored layouts, no hardcoded
alignment); digits localized through helpers (the `toAsciiDigits` fix
class).
