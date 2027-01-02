# AirSlice engineering reference — INDEX

This directory is AirSlice's permanent design & engineering handbook. It is
not disposable research output: future sessions are expected to read **only
the sections relevant to the task at hand**, then work. `docs/SESSION-STATE.md`
is the restore point for environment/tooling; this INDEX is the entry point
for *how we build things*.

## Start here

| If you are working on… | Read (in this order) |
| --- | --- |
| Any visual change | `01-design-system.md` → `04-color-and-surfaces.md` → `02-typography.md` |
| The guest web client | `01` → `03-layout-and-geometry.md` → `09-responsive-web-design.md` → `patterns/transitions.md` |
| The Windows app (egui) | `10-desktop-ux.md` → `13-rendering-and-performance.md` → `patterns/menus.md` |
| The Android app | `11-android-ux.md` → `12-accessibility.md` → `patterns/dialogs.md` |
| Motion / animations | `06-animation-and-motion.md` → `07-microinteractions-and-feedback.md` |
| Networking / connection UX | `14-networking-and-connection-experience.md` → `patterns/connection-states.md` |
| Player work | `15-media-player-experience.md` → `patterns/media-controls.md` |
| Error messages | `16-error-and-recovery-experience.md` → `19-anti-patterns.md` |
| New component | `05-components-and-controls.md` → matching `patterns/*.md` |
| Code review / QA | `18-visual-quality-assurance.md` → `19-anti-patterns.md` |
| Cross-platform contract | `17-cross-platform-consistency.md` |

## Sections

- `00-product-philosophy.md` — what AirSlice should feel like; the standard
  every change is judged against.
- `01-design-system.md` — tokens (single source of truth values per platform).
- `02-typography.md` — families, ramp, scaling, truncation.
- `03-layout-and-geometry.md` — spacing scale, sizes, constraints, safe areas.
- `04-color-and-surfaces.md` — dark/light surfaces, hairlines, elevation.
- `05-components-and-controls.md` — required states of every control.
- `06-animation-and-motion.md` — durations, easing, interrupts, reduced motion.
- `07-microinteractions-and-feedback.md` — press, haptics, progress, empty states.
- `08-navigation-and-information-architecture.md` — screens, back, deep context.
- `09-responsive-web-design.md` — guest breakpoints, dock/sheet behavior.
- `10-desktop-ux.md` — egui conventions, island dock, keyboard, DPI.
- `11-android-ux.md` — Compose conventions, insets, predictive back, haptics.
- `12-accessibility.md` — contrast, focus, TalkBack, dynamic type.
- `13-rendering-and-performance.md` — repaint discipline, thumbnails, memory.
- `14-networking-and-connection-experience.md` — states, retries, resilience.
- `15-media-player-experience.md` — codecs, controls, resume, HEVC honesty.
- `16-error-and-recovery-experience.md` — classification, message craft.
- `17-cross-platform-consistency.md` — shared semantics, where platforms differ.
- `18-visual-quality-assurance.md` — the verification loop (mock + browser +
  screenshots + CI selftest).
- `19-anti-patterns.md` — the banned list.

## Dataset reports (`datasets/`)

Examined sequentially on 2027-01-02; sample dumps under `/tmp/hf_research/`
(regenerable via `scripts/dev-tools/hf_probe.py` / `hf_samples.py`):

1. `datasets/01-webui.md` — real sites + bboxes + breakpoints (MIT).
2. `datasets/02-showui-web.md` — interactive-element affordances (Apache-2.0).
3. `datasets/03-hca-mobile.md` — Rico mobile hierarchies (no license; principles
   only, archive not downloaded — 6.4 GB).
4. `datasets/04-ccore-designs.md` — brief→implementation pairs, layout families (MIT).
5. `datasets/05-fluent-dev.md` — component code + state coverage (MIT).

## Patterns (`patterns/`)

Concrete implementation recipes per component class: `layouts.md`,
`menus.md`, `buttons.md`, `dialogs.md`, `lists-and-grids.md`,
`loading-and-progress.md`, `connection-states.md`, `file-transfer.md`,
`media-controls.md`, `transitions.md`.

## Rule

A technique enters this handbook only when it is (a) implemented or
explicitly scheduled in AirSlice, and (b) supported by an examined dataset
sample or an independently verified technical reference. Hints without
evidence go to `19-anti-patterns.md`'s cousin: nowhere.
