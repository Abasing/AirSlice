// FluxLink desktop client - native Windows app (egui + mpv).
// A lightweight pure-Rust window with its own seamless title bar; playback is
// delegated to a bundled mpv.exe so every codec the phone can serve (HEVC/x265,
// DTS, TrueHD, 10-bit) plays on machines where browsers give up. The app
// discovers phones on the LAN automatically and updates itself in one click
// from the official GitHub releases.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod api;
mod app;
mod discovery;
mod player;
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
    let mut args = std::env::args().skip(1);
    if args.next().as_deref() == Some("--apply-update") {
        if let Some(stage_dir) = args.next() {
            updater::apply_update(std::path::Path::new(&stage_dir));
        }
        return;
    }

    let viewport = egui::ViewportBuilder::default()
        .with_title("FluxLink")
        .with_inner_size([1120.0, 740.0])
        .with_min_inner_size([860.0, 560.0])
        // Seamless chrome: the app paints its own title bar in-theme.
        .with_decorations(false);
    let viewport = match app_icon() {
        Some(icon) => viewport.with_icon(std::sync::Arc::new(icon)),
        None => viewport,
    };

    let options = eframe::NativeOptions {
        viewport,
        ..Default::default()
    };

    if let Err(err) = eframe::run_native(
        "FluxLink",
        options,
        Box::new(|cc| Ok(Box::new(app::FluxLinkApp::new(cc)) as Box<dyn eframe::App>)),
    ) {
        eprintln!("FluxLink failed to start: {err}");
        std::process::exit(1);
    }
}
