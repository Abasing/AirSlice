# AirSlice

Stream the videos and files on your phone to any browser on the same network. No internet needed, nothing to install on the other side — open the link and watch.

## What it does

- Your phone hosts the files. Guests open the URL in a browser on a laptop, tablet, or another phone.
- Connect over Wi-Fi hotspot, a home router, or a USB cable (USB tethering).
- A real web player: subtitles (SRT/ASS/VTT with time offset), audio track switching, playback speed, aspect ratio, flip, screenshots, picture-in-picture, keyboard shortcuts.
- Videos stream as byte ranges straight off storage, so multi-GB files scrub instantly and the phone's memory stays flat.
- 4-digit PIN lock, QR pairing, and 1-tap approval, so only people you allow can browse.
- File uploads, folder and batch ZIP downloads, video thumbnails.
- **Live Camera**: use the phone as a camera for the Windows app — a real camera feed from the hardware cameras, not a screen share (see below).
- A native Windows desktop app (Rust, no Electron) that plays everything the browser can't — see below.

## Getting started

1. Grab the latest APK from [Releases](https://github.com/Abasing/AirSlice/releases). Development builds are the numbered prereleases (`dev-1`, `dev-2`, ...) cut from every code change on `develop`.
2. Open AirSlice and start the server.
3. Connect the other device to the same Wi-Fi, or plug in a USB cable and enable USB tethering.
4. Scan the QR code or type the shown URL, enter the PIN, watch.

## Windows desktop app

Guests on Windows can skip the browser entirely. `AirSlice.exe` is a native Rust client (no Electron, no webview, tens of MB of RAM) with the same library browsing and search, but playback runs on bundled **mpv** — so HEVC/H.265 x265 .mkv movies, 10-bit video and DTS/TrueHD audio play the same way they do on the phone itself. Grab `AirSlice-Windows.zip` from the Windows Desktop Build workflow artifacts.

## Live Camera

Turn the phone into a wireless camera for the Windows app: it captures directly from the camera hardware through CameraX, encodes H.264 on the phone's video encoder, and streams to a full-screen viewer inside the Windows app — no screen mirroring, no OBS, no browser.

**On the phone:** start the server, open Live Camera from Home, tap Start. The camera keeps streaming with the app in the background (foreground service), the notification has a Stop action, and the screen shows the local preview, the connected PC, resolution/fps/bitrate stats.

**On the PC:** connect to the phone once (PIN pairing, like file browsing), then click **Live Camera** in the title bar — or, on the connect screen, the Live Camera action on a discovered phone pairs and opens the viewer in one step. The viewer renders the feed edge-to-edge on black with aspect preserved, Fit/Fill modes, a mirror toggle (on by default for the front camera), front/back switching, resolution and bitrate pickers, a torch toggle when the active lens has a flash unit, one-click recording to MP4 (`Videos\AirSlice`), and auto-hiding controls. `F11` fullscreen, `Esc` exit, `M` mirror, `F` fit/fill, `Space` pause, `R` rotate the picture 90° (manual override of the automatic orientation), `C` record, `S` switch camera.

**Mirror and torch are shared session controls:** flipping either side updates both — the phone owns the state and broadcasts changes, so the phone's Flip/Torch tiles and the desktop's Mirror/Torch buttons always agree. The desktop view also follows the phone's physical orientation (landscape stays upright even with the system rotation lock off). Prolonged streaming lowers the bitrate automatically as the phone heats up, so the picture degrades in quality before it degrades in delay.

**In the browser:** the guest web UI gets a camera entry point in the header while Live Camera is running — a JPEG preview from the phone's camera with the same dock (mirror, fit/fill, camera switch, torch, disconnect). Browsers can't reach the raw H.264 stream over plain HTTP, so the guest sees a preview-quality feed; the Windows app keeps the full-quality stream. The camera serves one viewer at a time in either direction — a guest and a desktop cannot watch simultaneously, and each is told so clearly.

**Quality:** the phone only advertises profiles its camera and H.264 encoder both support — 720p/1080p at 30 fps everywhere, 1080p60 and 4K where the hardware allows (a Galaxy S22 Ultra does all four). Bitrate adapts down automatically on a congested link and recovers when it clears.

**Privacy:** the camera endpoint exists only while you have Live Camera started, needs no new permissions beyond the existing camera permission, and a PC can only reach it through the same PIN/approval pairing as everything else — each connection exchanges a single-use grant minted over the authenticated HTTP session. The microphone is never touched. A second PC is refused while one is streaming, and the stream stops the moment you tap Stop, swipe the app away, or disconnect.

**Connection modes:** same as file sharing — Wi-Fi hotspot, home router, or USB tethering (the stream is ordinary TCP on the same network path).

## Known limits

- In browsers, HEVC/H.265 videos play sound but no picture unless the guest's machine has hardware HEVC decoding — Chrome doesn't ship a software decoder for it. The player warns you when it detects this. H.264, VP9 and AV1 are fine; Windows guests get full HEVC through the desktop app. The **Android app** plays HEVC natively (hardware MediaCodec, with FFmpeg software fallback), so this limit is browser-only.
- The server picks the audio track for MP4 files before streaming, because Chromium exposes no `audioTracks` API to switch them client-side. The Android app switches audio tracks natively instead.
- The USB tethering path is implemented and unit-tested at the interface-detection level, but hasn't been verified against real RNDIS/NCM hardware yet. If you try it, report what you see.
- The player streams the original file and never re-encodes. If a video looks soft on a big screen, that's the source resolution, not the transfer.
- Live Camera decodes H.264 in software inside the Windows app (OpenH264), which comfortably handles 1080p60 and 4K30 on a modern PC but is heavier than mpv's hardware decode. One PC can view the camera at a time. On phones whose camera pipeline refuses the two-stream preview combination, the phone shows a placeholder instead of a local preview while the PC stream stays unaffected.

## Playback engine

The Android guest player runs the same engine Next Player (github.com/anilbeesetti/nextplayer) ships: Media3/ExoPlayer with the platform hardware decoders first, and the bundled **NextLib** FFmpeg software decoders (`io.github.anilbeesetti:nextlib-media3ext`) stepping in whenever a track can't be decoded in hardware — DTS/AC3/EAC3 audio, unusual HEVC profiles, AV1 without hardware support. Subtitles go through the FFmpeg/libass path too: embedded ASS/SSA render with full styling, PGS/VobSub/DVB bitmaps decode, and sidecar .srt/.ass files can be loaded from the picker. The playback sheet exposes NextPlayer's runtime decoder switch (Auto / Hardware / Software / FFmpeg), per-track audio and subtitle pickers, speed and aspect controls.

## Branches & releases

- `develop` — all development happens here. Every push runs the unit tests and cuts a signed `X.Y.Z-dev.N` prerelease (e.g. `1.4.0-dev.3`); the counter resets when the base version changes.
- `main` — the production branch. Merging `develop` into `main` (manually) cuts one formal `X.Y.Z` release marked Latest, whose changelog is every commit since the previous formal release. Formal APKs and dev APKs share one signing key, so dev builds update in place into releases.
- `versionCode` is derived from the version name (`MAJOR*10,000,000 + MINOR*100,000 + PATCH*100 + devCounter`), so a formal release always outranks the dev builds of its base version.

## Building

```
./gradlew assembleDebug
```

## Third-party code

- **NextLib / Next Player** (github.com/anilbeesetti/nextlib, github.com/anilbeesetti/nextplayer) — FFmpeg software decoders and subtitle stack for Media3, licensed **GPL-3.0**. The distributed APK therefore incorporates GPL-3.0 components; the corresponding source is available at the links above.
- **ArtPlayer** (vendored for the web guest UI) — MIT.
- **ZXing** (QR scanning) — Apache-2.0.
- **OpenH264** (github.com/cisco/openh264, via the `openh264` Rust crate) — H.264 decoder for the Live Camera viewer in the Windows app, licensed **BSD-2-Clause**.

## License

MIT.
