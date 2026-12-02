# ⚡ AirSlice v1.3.0 — High-Performance Android Local Web Server & HTTP 206 Media Streamer

![Kotlin](https://img.shields.io/badge/Kotlin-2.0%2B-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Release](https://img.shields.io/badge/Release-v1.3.0-10B981?style=for-the-badge)
![Platform](https://img.shields.io/badge/Android-API%2026%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![APK Size](https://img.shields.io/badge/APK%20Size-3.5%20MB-00C853?style=for-the-badge)

**AirSlice** (`com.anasdev.fluxlink`) is an offline-first, embedded HTTP file server and low-latency media streaming engine for Android. It transforms any Android device into a zero-configuration media server accessible from any desktop or mobile browser — guests pick one of three connection paths: shared Wi-Fi, a direct mobile hotspot, or a **USB tethering cable**. No internet connection and no client software installation are required on any guest device.

---

# Latest Release APK

Development builds from the `develop` branch and formal releases are published on this repository:

[Download from Releases](https://github.com/Abasing/AirSlice/releases) — the latest automated development build is always available as a numbered prerelease (`dev-N`).

---

# Development

This repository is the actively maintained fork of [EngAnasMuhammad/AirSlice](https://github.com/EngAnasMuhammad/AirSlice) (MIT License), focused on turning the file server into a reliable local media streaming experience. Recent work on `develop`:

- **🎬 ArtPlayer-powered guest theater:** the bare browser controls were replaced with a vendored [ArtPlayer](https://github.com/zhw2590582/ArtPlayer) engine exposing playback speed, aspect ratio, flip, screenshot, picture-in-picture, fullscreen, keyboard shortcuts, audio track selection, and sidecar subtitles (`SRT`/`ASS`/`VTT`) auto-loaded from the same folder, with a time offset control for resyncing drifted tracks.
- **🔌 USB tethering as a first-class connection mode:** `rndis`/`usb`/`ncm` interfaces are classified separately from hotspot interfaces, the wired link is preferred when no hotspot guests are already streaming, and the mode is surfaced on the host dashboard and the guest connection badge — so watching over a cable no longer shows a misleading hotspot address.
- **🛡️ Hardened HTTP engine:** 30-second client read timeouts, header count and line length caps, RFC 9110 range semantics with `HEAD` support on media endpoints, and file endpoints restricted to the shared storage root.
- **🔁 Recoverable failures:** a failed folder load now renders the reason plus a retry action instead of a dead-end message.
- **🔊 Audio track switching that works in every browser:** Chromium only plays the first audio track of an MP4 and exposes no `audioTracks` API, so `/api/stream` accepts an `audio=` parameter that makes the chosen track the default by rewriting only the moov box — every box keeps its exact size, chunk offsets are untouched, and no re-encoding or second serving path is involved. The guest player lists the tracks (language, codec, channels) from the new `/api/media-info` endpoint and switches by reloading the stream at the current position.
- **🔍 Truthful quality and codec reporting:** the lightbox shows the source resolution badge, and a warning explains when the browser cannot decode the video codec (the black picture with working sound case) instead of failing silently.
- **🔢 Stable pairing PIN:** the PIN stays fixed for the whole server run; a host URL change rotates only the session token, and mode flickers no longer tear guest sessions down.
- **📦 Automated development builds:** every push to `develop` runs the unit test suite, builds a debug APK, tags `dev-N`, and publishes it as a prerelease with notes generated from the commits since the previous tag.

Hardware note: throughput claims and the USB tethering path (RNDIS/NCM handover on specific OEM builds) were not re-verified on physical devices in this fork; the unit test suite covers the interface classification, mode selection, range parsing and path-boundary logic, and the development builds verify compilation on every push.

## 🌟 What's New in Release v1.3.0

- **📋 Real-Time Shared Clipboard Manager (Web ↔ Android):**
  - **Thread-Safe RAM-Only Store:** In-memory rolling FIFO buffer (`ClipboardSessionStore`) holding up to 50 items (max 256 KB per item) with zero disk persistence and automatic wipe on server stop.
  - **3 Granular Privacy Sync Modes:** `OFF` (sync disabled), `RECEIVE_ONLY` (privacy shield: phone receives from browser, phone clips never exposed to web clients), and `TWO_WAY` (seamless bidirectional real-time sync).
  - **Live Web Frontend Workspace:** Embedded glassmorphism Clipboard card featuring long-polling real-time updates, manual push text input, 1-click clipboard copy with modern Clipboard API and `execCommand` HTTP fallback, and quick-clear controls.
  - **Android System Integration:** System Quick-Share Sheet integration (`ACTION_SEND` text/plain), notification quick-action trampoline (`ClipboardCopyReceiver`), and privacy filters guarding against `EXTRA_IS_SENSITIVE` clips.
  - **Hardened Security & Rate Limiting:** XSS protection with strict `textContent` DOM nodes, `Cache-Control: no-store` headers, and IP sliding-window rate limiter (30 clips/min).
- **📶 Dynamic Hotspot Client Tracking & Wi-Fi Auto-Fallback:** Real-time client IP traffic tracking on hotspot interfaces (`HotspotClientTracker`). When Mobile Hotspot is turned on with no clients connected, the topbar network pill intelligently indicates **Wi-Fi Router mode** if connected to Wi-Fi, preserving the Hotspot hint and settings shortcut.
- **🔌 Graceful Session & Socket Teardown on Host URL Handover (Wi-Fi ↔ Hotspot):** Active client sockets are tracked and cleanly severed (`HostUrlChangeHandler`) upon network transitions or IP changes. Automatically revokes pairing tokens, clears authenticated web cookies, and wipes pending connection approval requests to prevent stale cross-network session hijacking.
- **📱 Activity-Scoped Hilt ViewModel Injection:** Scoped `HomeViewModel` to `MainActivity` using `by viewModels()` (Hilt-injected Activity scope) to support Android Share Sheet intents and notification actions directly in standard Activity lifecycle callbacks (`onCreate` and `onNewIntent`) with full Hilt DI support and seamless Jetpack Compose state observation.

---

## 🌟 Previous Highlights (Release v1.2.1)

- **🛡️ Server Exit Confirmation & Lifecycle Guard:** Pressing the Android Back button on the home screen while the server is actively running now displays an interactive confirmation dialog with two explicit choices: **Keep Running in Background** or **Stop Server & Exit**.
- **🧹 Task Removal & Foreground Service Cleanup:** Integrated `onTaskRemoved` lifecycle handling in `ServerForegroundService` to safely tear down the active server engine, release hardware wake locks, and remove foreground notifications when the user swipes the app away from recent tasks.
- **📐 Adaptive Dialog Vertical Centering (Landscape & Portrait):** Re-engineered both `ServerExitConfirmDialog` and `ServerInspectorDialog` with `IntrinsicSize.Min`, `fillMaxHeight()`, and calibrated optical centering offsets in Landscape mode, ensuring title, icons, status badges, and action buttons remain balanced on all screen aspect ratios.
- **🌐 Web Client Login Window Localization:** Eliminated hardcoded strings in the browser authentication modal, aligning all login dialog labels, placeholders, and error messages with the active bilingual (English/Arabic RTL) translation system.
- **⚡ Local Server Engine IO & Math Optimizations:** Offloaded raw response header writing to `Dispatchers.IO`, modernized boundary clamping with Kotlin `.coerceAtMost()`, and refined exception filtering for cleaner server diagnostics.

---

## 🌟 Previous Highlights (Release v1.2.0)

- **🔄 Resilient Network Reconnection & Exponential Backoff:** Replaced immediate server shutdown on Wi-Fi/Hotspot transitions with an intelligent **exponential backoff retry cycle (2s → 4s → 8s → 16s → Graceful Stop)**. Server sockets and active authentication tokens remain preserved during transient network handovers, accompanied by a pulsing reconnecting status badge and countdown timer in the app.
- **🌐 End-to-End Bilingual Web Interface (Arabic & English with RTL):** The embedded web client now automatically syncs with the Android app's active language setting. Features a complete zero-dependency i18n dictionary for all UI buttons, modals, relative timestamps, and metadata attributes, alongside seamless CSS `[dir="rtl"]` bi-directional layout adaptation.
- **📦 Accidental Download Prevention & Safe Folder Archives:** Replaced ambiguous `ZIP` button labels with an explicit **Download Folder** prompt. Initiating folder or batch downloads now opens an interactive confirmation dialog with data-size warnings to prevent accidental large downloads on mobile.
- **📱 Native Mobile Browser History Navigation:** Integrated HTML5 History API (`pushState` / `popstate`). Pressing the Android hardware or gesture Back button now smoothly navigates up the directory hierarchy and dismisses open modal dialogs (lightbox/confirmation) instead of exiting the browser.
- **🖼️ Smooth Image Carousel & Mobile Lightbox Viewport:** Fixed photo carousel navigation and media player state isolation. Re-engineered the mobile file preview dialog to prevent viewport clipping and overflow in portrait mode.
- **📐 Adaptive Multi-Tier Topbar:** Reconfigured the web navbar into an adaptive multi-tier layout on mobile, keeping brand status, upload actions, folder download controls, live search, and flash storage meters perfectly aligned.

---

## 🌟 Previous Highlights (Release v1.1.2)

- **📷 Standards-Compliant ISO/IEC 18004 QR Code Generation:** Replaced mock/hash matrix rendering with a real, standards-compliant pure-math ZXing QR encoder (`com.google.zxing:core:3.5.3`). Supports instant phone camera recognition with proper hollow-ring finder patterns (`7x7` outer ring, `5x5` white ring, `3x3` inner square) and seamless one-scan browser auto-authentication.
- **🔔 Foreground Service Notification Reliability:** Ensured foreground service notification channel initialization and active URL updates execute properly with zero permission or notification delivery bottlenecks.
- **📦 Maintained Lean APK Footprint:** R8 stripped all unused 1D/2D symbologies, preserving an ultra-slim **3.53 MB** Release APK size.

---

## 🌟 Previous Highlights (Release v1.1.1)

- **🚀 Ultra-Slim 3.5 MB Release APK (95% Size Reduction):** Replaced heavy extended icon libraries with lightweight standalone Material vector assets and implemented crash-proof R8 resource/code shrinking (`-dontobfuscate`), dropping the Release APK size from 75 MB down to **3.51 MB**.
- **⚡ Draw-Phase Animation & Recomposition Isolation:** Isolated the status dot pulse animation into `Modifier.graphicsLayer` (Draw-phase execution with 0 recompositions) and encapsulated the 1-second server uptime ticker into an isolated `@Composable` element.
- **🛡️ Subsampled Thumbnail Memory Safety:** Enforced `RGB_565` bitmap configuration for in-memory subsampled image thumbnail decoding with explicit bitmap recycling to prevent GC pauses and memory spikes.

---

## 🌟 Previous Highlights (Release v1.1.0)

- **🔴 Interactive Morphing Power Control & Glassmorphic Top Bar:** Redesigned power button featuring a large circular Emerald Green control (`148.dp`) with a pulsing halo ring in Stopped mode that smoothly morphs (`AnimatedContent` + `spring`) into a top-docked **Translucent Glassmorphic Status Bar** with a 1-tap **Circular Red Stop Button (`48.dp`)**, centered live **Server Uptime Timer (`MM:SS`)**, and interactive **`PIN` Badge**.
- **⚙️ Expanded Material 3 Settings Workspace & Preferences:** Categorized preferences organized into **Appearance & Language** (Theme Mode, App Language), **Security & Access** (Dynamic Instant PIN Auth Toggle), **Server & Files** (Show Hidden `.files`, Custom Server Port `1024..65535`, Keep Screen On), and an **About** section with developer & GitHub repository links.
- **⚡ Full Bilingual RTL & LTR Support (Arabic & English):** Native per-app language switching (`AppCompatDelegate.setApplicationLocales`) with automatic RTL/LTR layout flipping, strict ASCII numeral enforcement (`0-9`) via `LocaleList("en")`, and auto-mirrored vector icons (`Icons.AutoMirrored`).
- **📐 Responsive Portrait & Landscape 2-Column Layouts:** Adaptive two-column row layout in Landscape mode featuring a horizontal QR + URL card with responsive LTR formatting so long IP addresses never clip.
- **⚡ Zero-Latency Client-Side Sorting & File Access Tracking:** Sorting toolbar in the Web UI for **Name**, **Date Modified**, **Last Accessed**, and **File Size** with ascending/descending toggles, directories-first grouping, and natural alphanumeric sorting (`Video_2.mp4` before `Video_10.mp4`).
- **🖼️ Zero-Footprint On-the-Fly WebP Thumbnails:** Concurrency-bounded (`Semaphore(8)`) in-memory WebP thumbnail generation with two-pass `RGB_565` subsampling and zero phone storage overhead.

---

## ✨ Engineering Highlights

- **🎬 True HTTP 206 Partial-Content Video Streaming:** Streams multi-gigabyte `4K`/`1080p` videos (`.mp4`, `.mkv`, `.webm`, `.mov`) directly from phone flash storage to an HTML5 `<video>` player with instant timeline scrubbing (`FileChannel` / byte-range seeking in less than `1ms`) and `O(1)` memory footprint.
- **🚀 20+ MB/s Zero-Copy & Pooled NIO Pipeline:** Leverages Zero-Copy Java NIO `FileChannel` transfers, a pre-allocated `512 KB` direct memory buffer pool (`DirectBufferPool`), and `1 MB` TCP socket buffers to sustain **15–22+ MB/s** wireless transfer speeds.
- **📦 Zero-Storage On-the-Fly ZIP Streaming:** Streams multiple files or entire directory trees directly over the network as a single `.zip` archive (`ZipOutputStream`) without writing temporary files to phone storage.
- **⚡ Smart Network Topology & Hotspot Priority Engine:** Inspects system `NetworkInterface` entries (`ap0`, `swlan0`, `wlan0`, `192.168.43.x`) and prioritizes **Direct Hotspot (Turbo Mode)** over standard home routers to bypass wireless half-duplex hairpinning.
- **🔐 Dual-Mode Security & Live Session Control:**
  - **4-Digit PIN & QR Session Token** authentication with a live, dynamic PIN bypass toggle in Settings.
  - **1-Tap Phone Approval:** Browser users can request instant access, triggering a live Material 3 **[Approve / Deny]** prompt on the Android device.
  - **Real-Time Client Activity Monitor:** Displays connected browsers on the phone dashboard with live activity badges (`▶ Streaming`, `⬇ Downloading`, `⬆ Uploading`, `👁️ Viewing`, `📁 Browsing`, `Online • Idle`) and a 1-tap **Session Kick/Revoke** button.
- **🖥️ Modern Single-Page Web Workspace (100% Offline):** Bundled inside Android `assets/` with dark-mode glassmorphism UI, client-side live search filter, interactive media theater lightbox modals, image carousels, multi-file selection with a floating batch bar, and a live upload speed/ETA meter (`MB/s` + `ETA`).

---

## 📊 Performance & Android Studio Telemetry

| Telemetry Metric                     | Measured Value (`com.anasdev.fluxlink`)           | Architectural Reason                                                                                                                                   |
|:-------------------------------------|:--------------------------------------------------|:-------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Release APK Size**                 | **`3.51 MB` (Down from 75 MB)**                   | Custom standalone Material vector assets paired with crash-proof R8 code/resource shrinking (`-dontobfuscate`).                                        |
| **App CPU Usage**                    | **`~8% – 10%`**                                   | OS-level NIO Zero-Copy (`FileChannel`) offloads packet transfer directly to the Linux kernel, keeping JVM user-space CPU usage minimal.                |
| **Memory Footprint (3 GB Transfer)** | **`92 MB` (Background) / `135 MB` (UI Active)**   | Strict `O(1)` streaming pipeline. Pre-allocated `DirectBufferPool` (reusable `512 KB` direct buffers) prevents heap expansion regardless of file size. |
| **Garbage Collection (GC) Events**   | **0 GC pauses during video scrub/stream**         | Pre-allocated direct buffer reuse and Draw-phase `graphicsLayer` animations eliminate allocation churn and JVM GC pauses.                              |
| **Background Process Survival**      | **Zero throughput drop when app is backgrounded** | Powered by an Android Foreground Service holding a `PARTIAL_WAKE_LOCK` and `WIFI_MODE_FULL_LOW_LATENCY` hardware lock.                                 |

---

## 🏗️ System Architecture

AirSlice follows **Clean Architecture + MVVM** with reactive Kotlin `StateFlow` state management:

```text
com.anasdev.fluxlink
├── data
│   ├── NetworkInfoProvider.kt        # Hotspot vs Wi-Fi interface scoring & callbacks
│   ├── HotspotClientTracker.kt       # Android 11+ ARP & HTTP client tracker for hotspot detection
│   ├── HostUrlChangeHandler.kt       # Graceful teardown of sockets, sessions, & rate limiters on URL change
│   ├── LocalServerEngine.kt          # Embedded HTTP Server Engine, HTTP 206 Range Streamer, ZIP Streamer
│   ├── ClipboardSessionStore.kt      # In-memory thread-safe FIFO clipboard repository (50 items, RAM-only)
│   ├── AndroidClipboardBridge.kt     # System clipboard manager bridge & notification fallback generator
│   ├── ClipboardCopyReceiver.kt      # BroadcastReceiver trampoline for notification 1-tap copy
│   ├── ClipboardRateLimiter.kt       # IP-based sliding window rate limiter for clipboard pushes
│   ├── SecurityManager.kt            # Dynamic 4-Digit PIN & Session Cookie Auth
│   ├── ConnectionApprovalManager.kt  # 1-Tap Approval State Machine
│   ├── ConnectedSessionManager.kt    # Live Client Session & Real-Time Activity Tracking
│   ├── FileAccessTracker.kt          # Thread-safe in-memory file & folder access tracker
│   ├── ThumbnailGenerator.kt         # Concurrency-Bounded In-Memory RGB_565 WebP Thumbnail Generator
│   ├── DirectBufferPool.kt           # Zero-GC 512 KB Reusable Direct Buffer Pool
│   ├── ServerDispatchers.kt          # Workload isolation via dedicated coroutine dispatchers
│   ├── LockManager.kt                # CPU WakeLock + Low-Latency Wi-Fi Lock
│   ├── FileManager.kt                # Directory metadata, MIME mappings, path-traversal validation
│   ├── VideoStreamDataSource.kt      # O(1) RandomAccessFile / FileChannel Range Streamer
│   └── QrCodeGenerator.kt            # Pure Kotlin QR Code bitmap generator
├── domain
│   ├── model                         # NetworkState, DirectoryContent, FileMetadata, ServerStatus, ClipboardItem, AppTheme, AppLanguage
│   └── repository                    # NetworkRepository, ServerRepository, SessionRepository, SettingsRepository
├── service
│   └── ServerForegroundService.kt    # Foreground Service, Notification, WakeLock & WifiLock lifecycle
├── presentation
│   ├── MainActivity.kt               # Main Activity Entrypoint, Share Sheet Handler & Keep-Screen-On Flag Manager
│   ├── ClipboardPushActivity.kt      # Transparent Trampoline Activity for native Share Sheet & Push Actions
│   ├── navigation/AppNavigation.kt   # NavHost with custom slide + fade transitions
│   ├── state/HomeViewModel.kt        # Unidirectional UI State, Shared Clipboard State & Intent handling
│   ├── state/SettingsViewModel.kt    # Settings StateFlows & Preferences Mutators
│   ├── ui/screens/HomeScreen.kt      # Morphing Power Control, Adaptive Layout, Connected Devices, Clipboard Card
│   └── ui/screens/SettingsScreen.kt  # Material 3 Categorized Settings & About Section
└── assets/web                        # Offline Single-Page Web Application (HTML5 / CSS3 / ES6 Vanilla JS)
```

## 👤 Credits

Upstream project by Anas Muhammad: [EngAnasMuhammad/AirSlice](https://github.com/EngAnasMuhammad/AirSlice).

This fork is maintained by [Abasing](https://github.com/Abasing).

## 📦 Open-Source Components
- [ArtPlayer](https://github.com/zhw2590582/ArtPlayer) by Harvey Zack — MX Player-style web video engine (playback speed, aspect ratio, flip, subtitle offset, screenshot, picture-in-picture), vendored under `app/src/main/assets/web/vendor/artplayer.js`, MIT License. Copyright (c) 2017-2025 Harvey Zack.
- [ZXing](https://github.com/zxing/zxing) — QR code encoding, Apache License 2.0.
