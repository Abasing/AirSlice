# AirSlice overhaul report

Date: 2027-01-02 · Develop tip at writing: `0313af9` · Formal releases:
v1.4.1 (PR #2 merged develop → main; dev counter at `1.4.1-dev.34`)

This report covers the overhaul execution mandate end to end: what was
studied, what changed, what was measured, and what remains unverified. It
links the standing documents instead of repeating them.

## 1. What changed (by phase)

### Research and knowledge base (Phases 0–2) — this session

- `docs/research/environment-report.md`: 9.9 GB disk (7.4 GB free), 2
  cores, 3.9 GiB RAM, no local Android SDK/Rust — builds live in CI.
  Storage policy applied: the 6.4 GB `HCA-UI` archive was **not**
  downloaded; its card/structure were studied and principles-only adopted.
- `docs/research/airslice-reference/`: the permanent handbook — INDEX
  router, product philosophy, 20 engineering sections, 5 dataset reports,
  10 pattern recipes. Fed by live-probed dataset samples
  (`scripts/dev-tools/hf_probe.py`, `hf_samples.py`; dumps under
  `/tmp/hf_research/`).

### Session persistence

- `docs/SESSION-STATE.md` + `scripts/dev-tools/` (34 tools + the mock
  media corpus): a fresh environment clones the repo and is working in
  minutes — mock server, browser tests, CI pollers, static pre-push
  checks, keep-alive harnesses, version verifier. No credentials inside
  the repo; scripts read the token from the git remote.

### Audit (Phase 3) — this session

- `docs/engineering/current-state-audit.md`: two confirmed accessibility
  defects, risks individually verified (guarded unwraps, no swallows,
  reduced-motion coverage present), honest "not verifiable here" marks for
  Android visuals.

### Design system (Phase 4) — landed across sessions, documented now

- Guest web is the reference (`style.css` token sheet: OLED canvas,
  `#1C1C1E/2C2C2E/3A3A3C` surface ladder, iOS system colors, 16/24 px
  radii, one spring easing, z-index scale). Windows rebuilt 1:1 on it
  (`d3ab5f4` "Rebuild the desktop UI 1:1 on the guest web design system",
  merged as PR #4); Android maps the same semantics in Compose tokens.

### Windows (Phase 5) — landed (`bcbbf06`, `c024f7b`, `d3ab5f4`, PR #4…)

Native Rust/egui with bundled mpv (HEVC/10-bit/DTS/TrueHD), library grid,
search-across-roots, selective folder sharing, two-way transfer host,
island dock, installer + portable zip from CI, Live Camera viewer
(OpenH264 decode, mirror/torch/fit-fill/rotate/record, thermal bitrate
degradation), fake-camera CI selftest driving the real UI by measured
clicks.

### Guest web (Phase 6) — landed + extended this session

ArtPlayer player, byte-range streaming, thumbnails (the CRLF keep-alive
root-cause fix made small WebP responses survive the NIO patcher buffer),
uploads with host approval, ZIP/batch downloads, camera preview entry
point, pairing/approval states, dock redesign. **This session added**:
dialog semantics + focus trap + focus restore + live regions + real
thumbnail alt text (see §4).

### Android (Phase 7) — landed (`18e5e9a` rebrand, thumbnail/device/motion
batches, flagship edge-to-edge hardening `59b7c38`, NextPlayer engine
`44d9624`, device audit `ca0de97` lineage)

Host + guest in one APK; NextPlayer engine (Media3 + NextLib FFmpeg
fallback) with decoder switch, per-track pickers, libass subtitles;
thumbnails with LRU loader; device limit; motion/haptics settings with
battery-saver gate; device audit history; QR/PIN/1-tap approval pairing.

### Networking (Phase 8) — landed

Session resilience cache-first (`8247af7`), keep-alive CRLF framing +
drain safety net (regression-locked by harnesses), honest server-info,
storage gate, blocklist, device-limit enforcement, empty-folder honesty
(`12bc0e5`), approval-poll reset (`20bdfd3`), phantom-port fix (`7db2b00`).

### Playback (Phase 9) — landed

Original-file byte-range streaming everywhere; no transcoding introduced;
HEVC honesty in browsers (warning, not spinner; README contract); mpv on
Windows; NextPlayer on Android; camera rotation written into the tkhd
matrix (`b03fec2`).

## 2. Datasets examined and what they contributed

| Dataset | License | Method | Contribution |
| --- | --- | --- | --- |
| `ronantakizawa/webui` | MIT | rows API, 4 full samples + card | breakpoint-paired verification, bbox-driven QA discipline |
| `ZhuOnR/ShowUI_Web` | Apache-2.0 | rows API + card | interactive-affordance hierarchy, target separation |
| `ff856/HCA-UI-Dataset` | none asserted | card + tree only (6.4 GB excluded) | mobile hierarchy/density principles, no assets |
| `ccore/CCORE-Web-Designs` | MIT | rows API, 2 full samples | layout-family taxonomy, brief→implementation completeness |
| `justmalhar/fluent-dev` | MIT | rows API, 2 full samples | CSS-only state transitions, em-sized icons, per-component state coverage |

Details with sample citations: `docs/research/airslice-reference/datasets/`.

## 3. Design-system decisions

Documented in `01-design-system.md` and mirrored per platform; the
short version: one dark-first token sheet (Apple-HIG-derived), one spring
easing, hairline separation instead of stacked shadows, semantic status
colors, tokens-only styling enforced by `theme_token_pass.py`.

## 4. This session's code change (measured/verified)

- **Guest a11y** (`0313af9`): delegated dialog layer (role/aria-modal on
  open, Tab trap, focus restore), live regions on toast/approval status/
  codec warning, filename `alt` on thumbnails. Verified with
  `scripts/dev-tools/test_a11y_dialogs.py` against the faithful mock:
  **PASS** (dialog semantics, focus moved inside, 20 Tab presses with
  zero escapes, Escape close + restore to trigger, live regions present,
  real alt text incl. `S徒 IMG_2026.jpg`, zero page errors). Evidence
  screenshots: `/tmp/render/a11y-login.png`, `/tmp/render/a11y-dcim.png`
  (session-local; regenerate with the test).

## 5. Performance posture

Baseline vs targets live in `13-rendering-and-performance.md`
(first paint <400 ms LAN, first thumbnail <300 ms, instant scrub on
multi-GB files, ~0 % idle CPU on desktop). Structural measures in place:
progressive NDJSON listings, lazy/async thumbnails with LRU + dedupe +
cancellation, byte-range streaming with bounded buffers, repaint-on-demand
egui. No regression was introduced by this session's changes (DOM-level
a11y attributes only; no layout/animation changes). A dedicated
before/after benchmark suite is **not** part of CI — listed honestly under
limitations.

