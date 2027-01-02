# Patterns — Lists and grids

## Rows (lists)
- Anatomy: leading icon/check (24 px) · title (1 line, middle-truncate) ·
  meta line (text-2) · trailing action (≤1).
- Heights: 56–72 px; press state full-row; selection state = accent check
  + tint; separators hairline (full-width, inset from leading icon only).
- Virtualize >100 rows (web: incremental NDJSON render + `content-visibility`;
  desktop: virtual list; Android: `LazyColumn` with `key`).

## Grid tiles
- Thumbnail aspect preserved (`object-fit:cover` with fixed aspect box →
  no layout shift on load); label block 40–56 px under the image; meta
  line text-2 11 px.
- Selection on hover (desktop pointer) / long-press (touch) to keep the
  default view clean; selected tiles get accent ring + check.
- Skeleton shimmer while thumbnail loads; fade-in 150 ms; error state =
  icon tile (never a broken-image glyph).

## Section headers
Sticky only when content scrolls under; count badges right-aligned in
text-2 (e.g., "12 videos").

## Empty & loading
Empty per `07` (one line what/why + action); loading skeletons mirror the
final layout (no spinner-only sections).

## A11y
Rows are focusable as units; checkbox semantics (`aria-checked`/Role in
Compose); grid items announce "filename, video, 2 minutes" — name + type
first.

## Don't
- Rows that grow to fit text in grids (truncate instead).
- Infinite nesting (folder trees flatten via breadcrumb + one-level list).
- Selection UI that obscures the media (overlay chips, not cover overlays).
