# AirSlice Desktop (native Windows app)

Native Windows client for the AirSlice phone server. Same idea as the web UI, but
playback runs on **mpv** instead of the browser, so every codec the phone serves
actually plays: **HEVC / H.265 / x265 .mkv**, 10-bit, DTS, TrueHD and friends that
Chrome guests cannot decode.

- Built with Rust + egui (no Electron, no Chromium, no webview). Idle RAM stays in
  the tens of megabytes; mpv only wakes up when you play something.
- Fluent-2 / OLED interface: seamless title bar with live pills, a nav rail
  (Stream & Media / File Relay / This PC Host / Shared Clipboard / Settings),
  and a 16:9 media grid with phone-generated thumbnails.
- Browse the phone's shared storage, stream instantly over Wi-Fi / hotspot / USB.
- Recursive search streams matches while the phone is still scanning.
- Video plays in an mpv window with its full on-screen controls; the app mirrors
  pause / seek / speed / volume over mpv's IPC pipe, with hardware decoding
  (D3D11VA / NVDEC) on by default.
- Zero-bloat resume: a single capped `playback_state.json` remembers timestamps,
  draws 2px progress hairlines on partially watched cards and shows a
  "Continue watching" pill plus a non-blocking "Resumed at … • Start Over" toast.
- **Share from This PC**: pin folders (drag-and-drop works), and the app hosts
  them back to every AirSlice peer — phones see the PC in discovery, any browser
  can browse `http://<pc-ip>:8080`, and other AirSlice clients can pair with it
  directly. Only pinned folders are reachable; private mode goes fully unlisted
  behind a passphrase.
- Phones and PCs on the same LAN announce themselves (LocalSend-style UDP
  discovery), so connecting is a tap, not an IP-typing exercise.
- The app docks into a dynamic-island pill (top island or right edge, your
  choice) that keeps playback state visible while out of the way.
- The app updates itself in one click straight from the official GitHub releases.

## Build

```
cargo build --release      # inside desktop/
```

CI publishes a GitHub release tagged `desktop-vX.Y.Z` (version read from
`desktop/Cargo.toml`) with two assets:

- `AirSlice-Setup.exe` — the themed installer, **fully self-contained**: the app
  and mpv are embedded inside the setup exe, so downloading just that one file is
  enough to install everything.
- `AirSlice-Windows.zip` — the portable copy (`AirSlice.exe` + `mpv.exe` +
  README) for no-install use.

## Themed installer

`desktop/installer/` builds `airslice-installer`, a compact obsidian setup window
(430px, prototype-matched): hardware-card option rows with painted switches
(Start with Windows, Explorer context menu, shortcuts), an inline destination
drawer, a single white progress bar, and the same dynamic-island dock pill
(top or right). CI hands it the packaged zip via `AIRSLICE_PAYLOAD` and
`build.rs` embeds it with `include_bytes!`, so the setup exe never depends on
files sitting next to it. It installs into a folder of your choice (default
`%LOCALAPPDATA%\AirSlice`), registers an HKCU uninstall entry that runs a
generated `uninstall.ps1` — no admin rights needed, and uninstalling from
Windows Settings removes everything it touched, including the Run key and the
context-menu entries. Dev builds without `AIRSLICE_PAYLOAD` embed a placeholder
and instead copy payload files found next to the installer exe, so `cargo run`
keeps working.

## Self-updates

Both install flavors self-update in one click: the app walks the public releases
list, downloads the newer `AirSlice-Windows.zip`, stages the new binaries and
performs a rename-and-replace patch (`AirSlice.exe.old` cleanup on next boot), so
manual zip installs stay updateable too.

## mpv lookup

At playback the app looks for `mpv.exe` next to `AirSlice.exe`, then in an
`mpv/` subfolder, then on `PATH`. The CI package ships mpv; without it, install
mpv or drop `mpv.exe` beside the app.

## Roadmap

- Embed mpv inside the app window (child HWND) for a single-window player.
- Per-request audio track picker for multi-audio files.
