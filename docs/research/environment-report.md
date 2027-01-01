# Environment report — research sandbox baseline (PHASE 0)

Measured 2027-01-02 at the start of the overhaul research program.

## Storage

| Path | Size | Used | Free | Use% |
| --- | --- | --- | --- | --- |
| `/` (rootfs) | 9.9 GB | 2.0 GB | 7.4 GB | 21 % |

Single filesystem; no separate mounts of consequence. **Policy**: 25 %
headroom (≈1.8 GB) reserved for builds/temp ⇒ dataset budget ≈ 5.5 GB,
one dataset at a time, selective sampling preferred. Consequence applied
immediately: `ff856/HCA-UI-Dataset` (6.4 GB 7-zip split archive) was NOT
downloaded; its card/structure were studied and principles-only adopted
(`datasets/03-hca-mobile.md`).

## RAM / CPU

- Memory: 3.9 GiB total, ~3.5 GiB available; no swap.
- CPU: 2 cores.

## Toolchain present in the sandbox

| Tool | Version / note |
| --- | --- |
| Python | 3.12.16 (venv at `~/.venv`) |
| Node.js | 24.24.0 (+ npm) — used by the browser/node test harnesses |
| Java | present (for Android tooling checks; **no Android SDK locally**) |
| Rust/cargo | **not installed** — desktop builds happen in GitHub Actions |
| Browsers | headless (Playwright/agent-browser) used for guest-web QA |
| 7-Zip | available for archive handling |

## Network

- github.com / api.github.com: reachable (occasionally transient — retries
  required; `hf_probe.py` and `poll_run.sh` encode this lesson).
- huggingface.co + datasets-server: reachable with the same retry caveat.

## Dataset storage policy (enforced throughout the research)

1. Never download a full dataset before reading its card + file tree.
2. Stream samples via `datasets-server` (`scripts/dev-tools/hf_probe.py`,
   `hf_samples.py`) instead of bulk pulls.
3. Sample dumps live under `/tmp/hf_research/` — never inside the repo.
4. Nothing dataset-derived (screenshots, code excerpts) is committed; only
   original documentation is.

## Build/test infrastructure reality

- Android APK builds/tests: GitHub Actions only (`dev_build.yml` on push
  to `develop`); verify artifacts with `verify_apk_version.py`.
- Windows desktop build + visual selftest: `desktop-visual.yml` (fake
  camera + click harness), screenshots archived in `docs/screenshots/`.
- Guest web verification: local mock (`mock_airslice_v2.py`) + headless
  browser at 360/768/1280 px.
- Android visual QA (emulator/device): **not available in this sandbox** —
  stated honestly wherever relevant; maintainer executes the manual
  checklist.
