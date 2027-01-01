# Patterns — Connection states

Per `14`'s state machine; this file is the presentation recipe.

## Stage presentation (guest web)
Connect card under the header: stage label + status color + (when
retrying) attempt counter. Transition between stages: 250 ms crossfade +
8 px rise. Colors: pairing=blue, connecting=blue pulse, connected=green,
unreachable=amber, failed/blocked=red.

## Stage copy (EN; AR mirrors in locale tables)
- discovering: "Looking for hosts on this network…"
- pairing: "Enter the PIN shown on the host."
- approval-wait: "Waiting for approval — tap Allow on the host."
- connecting: "Connecting to {device}…"
- connected: "Connected to {device}."
- retrying: "Reconnecting — attempt {n} of 5."
- failed: category copy from `16` + action buttons.

## Android presentation
Home hero card flips state with animateContentSize; pending approvals
appear as cards with Approve/Deny; the connection sheet mirrors stages;
haptic tick on approval decision only.

## Desktop presentation
Device rows with status color; connect button becomes inline progress;
Live Camera viewer shows its own stage bar while pairing.

## Recovery
- Transient unreachable: auto-retry with backoff, stage visible, cancel
  available.
- Permanent (blocked/limit/revoked): stop retrying, show cause + actions
  (`16`).
- Success returns to context (browse state cache-first), never restarts
  the flow.

## Don't
- Fake delays to "look natural".
- Silent 403 swallowing in polls (reset + show cause).
- Re-prompt a paired tab (idempotent pairing rule).
