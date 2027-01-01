# 14 — Networking and connection experience

## Connection state machine (shared semantics, native presentation)

```
idle → discovering → pairing(PIN/QR/approval) → connecting
     → connected → streaming/transferring
any → unreachable → retrying(backoff) → connected | failed(recovery UI)
```

- Every stage is **displayed honestly**: "Starting server…", "Waiting for
  approval on the host", "Reconnecting (attempt 2 of 5)" — never a bare
  spinner (the Android connection UX work implemented the stage text).
- Approval waits are user-controlled: guest polls with backoff, host sees
  the pending device card, 1-tap approve/deny; polls reset cleanly on
  close (implemented after the re-prompt fix).

## Resilience rules

1. **Classify before retrying**: transient (Wi-Fi roam, sleep) → bounded
   retry with exponential backoff + jitter; permanent (403 blocked, limit
   reached, revoked) → immediate user-facing reason, no retry loop.
2. Bounded retries (≤5) with jitter; each attempt announced; after the
   last: explain + offer actions (retry now, open host app, check Wi-Fi).
3. Sessions survive hiccups: cookie/session token kept, browsing state
   cached (cache-first guest client), playback position saved continuously
   and resumed on reconnect.
4. Duplicate-operation prevention: idempotent pairing (`/api/login` is
   idempotent for valid cookies), upload requests keyed, ZIP jobs keyed.
5. Cleanup on teardown: sockets, NIO buffers, foreground service, watchdog
   timers — audited per feature (teardown airtightness is a review item).

## Server behavior contract (host side)

- Authenticated surface only after pairing: `/api/storage` is
  session-gated; server-info reports its real state (honesty rework);
  device blocklist gate sits before file responses; 403 carries a reason.
- Keep-alive responses use CRLF framing + drain safety net; small
  responses (<16 KB) must never be swallowed (the buffer-overflow bug is
  regression-locked).
- Empty listings distinguish "truly empty" from "permission-limited"
  (guests self-heal the latter by asking for scope).
- Concurrent device limit enforced at login and approval time; exceeded
  requests get a specific error, and the host UI explains the limit.

## Transport realities

- Hotspot/router/USB-tethering paths share one HTTP surface; USB tethering
  interface detection is unit-tested, real-hardware verification is
  **documented as pending** in the README (honesty over claims).
- Byte-range semantics honored end-to-end (seek/resume); partial transfers
  detected and resumable for downloads; integrity checks where cheap
  (length validation).

## Diagnostics

- Correlation: each session has an id surfaced in logs and (host screen)
  device rows; errors map to categories in `16`; logs never contain PINs,
  tokens, or file contents.
