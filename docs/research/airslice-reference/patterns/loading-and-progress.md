# Patterns — Loading and progress

## Skeletons (preferred)
Mirror the final layout: tile shapes for grids, row shapes for lists;
shimmer 1.2 s loop (skipped under reduced motion — static 38 % surface
instead). Replace per-item as data arrives (progressive NDJSON listings
populate rows live).

## Spinners (only when no scale is knowable)
16 px inline (buttons), 28 px section-level. Never page-blocking; a
spinner without a stage label is a bug on connection flows (`14`).

## Determinate progress (transfers/uploads)
Row/card shows: filename · direction · percent · bytes · speed · ETA
(only when the estimate is stable — hide during the first second and when
jitter >30 %). Update throttling: ~4 Hz DOM/state writes; smooth width
transitions 200 ms so jumps don't look like lag. Completion: row morphs
to done state + summary line; failure keeps the row with retry.

## Indeterminate → determinate handoff
ZIP/batch jobs start indeterminate until total size is known, then switch
— the bar never jumps backwards.

## Buttons
Spinner inside the control (label kept, width fixed); control disabled
against double-submit while loading; cancel affordance if cancellable.

## Connection flows
Stage text + subtle progress ("Waiting for approval…"), animated ellipsis
or stage dots only; the connect sheet never shows a bare spinner (`14`).

## Android specifics
Compose `LinearProgressIndicator` in rows; pull-refresh only where refresh
is a real verb (browse root); foreground service notification carries the
transfer progress for long jobs.

## Don't
- Spinners instead of skeletons for known layouts.
- Progress that stalls silently (stall >5 s → show stalled hint +
  cancel/retry).
- Percent invented from time (never; bytes only).
