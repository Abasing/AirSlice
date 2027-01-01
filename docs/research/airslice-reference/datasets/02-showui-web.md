# Dataset 02 — ZhuOnR/ShowUI_Web

- Hub id: `ZhuOnR/ShowUI_Web` · License: Apache-2.0 (per card; no license
  tag exposed on the hub API) · 21,988 samples in FiftyOne format · 21,994
  files on the hub · Download at review: ~430
- Splits: `default/train` only. Rows served by the datasets-server contain
  the screenshot image; the FiftyOne distribution carries the interactive-
  element annotations.
- Probed live (`scripts/dev-tools/hf_probe.py ZhuOnR/ShowUI_Web`); card
  text fetched from `raw/main/README.md` (saved to `/tmp/hf_research/`).

## What the dataset is (from the card)

A custom corpus built by Show Lab (NUS) + Microsoft for the ShowUI paper
(arXiv:2411.17465) training GUI **visual agents**: web screenshots across
22 representative scenarios (Airbnb, Booking, AMD, Apple, ...) with
bounding boxes for **interactive elements only** — buttons, checkboxes,
inputs — deliberately excluding static text (VLMs already OCR well).

## What an examined sample shows

Rows served over the rows API are `image` blobs (base64 PNG/JPEG, ~4KB at
preview scale, 1280-wide screenshots in full form). Element geometry is
consumed in FiftyOne, not the parquet preview — so this dataset is used
here as a **visual reference corpus of interactive-element presentation**
(hover/pressed affordances, checkbox shapes, button hierarchies on real
commercial sites), not as a structured annotation source.

## Reusable principles → AirSlice

1. **Interactive elements get visible affordances; static text does not.**
   The curation rule is a design rule: anything tappable/clickable in
   AirSlice must read as interactive on sight (guest dock pills, host
   toggles, PIN keypad), while labels never carry button styling.
2. **Real commercial sites keep primary actions visually distinct** (filled
   accent) from secondary actions (tinted/glass) — the same separation is
   used by the guest web client (`--blue` filled vs hairline glass) and the
   Windows island dock.
3. **Touch/click target separation**: annotation density in the dataset
   (elements filtered to operable ones) reflects the requirement that
   operable elements be spatially separated — AirSlice keeps ≥8px gaps
   between dock pills and ≥44px touch targets on the guest UI.
4. **Grounding habit for QA**: for every interactive control, a screenshot
   + a one-line "what it does" should exist in our selftests — the fake-
   camera harness clicks pills at measured positions, mirroring this
   grounding discipline.

## Anti-patterns (do NOT copy)

- Screenshot-first thinking for UI work: AirSlice ships real code, not
  image approximations; datasets here are reference material only.
- Treating every element as interactive (visual noise); anchors and text
  stay non-interactive.

## Applicability per platform

- Guest web / Windows: visual affordance hierarchy, click-target sizing.
- Android: same rules through Compose ripple/elevation semantics.

## License/attribution

Apache-2.0. Upstream source: `showlab/ShowUI-web`. Use as reference;
do not redistribute screenshots inside the AirSlice repo.
