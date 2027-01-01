# Dataset 01 — ronantakizawa/webui

- Hub id: `ronantakizawa/webui` · License: MIT · Size tag: 10K<n<100K (card
  states 36,807 rows) · Downloads at review: ~2.2k
- Splits: `default/train`, `default/validation`, `default/test`.
- Probed live via the datasets-server on this run; row samples dumped to
  `/tmp/hf_research/ronantakizawa_webui/` (regenerate with
  `scripts/dev-tools/hf_probe.py ronantakizawa/webui --rows N`).

## Row schema (verified from samples)

`sample_id`, `image` (screenshot), `html`, `css`, `js` (full source of the
real page), `viewport` (`desktop|tablet|mobile`), `source_name`,
`source_url`, `description` (layout narrative), `framework`
(`vanilla|react|...`), `css_framework`, `component_type`, `element_count`,
`has_animations`, `bboxes` (per-element tag/x/y/w/h/text/id/class/parent).

## What the examined examples show

- Samples are **real deployed sites** (portfolio pages, marketing pages,
  forms) — e.g. examined `default/train_o100_1`: a tablet portfolio with a
  top nav, centered placeholder content on a dark `#000e1c` canvas, teal
  accents, `@keyframes arrow-spin`, Bootstrap grid, 22 elements.
- The paired `description` ↔ `bboxes` ↔ `css` chain is the core value: it
  demonstrates that a layout narrative can be mapped to concrete boxes and
  then to the CSS that produces them.
- Desktop/tablet/mobile rows of the **same `sample_id`** let one page be
  studied across all three breakpoints — exactly how AirSlice's guest UI
  must behave (dock below 720px, header collapse, sheet widths).

## Reusable techniques → AirSlice

1. **Viewport-labeled breakpoint verification**: every layout decision in
   the guest web client should be checked at 360/768/1280px, same as this
   dataset labels rows. Our visual QA runs the mock server and screenshots
   at three widths for this reason.
2. **Bounding-box audit for overlap/clip bugs**: `bboxes` demonstrates that
   layout correctness is measurable — in AirSlice QA, `getBoundingClientRect`
   checks (element inside viewport, no unwanted intersection between dock
   and modal) are the browser equivalent. The dock/modal z-index and
   PIN-submit occlusion fixes came from exactly this class of check.
3. **Typography sanity from real sites**: body sizes on real pages fall in
   14–18px with clamp() scaling; AirSlice's type ramp does the same and
   scales with `clamp()` per the header comment in `style.css`.
4. **Component-type tagging** (`form`, `button`, `nav`): keeping AirSlice's
   guest UI composable by component type (header, dock, sheets, cards)
   mirrors this structure and keeps CSS greppable.

## Anti-patterns observed (do NOT copy)

- Decorative full-page keyframe animations on static content (visual noise
  without meaning) — AirSlice restricts motion to state communication.
- Lorem-ipsum centering with no content-aware sizing: real AirSlice content
  is long filenames and Arabic text; sizing must be tested with real strings.
- Framework-heavy markup for trivial pages (411-element React portfolio
  shell for a static intro) — AirSlice keeps vanilla JS with no build step.

## Applicability per platform

- Guest web: direct (layout families, breakpoints, bbox QA).
- Windows egui: transfer principles only (spacing rhythm, hierarchy), not CSS.
- Android Compose: use the hierarchy discipline, not the CSS idioms.

## License/attribution

MIT — safe to study and derive guidance; do not copy site code into AirSlice
(it is third-party portfolio content, not the dataset's own MIT product).
