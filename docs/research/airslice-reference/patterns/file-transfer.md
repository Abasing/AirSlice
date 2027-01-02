# Patterns — File transfer

## Transfer row (all platforms)
`filename · direction (↑ send / ↓ receive) · percent · bytes "412 MB of
1.8 GB" · speed "12.4 MB/s" · ETA (stable only)` + cancel; failure →
cause line + Retry; done → green check + "Open"/"Remove".

## Upload flow (guest → host)
1. Guest picks files → rows appear immediately (queued).
2. Host approval gate: if uploads require approval, guest rows show
   "Waiting for the host to allow uploads…" and the host gets the
   request card (implemented `/api/upload/request` + status).
3. Active: percent from bytes; parallel file count shown when >1.
4. Done: files land in the agreed folder; host shows the arrival in
   RecentActivity.

## Download flow
- Single file: browser download (Save button downloads, never
  inline-plays — the inline-play fix) or desktop save dialog.
- Folder/batch: server-side ZIP with indeterminate→determinate handoff;
  partial-failure listed at the end (per-file), not silently skipped.

## Resume & integrity
- Downloads: Range-resume where the platform allows; on reconnect,
  incomplete rows offer "Resume" and validate length before overwriting
  (no duplicate writes).
- Uploads: keyed requests prevent duplicates; retry resends only failed
  parts (server keys by request id).

## Cancellation semantics
Cancel stops the transfer and removes the row, with a 3 s "Undo" toast on
desktop where the cleanup is soft; on phones, cancel is immediate and
clean (no zombie partial files without a record).

## Don't
- Percent from timers; speed from averages across the whole transfer after
  stalls (show current window).
- Hiding failures behind completed-with-warnings rows.
- Starting a new transfer before the previous write is finalized to disk.
