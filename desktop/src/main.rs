// AirSlice desktop client - native Windows app (egui + mpv).
// The GUI is a lightweight Rust immediate-mode window; playback is delegated to
// a bundled mpv.exe so every codec the phone can serve (HEVC/x265, DTS, TrueHD,
// 10-bit) plays on machines where browsers give up.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod api;
mod app;
mod player;

fn main() {
    let viewport = eframe::egui::ViewportBuilder::default()
        .with_title("AirSlice")
        .with_inner_size([1120.0, 740.0])
        .with_min_inner_size([760.0, 520.0]);

    let options = eframe::NativeOptions {
        viewport,
        ..Default::default()
    };

    if let Err(err) = eframe::run_native(
        "AirSlice",
        options,
        Box::new(|cc| Ok(Box::new(app::AirSliceApp::new(cc)) as Box<dyn eframe::App>)),
    ) {
        eprintln!("AirSlice failed to start: {err}");
        std::process::exit(1);
    }
}
