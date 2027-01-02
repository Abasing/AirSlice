# Dataset 04 — ccore/CCORE-Web-Designs

- Hub id: `ccore/CCORE-Web-Designs` · License: MIT · Size tag: 1K<n<10K
  (card states 3,500 examples) · Downloads at review: ~1.9k
- Splits: `default/train`. Probed live; two full samples dumped to
  `/tmp/hf_research/ccore_CCORE-Web-Designs/` via
  `scripts/dev-tools/hf_samples.py`.

## Row schema (verified)

`id` (`webdesign-0501` …), `title`, `format` (`website|presentation`),
`domain` (`manufacturing_operations`, `food_agriculture`, …),
`layout_family` (`training_deck`, `portfolio`, …), `concept_family`,
`messages` = 3-message chat: system (design brief persona), user (the
design brief), assistant (**complete React/HTML implementation**).

## What the examined examples show

- Examined `webdesign-0501` "Reading the Job Ticket" (manufacturing
  training deck) and `webdesign-0502` "Farm Identity Portfolio" (farm brand
  portfolio site): each assistant message is a **full, self-contained
  implementation** of the brief — consistent with the dataset's purpose of
  brief → faithful implementation mapping.
- The `layout_family` taxonomy is small and reusable (portfolio, dashboard,
  training deck, landing, docs, commerce…): a handful of layout families
  cover thousands of designs.

## Reusable techniques → AirSlice

1. **Layout-family first**: AirSlice's surfaces map to a small set of
   layout families — *media grid* (library), *detail sheet* (player meta),
   *two-pane browser* (guest), *status deck* (home), *settings list*.
   Design decisions are made per family, then applied everywhere; this is
   how the guest design system was propagated 1:1 to the Windows rebuild
   (PR #4).
2. **Briefs force completeness**: the dataset's system prompt demands a
   complete implementation per brief — the same standard applies here: a
   design change lands only when all three platforms implement it, no
   half-shipped styling.
3. **Domain consistency checks**: assistant implementations in this
   dataset keep one accent, one radius scale, one shadow rule per page.
   AirSlice's equivalent invariants live in `style.css` custom properties
   (single `--radius-card`/`--radius-sheet`, one `--ease-spring`, one
   shadow card token) and their egui/Compose counterparts.

## Anti-patterns (do NOT copy)

- Mixed families on one surface (a training-deck grid grafted onto a
  dashboard) — AirSlice never mixes grid + deck idioms on one screen.
- Briefs that exist only as prose: every change here ships as code with
  verification, not as a design essay.

## Applicability per platform

- All three platforms: layout-family taxonomy and consistency discipline.
- Guest web: direct implementation references (React → read as vanilla).

## License/attribution

MIT. Implementation code in assistant messages is generated training data
— useful as pattern reference; do not paste wholesale into the product.
