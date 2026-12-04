# AirSlice

Stream the videos and files on your phone to any browser on the same network. No internet needed, nothing to install on the other side — open the link and watch.

## What it does

- Your phone hosts the files. Guests open the URL in a browser on a laptop, tablet, or another phone.
- Connect over Wi-Fi hotspot, a home router, or a USB cable (USB tethering).
- A real web player: subtitles (SRT/ASS/VTT with time offset), audio track switching, playback speed, aspect ratio, flip, screenshots, picture-in-picture, keyboard shortcuts.
- Videos stream as byte ranges straight off storage, so multi-GB files scrub instantly and the phone's memory stays flat.
- 4-digit PIN lock, QR pairing, and 1-tap approval, so only people you allow can browse.
- Shared clipboard between the phone and browsers, file uploads, folder and batch ZIP downloads, video thumbnails.
- A native Windows desktop app (Rust, no Electron) that plays everything the browser can't — see below.

## Getting started

1. Grab the latest APK from [Releases](https://github.com/Abasing/AirSlice/releases). Development builds are the numbered prereleases (`dev-1`, `dev-2`, ...) cut from every code change on `develop`.
2. Open AirSlice and start the server.
3. Connect the other device to the same Wi-Fi, or plug in a USB cable and enable USB tethering.
4. Scan the QR code or type the shown URL, enter the PIN, watch.

## Windows desktop app

Guests on Windows can skip the browser entirely. `AirSlice.exe` is a native Rust client (no Electron, no webview, tens of MB of RAM) with the same library browsing and search, but playback runs on bundled **mpv** — so HEVC/H.265 x265 .mkv movies, 10-bit video and DTS/TrueHD audio play the same way they do on the phone itself. Grab `AirSlice-Windows.zip` from the Windows Desktop Build workflow artifacts.

## Known limits

- In browsers, HEVC/H.265 videos play sound but no picture unless the guest's machine has hardware HEVC decoding — Chrome doesn't ship a software decoder for it. The player warns you when it detects this. H.264, VP9 and AV1 are fine; Windows guests get full HEVC through the desktop app.
- The server picks the audio track for MP4 files before streaming, because Chromium exposes no `audioTracks` API to switch them client-side.
- The USB tethering path is implemented and unit-tested at the interface-detection level, but hasn't been verified against real RNDIS/NCM hardware yet. If you try it, report what you see.
- The player streams the original file and never re-encodes. If a video looks soft on a big screen, that's the source resolution, not the transfer.

## Building

```
./gradlew assembleDebug
```

Pushes to `develop` run the unit tests and publish a debug APK automatically.

## License
This is a fork of [EngAnasMuhammad/AirSlice](https://github.com/EngAnasMuhammad/AirSlice) (MIT), rebuilt into a proper local media streaming app.

MIT, same as the original project. 
