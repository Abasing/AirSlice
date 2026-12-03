# AirSlice Desktop (native Windows app)

Native Windows client for the AirSlice phone server. Same idea as the web UI, but
playback runs on **mpv** instead of the browser, so every codec the phone serves
actually plays: **HEVC / H.265 / x265 .mkv**, 10-bit, DTS, TrueHD and friends that
Chrome guests cannot decode.

- Built with Rust + egui (no Electron, no Chromium, no webview). Idle RAM stays in
  the tens of megabytes; mpv only wakes up when you play something.
- Browse the phone's shared storage, stream instantly over Wi-Fi / hotspot / USB.
- Recursive search streams matches while the phone is still scanning.
- Video plays in an mpv window with its full on-screen controls; the app sidebar
  mirrors pause / seek / speed / volume over mpv's IPC pipe.

## Build

```
cargo build --release      # inside desktop/
```

CI produces `AirSlice-Windows.zip` (GitHub Actions artifact) containing
`AirSlice.exe` plus a bundled static `mpv.exe`.

## Themed installer

`desktop/installer/` builds `fluxlink-installer`, a small egui app that reuses the
client's dark Apple-style theme and swaps the native Windows chrome for a seamless
custom title bar (drag surface plus painted minimize / maximize / close buttons). It
copies the `FluxLink.exe` and `mpv.exe` sitting next to it into a folder of your choice,
optionally creates desktop and Start menu shortcuts, and registers an HKCU uninstall
entry that runs a generated `uninstall.ps1` — no admin rights needed. CI bundles the
installer into the release zip alongside the app and mpv, so the same download works as
a portable zip or a one-click themed setup, and uninstalling from Windows Settings
removes everything it touched.

## mpv lookup

At playback the app looks for `mpv.exe` next to `AirSlice.exe`, then in an
`mpv/` subfolder, then on `PATH`. The CI package ships mpv; without it, install
mpv or drop `mpv.exe` beside the app.

## Roadmap

- Embed mpv inside the app window (child HWND) for a single-window player.
- Share PC folders back to the phone / other guests (PC as a host).
- Per-request audio track picker for multi-audio files.
