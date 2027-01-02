# Session state — read this first after an environment reset

This file is the fast-restore point for any future working session. Read it
top to bottom and you are back to work in minutes instead of an hour.

## 1. Restore the workspace (5 steps)

1. Clone to the **standard location** — every dev-tool below assumes it:

   ```bash
   git clone https://github.com/Abasing/AirSlice.git /home/z/my-project/AirSlice
   ```

2. Get the push token. It arrives with the user's message (or inside the
   uploaded `agents.md`, field `github token`). Configure it:

   ```bash
   cd /home/z/my-project/AirSlice
   git remote set-url origin https://<TOKEN>@github.com/Abasing/AirSlice.git
   ```

   Never write the token into a file inside the repo. `poll_run.sh`,
   `watch_ci.sh` and `simulate_dev_plan.sh` read it from the remote URL at
   runtime — no secrets live in `scripts/dev-tools/`.

3. Set the commit identity (the repo-local config ships in `.git/config`
   only for the original clone; set it globally for a fresh one):

   ```bash
   git config --global user.name "Abasing"
   git config --global user.email "zaminpro2.0@gmail.com"
   ```

4. Sync and check CI before touching anything:

   ```bash
   git fetch origin && git checkout develop && git reset --hard origin/develop
   python3 scripts/dev-tools/ci_poll.py          # last runs + conclusions
   cd scripts/dev-tools && npm install && cd ../..   # jsdom for the JS harnesses
   ```

5. Working rules that were standing in every session so far:

   - Surgical, minimal diffs. No rewrites of working subsystems.
   - Commit + push immediately after every coherent milestone — never let
     work pile up unpushed (a sandbox reset loses it).
   - `develop` is the working branch; CI cuts `X.Y.Z-dev.N` prereleases on
     every push. `main` is production; merges there cut formal releases.
   - Do not reset or force-push. Do not touch release configuration without
     a reason.

## 2. Version scheme

- Base version currently `1.4.1` (dev counter at `1.4.1-dev.30+`).
- Dev versionCode: `MAJOR*10_000_000 + MINOR*100_000 + PATCH*100 + dev.N`.
- Formal release: same formula, `+100` added. Verify any APK with
  `python3 scripts/dev-tools/verify_apk_version.py <apk> <expected>`.

## 2b. Release channel status (update when PR #3 merges)

Open PR #3 ("Develop", develop → main) is the standing release-merge PR,
opened and merged by the **maintainer** (PR #1/#2/#4 were all merged by
Abasing — sessions never click the release merge themselves). On
2027-01-02 the PR sat unmergeable because main's release merges held
icon/string resolutions never back-ported; merge `7253fb6` brought main
into develop with develop verified as the superset (main had zero
unique strings; its icon art predates the QR-branded set), and PR CI
went green on it. After the maintainer merges, cut a formal version and
sync main back if any conflict resolution happened on main.

## 3. CI map

| Workflow | Trigger | What it does |
| --- | --- | --- |
| `dev_build.yml` | push to `develop` | unit tests, signed dev APK, `X.Y.Z-dev.N` prerelease |
| `android_build.yml` | manual / release | signed release APK |
| `desktop-visual.yml` | push to `develop` | builds the Windows app, runs the visual selftest harness, uploads screenshots |
| `release.yml` / `main_release.yml` | push/PR to `main` | formal release cut |

Poll a run end to end with `poll_run.sh <run-id>`; fetch logs with
`ci_logs.py`. Kotlin edits must pass `kotlin_balance2.py <file>` (brace
balance) before push — it catches the truncation mistakes that once ate
several CI cycles.

## 4. Tool inventory — `scripts/dev-tools/`

Local verification stack (no Android SDK in the sandbox; builds happen in CI):

- `mock_airslice_v2.py` — faithful Python mock of `LocalServerEngine`'s full
  guest surface (PIN cookie handshake, NDJSON listings, uploads). Serves the
  real `app/src/main/assets/web` so a headless browser drives the genuine UI.
  Env: `MOCK_PORT`, `MOCK_PIN=on|off`, `MOCK_UPLOADS=on|off`,
  `AIRSLICE_REPO` (defaults to the standard clone location).
- `browser_sim_test.sh`, `test_guest_ui.js`, `test_ndjson_client.js`,
  `verify_new_header.js`, `verify_new_header2.js`, `test_glue_recovery.js` —
  headless-browser / node scenarios against the mock.
- `browser_failpaths_test.sh <port> block|limit` — host-rejection browser
  runs: DEVICE_BLOCKED listing card and DEVICE_LIMIT pairing refusal.
  Coverage as of 2027-01-02: the sim suite drives boot/pairing, listing,
  search, lightbox image/audio/video branches (stream mount, byte-Range,
  media-info badges), keyboard nav, playback resume (seeded restore +
  organic save), batch selection, sort controls, upload gating, and
  remembered-device resume — 55/56/49/48 across the pin/upload matrix.
