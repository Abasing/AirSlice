# Current-state audit — AirSlice (2027-01-02)

Audit of `develop` @ `bd9bd0c` (post knowledge-base commit). Method:
pattern-based code inspection of the guest web client, the desktop Rust
sources and the Android app, cross-checked against the handbook in
`docs/research/airslice-reference/`. CI status at audit time: green on
`b03fec2`; the two documentation commits (`7222316`, `bd9bd0c`) touch only
docs/scripts. Android *visual* behavior cannot be exercised in this sandbox
(no emulator) — such items are marked **not verifiable here** rather than
assumed.

## Confirmed defects (to fix)

1. **Guest modals lack dialog semantics and a focus trap**
   - Evidence: `aria-`/`role=` occurrences total 4 across
     `app/src/main/assets/web/index.html` (2) and `app.js` (2); no
     `role="dialog"`, no `aria-modal`, no focus-trap/restore logic
     (grep for `trapFocus|lastFocus` empty). The player/PIN/preview modals
     are plain `div`s.
   - Impact: screen-reader users get no dialog boundary; keyboard users can
     Tab behind the overlay (violates `12-accessibility.md`).
   - Fix: add `role="dialog" aria-modal="true" aria-label` at open, trap
     Tab inside, restore focus to the invoker on close; add
     `aria-live="polite"` to the connection-status region.

2. **Thumbnail `alt` text is generic**
   - Evidence: `app.js:3912` — `alt="thumb"` for every grid image;
     zero dynamic `.alt =` assignments.
   - Impact: screen readers announce "thumb" for all tiles; also fails the
     "filename is real text" rule in `12-accessibility.md`.
   - Fix: set `alt` to the file's display name (it is already available in
     the listing row at build time).

## Potential risks (verified safe today, locked by documentation)

3. **Desktop `camera.rs`/`camera_recorder.rs` unwrap density** (66 + 14):
   audited individually — production-path unwraps are guarded by explicit
   length checks (`decode_h264_payload` guards `len < 9` before
   `payload[1..9]`; `read_frame` reads a fixed `HEADER_BYTES` array), and
   the rest live in `#[cfg(test)]` fixtures (lines ≥1470). Safe as written;
   the guard pattern is now the documented rule (`19-anti-patterns.md`)
   so future edits keep it.

4. **USB-tethering path** unverified against real RNDIS/NCM hardware —
   already declared honestly in README "Known limits"; interface-detection
   logic is unit-tested. No action without hardware.

5. **`app.js` monolith (4,246 lines)**: no build step is a deliberate
   product feature (zero-dependency serving from the phone). Risk is
   merge friction, not runtime. Optional split into ES modules would work
   on every supported browser but changes nothing user-visible — deferred
   unless the file keeps growing.

## Verified-good (no action)

- **No swallowed exceptions**: zero `catch {}` in `app.js`; upload
  approval/timeout/denied paths all surface localized messages
  (`app.js:2368–2397` EN + AR).
- **Reduced motion**: `style.css` `prefers-reduced-motion` blocks at 1961
  and 2516 flatten animations; the 1501 comment documents the intent.
- **Thumbnails**: `loading="lazy" decoding="async"` with onerror fallback
  icon (`app.js:3912`); server-side downsampled WebP; LRU loader pattern
  on Android; the CRLF keep-alive root cause is regression-locked by the
  `harness_*.js` dev-tools.
- **Viewport hygiene**: `100dvh` used 8× in `style.css`; safe-area
  handling present; z-index token scale in `:root` (dock/PIN occlusion
  class eliminated).
- **Desktop hygiene**: zero `unwrap()` in `desktop/src/ui/*`; no
  `GlobalScope` in the Android app; `ensureActive()` used on a proper
  `coroutineContext` receiver (`GuestActivity.kt:933`).
- **Landmarks**: `header/nav/main` present in `index.html` (3 landmarks —
  `aside`/`footer` not applicable to this single-view app).

## UX gaps vs handbook (improvements, prioritized)

6. **Connection-status live region** (pairs with #1): announce state
   changes for assistive tech (`aria-live` web, `liveRegion` Compose).
7. **Hover-only affordances on the guest grid**: selection checkboxes are
   hover-revealed; touch users have long-press — verify the long-press
   path is discoverable (hint text on first visit) — improvement, not a
   defect.
8. **Android visual QA** for the settings/chips/audit work shipped in
   earlier batches remains maintainer-run; release notes must keep the
   "not verified on device" honesty line for anything automatable-but-
   unautomated.

## Summary

The product is in strong shape: the historical defect classes (keep-alive
framing, z-order, insets, empty-state honesty, re-prompt loops) are fixed
and regression-locked. The remaining actionable items are the two
accessibility defects (#1, #2) and their companion improvement (#6) — small,
surgical, and high-leverage. Everything else is documentation-locked risk.

**Fix order**: #1 + #6 in one commit (shared a11y infrastructure), #2 in a
follow-up commit, both verified in the mock+browser loop per
`18-visual-quality-assurance.md`.
