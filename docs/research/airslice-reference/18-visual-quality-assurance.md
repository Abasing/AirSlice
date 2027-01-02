# 18 — Visual quality assurance

No UI change ships unseen. The loop:

## Guest web

1. `python3 scripts/dev-tools/mock_airslice_v2.py` (env: `MOCK_PORT`,
   `MOCK_PIN`, `MOCK_UPLOADS`) serves the **real** web assets with a
   faithful engine simulation (PIN handshake, NDJSON, uploads).
2. Headless browser (Playwright/agent-browser) drives the real UI:
   pairing, browse, filters, viewer, upload gate; assert interactions +
   take screenshots at 360/768/1280 px.
3. Checks: no horizontal scroll, dock/last-row clearance, z-order
   (modal > floating > header), focus rings, reduced-motion override,
   token consistency (`theme_token_pass.py`, `theme_white_pass.py`).
4. Screenshots archived in `docs/screenshots/` when they prove a change.

## Android

- CI runs unit tests (JVM-pure where possible: the `DeviceAuditSink`
  interface keeps `ConnectedSessionManager` tests free of Context).
- No emulator in this sandbox: layout/visual verification is **stated as
  not-run** rather than fabricated; manual QA checklist (insets, fontScale,
  TalkBack, back) is executed by the maintainer on device and reported in
  release notes.

## Windows

- `desktop-visual.yml` builds the app and runs the selftest harness: fake
  camera fixtures, click-scenarios aimed at measured positions, recording
  assertions, screenshots uploaded as artifacts and archived in
  `docs/screenshots/ui-rebuild/`.
- Pointer-diagnostics etiquette (from the harness work): sample cursor
  once it settles, refocus before clicks, assert the recording after the
  worker finalizes it.

## Regression discipline

- Every CI-caught compile/layout bug gets a static check when possible
  (`kotlin_balance2.py` for brace truncation; token passes for styling).
- Bug classes that recurred get rules in `19-anti-patterns.md`.
- The mock is updated in the same commit as protocol changes (it is the
  fourth client).

## Evidence bar for "done"

Diff reviewed + tests green + rendered screenshots inspected (web/desktop)
or explicitly deferred with a note (Android) + docs updated + pushed.
