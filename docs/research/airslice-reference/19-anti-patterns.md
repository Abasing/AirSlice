# 19 — Anti-patterns (the banned list)

Each entry below earned its place the hard way — most were actual bugs or
CI failures in this repository.

## Layout & positioning

- Solving overflow by shrinking controls below minimums.
- Hover-only affordances without touch equivalents (mobile guests exist).
- Absolute-positioning overlays without checking viewport bounds (menus
  must flip/fit; see `patterns/menus.md`).
- z-index invented per feature (must use the token scale; the dock-over-PIN
  bug).
- `100vh` on mobile web (dynamic toolbars clip the dock — use `100dvh`).
- Double inset padding (two consumers padding the same edge).

## Motion

- Animation that carries no state meaning (bounce loops, particle noise).
- Scripted `setTimeout` choreography (state-driven transitions only).
- Animating layout properties (`width/height/top/left`) on web.
- New animations not covered by the reduced-motion override.

## Compose / Android

- `LocalView.current` inside onClick/non-composable lambdas (CI failure).
- `ensureActive()` without a `CoroutineScope` receiver.
- Unqualified `AnimatedVisibility` inside `Row` (ambiguity trap).
- Business logic in composables; state held in Activity across rotation.
- Hardcoding `dp` text sizes that break at fontScale 2.0.

## Server / protocol

- LF-only header framing or hand-rolled response assembly (the
  <16 KB-swallowed-thumbnails root cause; CRLF + drain net is locked by
  tests).
- Raw-string headers with `\n` joins — use the response-header helper.
- Unauthenticated routes exposing anything about the user (the
  `/api/storage` gate).
- Infinite retry on permanent errors (403/limit/blocked).
- Polling without backoff; polling that swallows 403 silently.

## Product honesty

- Fake progress bars, invented percentages, "Connected" before it's true.
- Claiming codec support the platform doesn't have (browser HEVC).
- Placeholder strings shipped as content (`TODO`, `XXX`, `【…】`).
- Empty state as an infinite spinner.
- Claiming Android visual QA that wasn't run (say "not verified on device").

## Style & code

- Inline hex/colors next to tokens (`theme_token_pass.py` guards the web).
- Per-component radii/shadows (tokens only).
- Emoji as UI icons (the emoji-census cleanup removed these).
- Framework/build-step additions for the guest web (vanilla is a feature).
- Committing datasets, screenshots-for-analysis, tokens, or build outputs.
- Regex-batch code edits without reading the file first (the PinPad regex
  that edited nothing; the MultiEdit that duplicated blocks).

## Process

- Merging to `main` to test something (develop cuts dev builds).
- Force-push, reset, or rewriting release config casually.
- Shipping a "redesign" without rendered evidence (`18-visual-…`).
