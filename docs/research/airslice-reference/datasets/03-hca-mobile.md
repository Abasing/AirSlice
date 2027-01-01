# Dataset 03 — ff856/HCA-UI-Dataset

- Hub id: `ff856/HCA-UI-Dataset` · License: **none asserted** (card
  explicitly disclaims a blanket license over Rico-derived content) ·
  6 multi-volume 7-Zip parts × 1 GiB ≈ 6.4 GB on the hub
- Not downloaded: 6.4 GB violates the sandbox storage policy (9.9 GB disk,
  7.4 GB free, 25 % headroom required). Structure and provenance documented
  from the full README (fetched to `/tmp/hf_research/ff856_HCA-UI-Dataset_READ.md`).

## What the dataset is (from the card)

Rico-derived mobile-UI corpus for **hierarchy-aware UI generation**
(companion project: github.com/ffdsj/HCA-UI; paper "Hierarchy-Constrained
Attention for Diffusion-Based Mobile UI Prototyping"). Contents per card:

- Selected Rico screenshots with natural-language interface descriptions.
- Six interface categories: **finance, list, media, social, utility,
  web-style**.
- Component structure info: UI hierarchies + component geometry.
- Paper-scale splits: 57,600 train / 6,400 test interfaces.

## What was (and was not) examined

Only the README and file tree were examined directly. **No individual
sample was opened** — the archive cannot be downloaded in this sandbox
without breaching the storage reserve. Findings below are therefore
structure-level (card + the Rico literature it cites), not sample-level.
This limitation is stated explicitly rather than papered over.

## Principles adopted → AirSlice Android

1. **Hierarchy-constrained composition**: screens are composed as
   container → rows → controls, and every Compose screen in AirSlice
   follows a shallow, explicit hierarchy (Home: hero status → device
   section → activity list; never deep nesting that fights insets).
2. **Category-aware density**: "media" screens (our browser/player) use
   larger tiles with sparse metadata; "utility" screens (settings, PIN)
   use compact rows with dense labels. The guest grid and the settings
   list already follow this split.
3. **Geometry discipline from Rico**: the Rico lineage documents typical
   mobile component geometry — list rows ~56–72dp, touch targets ≥48dp,
   16dp gutters — which matches AirSlice Android's spacing scale.
4. **Description ↔ structure correspondence**: every AirSlice Android
   screen has a contentDescription story (TalkBack) mirroring its
   hierarchy, not per-decoration labels.

## Licensing stance (important)

Rico's redistribution terms are restrictive; the card itself warns that
public availability grants no reuse rights. AirSlice takes **principles
only** from this dataset — no screenshots, no extracted geometry files,
nothing from the archive enters the repository.

## Applicability per platform

- Android: direct (hierarchy, density, geometry).
- Guest web: indirect (content-density categories).
- Windows: indirect.

## Reproduction

With >8 GB free and 7-Zip available, all six `.z01`–`.z06` parts join into
one archive (`7z x part.001` style, per the card). Not executed here —
documented for a future session with adequate storage.