## 6. Tests executed this session

| Check | Result |
| --- | --- |
| `node --check app.js` + brace balance | PASS |
| `test_a11y_dialogs.py` (mock + headless Chromium) | PASS |
| Thumbnail alt end-to-end via PIN flow into DCIM | PASS (real filenames) |
| `theme_token_pass.py` | PASS ("done") |
| `theme_white_pass.py` | marked HISTORICAL (one-off migration; line anchors stale — do not run) |
| CI on develop (`7222316`…`0313af9`) | docs/scripts + web assets only; build workflows triggered, results visible in Actions |

Earlier-session automated evidence: unit tests in `dev_build.yml`, the
desktop visual selftest in `desktop-visual.yml` (fake camera + measured
clicks + recording assertions), keep-alive harnesses.

## 7. Screenshots

- Product/UI rebuild proofs: `docs/screenshots/ui-rebuild/` (committed).
- Desktop visual workflow artifacts: GitHub Actions "desktop visual check".
- Session-local a11y verification shots: `/tmp/render/` (regenerable via
  `test_a11y_dialogs.py`).

## 8. Known limitations (honest)

1. Android visual QA (insets/fontScale/TalkBack on device) is
   maintainer-run; not executable in this sandbox — never claimed as done.
2. USB-tethering path unit-tested at interface level, unverified on real
   RNDIS/NCM hardware (README "Known limits").
3. Browser HEVC remains sound-only without hardware decode — by design we
   explain rather than transcode.
4. No formal perf benchmark suite in CI; baselines are documented targets
   verified qualitatively (flat memory on multi-GB streams, instant scrub).
5. `HCA-UI` was not downloaded (storage policy) — principles-only, stated.

## 9. Remaining unverified behavior

- Android screens after the a11y-era changes: rendering unaffected (no
  Kotlin changes this session), but visual confirmation on device is
  pending maintainer QA.
- Safari/Firefox specifics of the new focus-trap layer (Chromium verified;
  standard APIs used: MutationObserver, keydown capture — no known
  incompatibilities).

## 10. Build instructions

- Android: GitHub Actions `dev_build.yml` on every push to `develop`
  (signed `1.4.1-dev.N` prerelease); local builds need the Android SDK
  (absent here by design).
- Windows: `desktop-visual.yml` builds the self-contained installer +
  portable zip; Rust toolchain required locally (absent here).
- Guest web: no build step — assets live in
  `app/src/main/assets/web/`, served by the phone; verify locally with
  `scripts/dev-tools/mock_airslice_v2.py` + `test_a11y_dialogs.py`.
- Release: merge `develop` → `main` (manual) to cut the formal release
  (v1.4.1 cut via PR #2).
