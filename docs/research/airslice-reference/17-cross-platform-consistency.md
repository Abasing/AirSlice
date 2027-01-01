# 17 — Cross-platform consistency

## Shared semantics (identical everywhere)

| Concept | Contract |
| --- | --- |
| Device identity | stable name + id; past devices persist (Android device audit) |
| Connection states | `idle → discovering → pairing → connecting → connected → unreachable/failed` (`14`) |
| Approval | host-side 1-tap; guest polls with backoff; one pending at a time |
| Session | cookie/token based, idempotent re-pairing, revocable, blocklist respected |
| File metadata | path, size, type, mtime, thumbnail availability; NDJSON streaming listings |
| Transfer states | queued → active(bytes, speed, ETA) → done/failed/cancelled; resumable downloads |
| Playback state | position per title, restored cross-session (`15`) |
| Errors | category table in `16` with identical wording intent (translated per locale) |
| Event labels | audit/activity events use one name set (localized + color-coded on Android; same strings on web/desktop) |

## Deliberate platform differences (not inconsistencies)

- Windows: mpv playback, OpenH264 camera decode, keyboard-first, island
  dock (egui) — because desktop users expect windows, not sheets.
- Android: host + guest in one app, Material 3, predictive back, haptics,
  foreground service.
- Guest web: zero install, ArtPlayer, browser codec reality, `Ctrl+K`
  search, hover affordances on desktop pointers only.

## Consistency checks (review gates)

1. Same action, same name, same status color on all three surfaces.
2. A design token change lands guest-web-first, then egui, then Compose —
   in one commit series.
3. Protocol changes bump behavior symmetrically (host gate ↔ guest client
   in the same commit; the CRLF keep-alive fix shipped with its harness
   tests).
4. Feature parity table in release notes when something is
   platform-limited (e.g., server-side MP4 audio track pick on web) —
   documented, not silent.

## Interop contract

The HTTP/NDJSON API is the contract; client behavior must be testable
against the mock (`mock_airslice_v2.py` mirrors `LocalServerEngine`).
Breaking changes require updating the mock + the three clients together —
the mock is the fourth client that keeps the first three honest.
