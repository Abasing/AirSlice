# 16 — Error and recovery experience

Every error: **classified cause → human explanation → recovery action**,
plus a technical detail available on demand. Never a raw stack trace, never
"Connection failed." alone.

## Classification (shared across platforms)

| Category | Example | Default message pattern | Recovery |
| --- | --- | --- | --- |
| unreachable | host left Wi-Fi | "The host is no longer reachable on this network." | Reconnecting… / Retry |
| pairing | wrong PIN | "That PIN didn't match. Ask the host for the current code." | Retry PIN |
| approval | denied / timeout | "The host declined the connection." | OK |
| limit | device cap | "The host's device limit is full. Ask the host to free a slot." | Retry / Cancel |
| blocked | device blocked | "This device was blocked by the host." | OK |
| storage | permission-limited scope | "AirSlice can see this folder but can't read it (Android storage permission)." | Open host settings |
| range | seek beyond EOF / partial transfer | "The transfer was interrupted mid-file." | Resume / Retry |
| codec | HEVC in browser | "Your browser can't decode this video (sound only). Windows guests can play it in the AirSlice app." | Open in desktop app |
| server | unexpected 5xx | "The host hit an internal error. Its log shows {category id}." | Retry / Report |

## Craft rules

1. Name the **cause**, not the layer ("The device is no longer reachable",
   not "ECONNRESET").
2. State what the app is doing about it ("Reconnecting — attempt 2 of 5").
3. Offer the **next action** as a button, not advice ("Retry now", not
   "you could try reconnecting").
4. Never expose PINs, tokens, absolute user paths, or stack traces;
   technical diagnostics go to logs with the session correlation id.
5. Text wraps (never truncated), localized EN + AR, tested with the long
   Arabic strings.

## Presentation per context

- Inline (forms, PIN): red helper text under the field, focus moves there.
- Local flow (upload row): error state on the row + retry button.
- Global (session lost): banner/chat-state panel, not a modal wall; live
  region announced (`aria-live` / `liveRegion` on Android).
- Fatal (revoked/blocked): full-screen state with identity + action.
- Desktop: dialogs for fatal, inline status chips for transient — console
  never the only place an error lives.

## Logging & diagnostics

Client logs carry category + correlation id + sanitized context; host keeps
per-session audit (device audit history) with the same event names shown in
UI; the selftest harness asserts key error paths (blocked page, 403 limit)
stay user-explainable.
