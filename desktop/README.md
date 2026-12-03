# FluxLink Desktop (native Windows app)

Native Windows client for the FluxLink phone server. Same idea as the web UI, but
playback runs on **mpv** instead of the browser, so every codec the phone serves
actually plays: **HEVC / H.265 / x265 .mkv**, 10-bit, DTS, TrueHD and friends that
Chrome guests cannot decode.

- Built with Rust + egui (no Electron, no Chromium, no webview). Idle RAM stays in
  the tens of megabytes; mpv only wakes up when you play something.
- Browse the phone's shared storage, stream instantly over Wi-Fi / hotspot / USB.
- Recursive search streams matches while the phone is still scanning.
- Video plays in an mpv window with its full on-screen controls; the app sidebar
  mirrors pause / seek / speed / volume over mpv's IPC pipe.
- Phones on the same LAN announce themselves (LocalSend-style UDP discovery), so
  connecting is a tap, not an IP-typing exercise.
- The app updates itself in one click straight from the official GitHub releases.

## Build

```
cargo build --release      # inside desktop/
```

CI publishes a GitHub release tagged `desktop-vX.Y.Z` (version read from
`desktop/Cargo.toml`) with two assets:

- `FluxLink-Setup.exe` — the themed installer, **fully self-contained**: the app
  and mpv are embedded inside the setup exe, so downloading just that one file is
  enough to install everything.
- `FluxLink-Windows.zip` — the portable copy (`FluxLink.exe` + `mpv.exe` +
  README) for no-install use.

## Themed installer

`desktop/installer/` builds `fluxlink-installer`, a small egui app that reuses the
client's dark Apple-style theme and swaps the native Windows chrome for a seamless
custom title bar (drag surface plus painted vector minimize / maximize / close
buttons). CI hands it the packaged zip via `FLUXLINK_PAYLOAD` and `build.rs` embeds
it with `include_bytes!`, so the setup exe never depends on files sitting next to
it. It installs into a folder of your choice (default `%LOCALAPPDATA%\FluxLink`),
optionally creates desktop and Start menu shortcuts, and registers an HKCU
uninstall entry that runs a generated `uninstall.ps1` — no admin rights needed,
and uninstalling from Windows Settings removes everything it touched. Dev builds
without `FLUXLINK_PAYLOAD` embed a placeholder and instead copy payload files
found next to the installer exe, so `cargo run` keeps working.

## Self-updates

Both install flavors self-update in one click: the app walks the public releases
list, downloads the newer `FluxLink-Windows.zip`, stages the new binaries and
performs a rename-and-replace patch (`FluxLink.exe.old` cleanup on next boot), so
manual zip installs stay updateable too.

## mpv lookup

At playback the app looks for `mpv.exe` next to `FluxLink.exe`, then in an
`mpv/` subfolder, then on `PATH`. The CI package ships mpv; without it, install
mpv or drop `mpv.exe` beside the app.

## Roadmap

- Embed mpv inside the app window (child HWND) for a single-window player.
- Share PC folders back to the phone / other guests (PC as a host).
- Per-request audio track picker for multi-audio files.
