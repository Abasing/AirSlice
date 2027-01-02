// AirSlice desktop client - native Windows app (egui + mpv).
// A lightweight pure-Rust window with its own seamless title bar; playback is
// delegated to a bundled mpv.exe so every codec the phone can serve (HEVC/x265,
// DTS, TrueHD, 10-bit) plays on machines where browsers give up. The app
// discovers phones AND other AirSlice PCs on the LAN automatically, hosts
// scoped folders back to every AirSlice peer ("Share from This PC"), and
// updates itself in one click from the official GitHub releases.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod api;
mod app;
mod camera;
mod camera_recorder;
mod camera_view;
mod discovery;
mod fake_phone;
mod host;
mod player;
mod resume;
mod settings;
mod thumb;
mod ui;
mod updater;

use eframe::egui;

fn app_icon() -> Option<egui::IconData> {
    let png = include_bytes!("../assets/app-128.png");
    let decoded = image::load_from_memory(png).ok()?.to_rgba8();
    Some(egui::IconData {
        width: decoded.width(),
        height: decoded.height(),
        rgba: decoded.into_raw(),
    })
}

fn main() {
    // Remove the previous version's leftover when booting after an update.
    updater::cleanup_old_binary();

    // --apply-update is the child half of the self-update dance: apply the
    // staged files, relaunch and exit before any UI is created.
    //
    // Args live in a deque so --fake-phone can PEEK at an optional value
    // without consuming a following flag.
    let mut args: std::collections::VecDeque<String> = std::env::args().skip(1).collect();
    let mut share_folder: Option<String> = None;
    let mut selftest: Option<(std::time::Duration, Option<std::path::PathBuf>)> = None;
    let mut fake_phone: Option<String> = None;
    let mut fake_camera = false;
    let mut forced_ppp: Option<f32> = None;
    let mut record_at: Option<f64> = None;
    let mut switch_at: Option<f64> = None;
    let mut size_override: Option<[f32; 2]> = None;
    while let Some(arg) = args.pop_front() {
        match arg.as_str() {
            "--apply-update" => {
                if let Some(stage_dir) = args.pop_front() {
                    updater::apply_update(std::path::Path::new(&stage_dir));
                }
                return;
            }
            // Explorer context menu ("Send with AirSlice"): pin the folder and
            // start hosting right away.
            "--share" => {
                if let Some(path) = args.pop_front() {
                    share_folder = Some(path);
                }
            }
            // CI screenshot runs: run the UI for a bounded time, sampling
            // geometry/input diagnostics for automated layout verification.
            "--selftest" => {
                let seconds: f64 = args.pop_front().and_then(|v| v.parse().ok()).unwrap_or(8.0);
                let diag_path = args.pop_front().map(std::path::PathBuf::from);
                selftest = Some((
                    std::time::Duration::from_secs_f64(seconds.max(1.0)),
                    diag_path,
                ));
            }
            // End-to-end UI runs without hardware: stand in for the Android
            // server (pairing, listings, a real Live Camera H.264 stream).
            "--fake-phone" => {
                // Optional PIN argument; a following flag is left in place.
                let pin = match args.front() {
                    Some(value) if !value.starts_with("--") => args.pop_front().unwrap(),
                    _ => "1234".to_string(),
                };
                fake_phone = Some(pin);
            }
            // With --fake-phone: open the Live Camera viewer as soon as the
            // fake pairing completes.
            "--fake-camera" => {
                fake_camera = true;
            }
            // Selftest scripted actions: toggle recording / switch the camera
            // at a given selftest second — deterministic CI evidence without
            // OS input injection.
            "--record-at" => {
                if let Some(value) = args.pop_front().and_then(|v| v.parse::<f64>().ok()) {
                    record_at = Some(value.max(1.0));
                }
            }
            "--switch-at" => {
                if let Some(value) = args.pop_front().and_then(|v| v.parse::<f64>().ok()) {
                    switch_at = Some(value.max(1.0));
                }
            }
            // Narrow-layout verification: --size 860x560 runs the window at
            // an explicit logical size (CI can drive min-size layouts).
            "--size" => {
                let spec = args.pop_front().unwrap_or_default();
                let parsed = spec.split_once('x').and_then(|(a, b)| {
                    let w = a.trim().parse::<f32>().ok()?;
                    let h = b.trim().parse::<f32>().ok()?;
                    Some([w.max(400.0), h.max(300.0)])
                });
                size_override = parsed;
            }
            // Simulated display scale for layout verification (1.25, 1.5...).
            "--ppp" => {
                if let Some(value) = args.pop_front().and_then(|v| v.parse::<f32>().ok()) {
                    forced_ppp = Some(value);
                }
            }
            // Tolerate a bare path being dragged onto the exe.
            _ => {
                if std::path::Path::new(&arg).is_dir() && share_folder.is_none() {
                    share_folder = Some(arg);
                }
            }
        }
    }

    let viewport = egui::ViewportBuilder::default()
        .with_title("AirSlice")
        .with_inner_size([1120.0, 740.0])
        .with_min_inner_size([860.0, 560.0]);
    // Native window decorations, on purpose: the previous borderless window
    // (custom in-app title bar) hit the unrepaired Windows winit bug where an
    // undecorated window reports a client area that disagrees with the real
    // one (emilk/egui #7108, #2770) — rendering sat below a phantom caption
    // band and every click landed above its widget. Native chrome keeps the
    // themed header inside the client and gives hit-testing, dragging,
    // resizing, snapping and DPI handling to the OS.
    let viewport = match app_icon() {
        Some(icon) => viewport.with_icon(std::sync::Arc::new(icon)),
        None => viewport,
    };
    let viewport = match size_override {
        Some(size) => viewport.with_inner_size(size),
        None => viewport,
    };

    let options = eframe::NativeOptions {
        viewport,
        ..Default::default()
    };

    let launch = app::LaunchOptions {
        share_folder,
        selftest,
        fake_phone,
        fake_camera,
        forced_ppp,
        record_at,
        switch_at,
        size_override,
    };
    if let Err(err) = eframe::run_native(
        "AirSlice",
        options,
        Box::new(move |cc| Ok(Box::new(app::AirSliceApp::new(cc, launch)) as Box<dyn eframe::App>)),
    ) {
        eprintln!("AirSlice failed to start: {err}");
        std::process::exit(1);
    }
}
