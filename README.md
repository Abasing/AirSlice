# AirSlice

Stream the videos and files on your phone to any browser on the same network. No internet needed, nothing to install on the other side — open the link and watch.

## What it does

- Your phone hosts the files. Guests open the URL in a browser on a laptop, tablet, or another phone.
- Connect over Wi-Fi hotspot, a home router, or a USB cable (USB tethering).
- A real web player: subtitles (SRT/ASS/VTT with time offset), audio track switching, playback speed, aspect ratio, flip, screenshots, picture-in-picture, keyboard shortcuts.
- Videos stream as byte ranges straight off storage, so multi-GB files scrub instantly and the phone's memory stays flat.
- 4-digit PIN lock, QR pairing, and 1-tap approval, so only people you allow can browse.
- File uploads, folder and batch ZIP downloads, video thumbnails.
- A native Windows desktop app (Rust, no Electron) that plays everything the browser can't — see below.

## Getting started

1. Grab the latest APK from [Releases](https://github.com/Abasing/AirSlice/releases). Development builds are the numbered prereleases (`dev-1`, `dev-2`, ...) cut from every code change on `develop`.
2. Open AirSlice and start the server.
3. Connect the other device to the same Wi-Fi, or plug in a USB cable and enable USB tethering.
4. Scan the QR code or type the shown URL, enter the PIN, watch.

## Windows desktop app

Guests on Windows can skip the browser entirely. `AirSlice.exe` is a native Rust client (no Electron, no webview, tens of MB of RAM) with the same library browsing and search, but playback runs on bundled **mpv** — so HEVC/H.265 x265 .mkv movies, 10-bit video and DTS/TrueHD audio play the same way they do on the phone itself. Grab `AirSlice-Windows.zip` from the Windows Desktop Build workflow artifacts.

## Known limits

- In browsers, HEVC/H.265 videos play sound but no picture unless the guest's machine has hardware HEVC decoding — Chrome doesn't ship a software decoder for it. The player warns you when it detects this. H.264, VP9 and AV1 are fine; Windows guests get full HEVC through the desktop app. The **Android app** plays HEVC natively (hardware MediaCodec, with FFmpeg software fallback), so this limit is browser-only.
- The server picks the audio track for MP4 files before streaming, because Chromium exposes no `audioTracks` API to switch them client-side. The Android app switches audio tracks natively instead.
- The USB tethering path is implemented and unit-tested at the interface-detection level, but hasn't been verified against real RNDIS/NCM hardware yet. If you try it, report what you see.
- The player streams the original file and never re-encodes. If a video looks soft on a big screen, that's the source resolution, not the transfer.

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

## License

MIT.