- `test_upload_approval.py` — end-to-end guest upload approval in a real
  browser: pending gate, host approve/deny (via the mock's `/mock/approve`
  and `/mock/deny` stand-ins for the phone's live card), upload completion,
  and the one-approval-consumed rule (`consumeIfApproved` parity).
- `test_zip_download.py` — end-to-end ZIP batch download in a real browser:
  select-all, batch bar, confirm modal, real downloaded archive unpacked and
  verified against the mock corpus, plus the 401 auth gate on the route.
- `gen_mock_media.py` — generates the mock media corpus.
- `ci_poll.py`, `ci_logs.py`, `poll_run.sh`, `watch_ci.sh`,
  `validate_ci_changes.py`, `validate_workflows.py` — GitHub Actions
  status, logs and workflow linting.
- `verify_apk_version.py` — versionCode/versionName verification of built
  APKs against the formula above.
- `kotlin_balance.py`, `kotlin_balance2.py`, `check_braces.py`,
  `structural_check.py`, `check_elf_16kb.py` — static pre-push checks
  (brace balance, ELF 16 KB alignment sanity).
- `theme_token_pass.py`, `theme_white_pass.py` — design-token consistency
  checks over the guest web assets.
- `harness_hist.js`, `harness_raw_socket.js`, `harness_scope_root.js` —
  HTTP keep-alive / NIO patcher byte-level harnesses (the CRLF-header
  regression family).
- `fuzz_get_directory_content.py` — fuzzes the desktop host engine's
  directory resolution.
- `simulate_device_listings.py`, `simulate_handover_logic.py`,
  `simulate_dev_plan.sh` — device-listing and handover logic simulators;
  release-slot planning.
- `desktop_ui_smoke.sh` — 13-assertion desktop UI smoke suite over the
  real app under Xvfb (see section 5b for the environment setup).
- `mock_airslice_server.py`, `mock_airslice_server.js` — older mocks kept
  for reference (v2 supersedes them).
- `package.json` / `package-lock.json` — jsdom dependency for every JS
  harness above; `npm install` once after cloning.
- `make_icon_from_master.py`, `make_launcher_icon.py`, `make_web_icons.py`,
  `render_playstore_icon.py`, `preview_branded_qr.py` — brand-asset
  generators: favicon/launcher/web icons and the branded QR preview,
  all derived from the master icon strip.
- `rebrand_android.sh`, `rebrand_desktop.sh` — the package/id/asset
  rebrand toolchains used for the Abasing rename.
- `emoji_census.py`, `find_emojis.py` — emoji audit/purge scans over
  user-facing strings (rebrand QA).
- `patch_keepalive_returns.py`, `patcher_sim.js` — the NIO keep-alive
  patcher surgery script and its byte-level simulator (CRLF-header
  regression family; also see the `harness_*.js` files).

## 5. Product state at the time of writing

- All three surfaces share one design language: the guest web design system
  is the source of truth; the Windows app was rebuilt 1:1 on it (PR #4).
- Android: host + guest in one APK; NextPlayer engine (Media3 + NextLib
  FFmpeg fallback), thumbnails, device limit, motion/haptics settings,
  device audit history, QR + PIN + 1-tap approval pairing.
- Windows: native Rust/egui with bundled mpv (HEVC/10-bit/DTS/TrueHD),
  library browsing, search-across-roots (text queries AND the
  Videos/Photos/Audio pills stream recursive /api/search type queries —
  wire parity with the guest), selective folder sharing,
  two-way transfer host, Live Camera viewer (OpenH264 decode, mirror/torch/
  fit/fill/rotate/record; the control dock wraps to fit the stage),
  installer + portable zip from CI. UI interactions verified by the
  Xvfb screenshot harness + `desktop_ui_smoke.sh` (see section 5b):
  stable card hover/checkbox clicks, Enter search submit, guest-faithful
  card subtitles, single host-sheet title, pinned Start Hosting CTA,
  Material folder glyph, batch bar with total size, resume pill that
  resumes, search clear (x), --size/--share flags.
- Guest web: ArtPlayer, byte-range streaming, thumbnails, uploads with
  host approval, ZIP/batch downloads, camera preview entry point while
  Live Camera runs.
- Live Camera end-to-end (CameraX → H.264 → desktop viewer) with a CI
  fake-camera harness that drives the real UI via synthetic clicks
  (`scripts/mock_phone.py`, `desktop/fixtures/`).
- Visual proof screenshots live in `docs/screenshots/ui-rebuild/`.

## 5b. Desktop UI screenshot harness (Linux/Xvfb) — added 2027-01-02

The Windows desktop app runs HEADLESS in the Linux sandbox and is driven
with real input; screenshots monitor every change. Setup that survived
only in the home dir — recreate it after an environment reset:

1. Rust: `curl https://sh.rustup.rs | sh -s -y --profile minimal`
   (PATH += ~/.cargo/bin). Build: `cd desktop && cargo build --release`.
2. `Xvfb` + `ffmpeg` (x11grab) are preinstalled. Missing shared libs were
   fetched with `apt-get download <pkg> && dpkg -x` into `~/.local/lib`:
   `libxkbcommon-x11-0` (+ symlink `libxkbcommon-x11.so`),
   `libxcb-xkb1`, `libxtst6`, `libxdo3` (for xdotool),
   `mesa-vulkan-drivers` (lavapipe ICD copied to
   `~/.local/share/vulkan/icd.d/lvp_icd.json` with an absolute
   `library_path` → `~/.local/lib/vk/libvulkan_lvp.so`). eframe 0.38
   defaults to wgpu → Vulkan → lavapipe renders it.
3. Harnesses (repo): `scripts/shoot_desktop.sh` (single run, frames via
   ffmpeg) and `scripts/scenario_run.sh <outdir> <planfile> [app args…]`
   — plan lines: `sleep/shot/click/dclick/move/type/key/drag/resize/
   scroll/scrollup/mark`, coordinates are WINDOW-relative (the script
   reads the window geometry). App args: `--fake-phone <pin>`,
   `--fake-camera`, `--selftest <secs> <diag.jsonl>`, `--ppp 1.5`,
   `--size 860x560` (explicit logical window size — min-layout checks,
   overrides the harness's fit-to-screen default), `--share <folder>`
   (pins + starts hosting like the Explorer context menu),
   `--record-at/--switch-at`. `AIRSLICE_DEBUG_CLICKS=1` prints
   open_or_play/toggle_selection branches to /tmp/app-run.log.
4. Known traps: pkill stale airslice-desktop first; the window is
   1120x740 — Xvfb screen smaller than that clips it (resize via xdotool
   works but can stall the GL paint on the unmanaged window; prefer
   `--ppp` for scaled-layout checks); xdotool needs
   `windowfocus` before `type`/`key`; egui checkbox rects sit at
   footer-right −24px, center y = card bottom − CARD_FOOTER_H/2.
   CAPTURE-ONLY ARTIFACT: clicking anywhere inside the search capsule's
   right zone (~screen 940-975, y≈62 — xdotool-inert or not) makes the
   Vulkan WSI present black from then on (frames shrink to ~3.4 KB).
   gdb shows the main thread healthy in epoll_wait and the selftest
   diag keeps recording normal state — the APP is fine, only the
   presented surface dies. Use the diag (not post-click frames) to
   verify behavior through that zone, or click other regions.

Desktop UI verified this way so far (commits ae4b8c9 → 865f9cc):
card-checkbox hover oscillation (clicks fell through to the card),
search-submit focus race, guest-faithful card subtitles (location line
only in search results), duplicate host-sheet title, host CTA under the
fold, camera dock overflow → wrap, Material folder glyph, batch-bar
size, resume pill actually resuming, problem-card icon, sort-dir button
chrome, always-on play overlay, and the media pills streaming recursive
type searches (/api/search?type=…&path=…) — including the fake phone
now honoring q/type.

## 6. Engineering mandate status (the "overhaul" task)

The governing prompt is the big AirSlice overhaul execution mandate
(research → knowledge base → audit → design system → platform work →
report). Status as of this file's last update:

- [x] Unified design system across guest web / Windows / Android
      (implemented in product code; see `docs/screenshots/ui-rebuild/`).
- [x] Windows native rebuild on the guest design system (PR #4).
- [x] Guest web design-system alignment, thumbnails, camera preview.
- [x] Android thumbnails, device limit, motion/haptics settings,
      device audit, keep-alive CRLF root-cause fix.
- [x] Live Camera + fake-camera CI selftest harness.
- [x] `docs/research/environment-report.md` — sandbox/storage baseline
      (9.9 GB disk / 7.4 GB free, 2 cores, 3.9 GiB RAM; HCA-UI excluded
      by storage policy, principles-only).
- [x] `docs/research/airslice-reference/` — permanent knowledge base
      (INDEX + 20 sections + 5 dataset reports + 10 pattern recipes),
      fed by the five Hugging Face datasets probed via
      `scripts/dev-tools/hf_probe.py` / `hf_samples.py`.
- [x] `docs/engineering/current-state-audit.md` — two a11y defects
      confirmed, risks documented, fix order stated.
- [x] Audit fixes implemented + browser-verified: dialog semantics,
      focus trap, focus restore, live regions, real alt text
      (`test_a11y_dialogs.py` PASS; mock media corpus now in-repo).
- [x] `docs/engineering/overhaul-report.md` — final report written and
      committed (`6654a8f`); mandate fully closed.

Update this checklist whenever a phase lands. Commit + push right away.

## 7. Repository documentation map

- `README.md` — product overview, playback engine, known limits, releases.
- `desktop/README.md` — Windows build notes.
- `docs/SESSION-STATE.md` — this file.
- `docs/research/` — environment report + AirSlice reference library
  (grows as the mandate phases land).
- `docs/engineering/` — audit + overhaul report (same).
- `docs/screenshots/` — visual QA evidence.
