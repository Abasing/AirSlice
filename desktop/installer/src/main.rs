// AirSlice installer: a small themed egui app that installs the desktop client
// plus its bundled mpv.exe into a folder of the user's choice, creates optional
// shortcuts, and registers an HKCU uninstall entry.
//
// The setup exe is FULLY SELF-CONTAINED: build.rs embeds the payload zip
// (AirSlice.exe + mpv.exe + README) via include_bytes!, so a single
// AirSlice-Setup.exe download installs everything with no sidecar files and
// never shows a "file not found" wall. Dev builds embed a placeholder instead
// and fall back to payload files next to the exe, so `cargo run` still works.
//
// The native Windows chrome is replaced by a seamless custom title bar, and
// the theme constants are mirrored from desktop/src/app.rs so installer and
// app feel like one product — same OLED fills, same accent, same vector
// window controls, same fonts.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use eframe::egui;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::Duration;

// Theme constants mirrored from desktop/src/app.rs.
const ACCENT: egui::Color32 = egui::Color32::from_rgb(10, 132, 255);
const TEXT_MAIN: egui::Color32 = egui::Color32::from_rgb(245, 245, 247);
const TEXT_DIM: egui::Color32 = egui::Color32::from_rgb(152, 152, 157);
const TEXT_ERROR: egui::Color32 = egui::Color32::from_rgb(255, 105, 97);
const DONE_GREEN: egui::Color32 = egui::Color32::from_rgb(48, 209, 88);
const PANEL_FILL: egui::Color32 = egui::Color32::from_rgb(16, 16, 20);
const WINDOW_FILL: egui::Color32 = egui::Color32::from_rgb(22, 22, 27);
const EXTREME_BG: egui::Color32 = egui::Color32::from_rgb(10, 10, 13);
const FAINT_BG: egui::Color32 = egui::Color32::from_rgb(24, 24, 30);
// Hover tints for the painted window buttons; close uses the app's red.
const CHROME_HOVER: egui::Color32 = egui::Color32::from_rgb(58, 58, 64);
const CLOSE_HOVER: egui::Color32 = egui::Color32::from_rgb(196, 43, 28);
// Kind colors from app.rs, reused for the payload list bullets.
const DOT_VIDEO: egui::Color32 = egui::Color32::from_rgb(10, 132, 255);
const DOT_IMAGE: egui::Color32 = egui::Color32::from_rgb(48, 209, 88);
const DOT_AUDIO: egui::Color32 = egui::Color32::from_rgb(191, 90, 242);
const DOT_OTHER: egui::Color32 = egui::Color32::from_rgb(120, 120, 128);

const VERSION: &str = env!("CARGO_PKG_VERSION");
const REG_KEY: &str = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\AirSlice";
const MARKER: &str = "dev-build-no-payload.txt";

/// The payload zip embedded at compile time (real payload in CI builds,
/// placeholder zip in dev builds — see build.rs).
const EMBEDDED_PAYLOAD: &[u8] = include_bytes!(env!("AIRSLICE_STAGED_PAYLOAD"));

fn main() {
    let viewport = egui::ViewportBuilder::default()
        .with_title("AirSlice Setup")
        .with_inner_size([820.0, 640.0])
        .with_min_inner_size([720.0, 580.0])
        // Seamless chrome: the title bar is drawn by us, not by Windows.
        .with_decorations(false)
        .with_resizable(true)
        .with_transparent(false);
    let viewport = match app_icon() {
        Some(icon) => viewport.with_icon(std::sync::Arc::new(icon)),
        None => viewport,
    };

    let options = eframe::NativeOptions {
        viewport,
        ..Default::default()
    };

    if let Err(err) = eframe::run_native(
        "AirSlice Setup",
        options,
        Box::new(|cc| Ok(Box::new(InstallerApp::new(cc)) as Box<dyn eframe::App>)),
    ) {
        eprintln!("AirSlice installer failed to start: {err}");
        std::process::exit(1);
    }
}

fn app_icon() -> Option<egui::IconData> {
    let png = include_bytes!("../../assets/app-128.png");
    let decoded = image::load_from_memory(png).ok()?.to_rgba8();
    Some(egui::IconData {
        width: decoded.width(),
        height: decoded.height(),
        rgba: decoded.into_raw(),
    })
}

/// The two-step installer flow. `Installing` mirrors worker progress into the
/// enum so each screen can be rendered without extra indirection.
#[derive(Clone)]
enum Step {
    Welcome,
    Installing { progress: f32 },
    Done,
    Failed(String),
}

/// State shared between the UI thread and the install worker thread; the UI
/// polls it once per frame, the same pattern app.rs uses for its AppShared.
struct InstallShared {
    // Worker -> UI channel.
    progress: f32,
    status: String,
    result: Option<Result<(), String>>,
    // Welcome form fields, kept here so UI closures only need `&self`.
    dest: String,
    desktop_shortcut: bool,
    start_menu: bool,
    launch_now: bool,
}

impl InstallShared {
    fn new() -> Self {
        Self {
            progress: 0.0,
            status: String::new(),
            result: None,
            dest: default_install_dir(),
            desktop_shortcut: true,
            start_menu: true,
            launch_now: true,
        }
    }
}

struct InstallerApp {
    ctx: egui::Context,
    step: Step,
    shared: Arc<Mutex<InstallShared>>,
    // Our own maximize bookkeeping; the OS may disagree only if the user snaps
    // the window with the keyboard, which an installer can safely ignore.
    maximized: bool,
    // Auto-drive bookkeeping for ui-test screenshot runs (release builds
    // never enable the feature).
    #[cfg(feature = "ui-test")]
    pilot_step: Option<Step>,
    #[cfg(feature = "ui-test")]
    pilot_step_since: std::time::Instant,
}

impl InstallerApp {
    fn new(cc: &eframe::CreationContext<'_>) -> Self {
        configure_theme(&cc.egui_ctx);
        // The welcome icon is a file-backed ImageSource; egui has no built-in
        // file loader, so the egui_extras image loader must be installed once.
        egui_extras::install_image_loaders(&cc.egui_ctx);
        Self {
            ctx: cc.egui_ctx.clone(),
            step: Step::Welcome,
            shared: Arc::new(Mutex::new(InstallShared::new())),
            maximized: false,
            #[cfg(feature = "ui-test")]
            pilot_step: None,
            #[cfg(feature = "ui-test")]
            pilot_step_since: std::time::Instant::now(),
        }
    }

    fn toggle_maximized(&mut self, ctx: &egui::Context) {
        self.maximized = !self.maximized;
        ctx.send_viewport_cmd(egui::ViewportCommand::Maximized(self.maximized));
    }

    fn install_clicked(&mut self) {
        // Flip to Installing first, then hand the blocking work to a thread so
        // the window never freezes mid-copy (worker talks back via the mutex).
        let (dest, want_desktop_shortcut, want_start_menu_shortcut) = match self.shared.lock() {
            Ok(mut state) => {
                state.progress = 0.0;
                state.status = "Preparing…".to_string();
                state.result = None;
                (
                    state.dest.trim().to_string(),
                    state.desktop_shortcut,
                    state.start_menu,
                )
            }
            Err(_) => return,
        };
        self.step = Step::Installing { progress: 0.0 };
        let shared = Arc::clone(&self.shared);
        let ctx = self.ctx.clone();
        std::thread::spawn(move || {
            run_install(
                &shared,
                &ctx,
                &dest,
                want_desktop_shortcut,
                want_start_menu_shortcut,
            );
        });
    }

    fn poll_install(&mut self, ctx: &egui::Context) {
        if !matches!(self.step, Step::Installing { .. }) {
            return;
        }
        // Snapshot the worker output, then apply it with the mutex released.
        let (progress, outcome) = match self.shared.lock() {
            Ok(mut state) => (state.progress, state.result.take()),
            Err(_) => (0.0, None),
        };
        if let Step::Installing { progress: step_progress } = &mut self.step {
            *step_progress = progress;
        }
        match outcome {
            Some(Ok(())) => self.step = Step::Done,
            Some(Err(message)) => self.step = Step::Failed(message),
            // Keep the UI ticking while the worker runs, even if no repaint
            // arrived from the thread yet.
            None => ctx.request_repaint_after(Duration::from_millis(100)),
        }
    }

    fn finish_clicked(&mut self, ctx: &egui::Context) {
        let (dest, launch_now) = match self.shared.lock() {
            Ok(state) => (state.dest.trim().to_string(), state.launch_now),
            Err(_) => return,
        };
        if launch_now {
            let dest_path = PathBuf::from(&dest);
            // Spawned without .wait(), so the app outlives the installer window.
            let _ = std::process::Command::new(dest_path.join("AirSlice.exe"))
                .current_dir(&dest_path)
                .spawn();
        }
        ctx.send_viewport_cmd(egui::ViewportCommand::Close);
    }

    fn back_to_welcome(&mut self) {
        self.step = Step::Welcome;
        if let Ok(mut state) = self.shared.lock() {
            state.progress = 0.0;
            state.status = String::new();
            state.result = None;
        }
    }

    #[cfg(feature = "ui-test")]
    fn autodrive(&mut self, ctx: &egui::Context) {
        // Screenshot-run pilot: press Install automatically after the welcome
        // screen has been up ~2s, then exit once the final screen has been
        // visible ~3s. Wall-clock driven per step transition; repaints are
        // requested every frame so the pilot keeps ticking without input.
        if self.pilot_step.as_ref().map(std::mem::discriminant)
            != Some(std::mem::discriminant(&self.step))
        {
            self.pilot_step = Some(self.step.clone());
            self.pilot_step_since = std::time::Instant::now();
        }
        let elapsed = self.pilot_step_since.elapsed();
        match self.step {
            Step::Welcome => {
                if elapsed > Duration::from_secs(2) {
                    if let Ok(dest) = std::env::var("FLUX_TEST_DEST") {
                        if let Ok(mut state) = self.shared.lock() {
                            state.dest = dest;
                        }
                    }
                    self.install_clicked();
                }
            }
            Step::Done | Step::Failed(_) => {
                if elapsed > Duration::from_secs(3) {
                    ctx.send_viewport_cmd(egui::ViewportCommand::Close);
                    std::process::exit(0);
                }
            }
            _ => {}
        }
        // egui idles without input or animation; keep the pilot frames coming.
        ctx.request_repaint_after(Duration::from_millis(50));
    }

    fn ui_titlebar(&mut self, ctx: &egui::Context) {
        egui::TopBottomPanel::top("titlebar")
            .exact_height(42.0)
            .frame(egui::Frame::none().fill(PANEL_FILL))
            .show(ctx, |ui| {
                ui.with_layout(egui::Layout::left_to_right(egui::Align::Center), |ui| {
                    ui.add_space(12.0);
                    // Brand mark: a tiny accent chip, identical to app.rs chrome.
                    let (rect, _) =
                        ui.allocate_exact_size(egui::vec2(16.0, 16.0), egui::Sense::hover());
                    ui.painter().rect_filled(rect, 4.0, ACCENT);
                    ui.add_space(8.0);
                    ui.label(
                        egui::RichText::new("AirSlice Setup")
                            .strong()
                            .size(13.5)
                            .color(TEXT_MAIN),
                    );

                    // The rest of the bar is a drag surface; 120px stays reserved
                    // for the three 30px chrome buttons so they remain clickable.
                    let drag_width = (ui.available_width() - 120.0).max(0.0);
                    let drag = ui.allocate_response(
                        egui::vec2(drag_width, ui.available_height()),
                        egui::Sense::click_and_drag(),
                    );
                    if drag.dragged() {
                        ui.ctx()
                            .send_viewport_cmd(egui::ViewportCommand::StartDrag);
                    }
                    if drag.double_clicked() {
                        self.toggle_maximized(ui.ctx());
                    }

                    // Vector window controls, drawn exactly like app.rs —
                    // no font glyphs, no coverage surprises.
                    if window_button(ui, "minimize") {
                        ui.ctx()
                            .send_viewport_cmd(egui::ViewportCommand::Minimized(true));
                    }
                    if window_button(ui, "maximize") {
                        self.toggle_maximized(ui.ctx());
                    }
                    if window_button(ui, "close") {
                        ui.ctx().send_viewport_cmd(egui::ViewportCommand::Close);
                    }
                });
            });
    }

    fn ui_welcome(&mut self, ctx: &egui::Context) {
        let mut install_pressed = false;
        egui::CentralPanel::default().show(ctx, |ui| {
            // The welcome card is taller than the minimum window, so it scrolls
            // gracefully instead of clipping at small sizes.
            egui::ScrollArea::vertical().show(ui, |ui| {
                egui::Frame::default()
                    .fill(WINDOW_FILL)
                    .rounding(egui::Rounding::same(18.0))
                    .inner_margin(egui::Margin::same(26.0))
                    .show(ui, |ui| {
                        ui.vertical_centered(|ui| {
                            ui.add_space(2.0);
                            // Launcher art as a rounded app tile, echoing the
                            // phone's home-screen icon.
                            ui.add(
                                egui::Image::new(egui::include_image!("../../assets/app-512.png"))
                                    .max_size(egui::vec2(72.0, 72.0))
                                    .rounding(egui::Rounding::same(18.0)),
                            );
                            ui.add_space(10.0);
                            ui.label(
                                egui::RichText::new("AirSlice for Windows")
                                    .size(24.0)
                                    .strong()
                                    .color(TEXT_MAIN),
                            );
                            ui.add_space(2.0);
                            ui.label(
                                egui::RichText::new(
                                    "Watch your phone's library on this PC — every codec, including HEVC and x265.",
                                )
                                .size(12.5)
                                .color(TEXT_DIM),
                            );
                            ui.label(
                                egui::RichText::new(format!("Version {VERSION}"))
                                    .size(11.0)
                                    .color(TEXT_DIM),
                            );
                            ui.add_space(12.0);
                        });

                        // What this setup installs — the same payload as the
                        // portable zip, embedded right inside this exe.
                        egui::Frame::default()
                            .fill(FAINT_BG)
                            .rounding(egui::Rounding::same(12.0))
                            .inner_margin(egui::Margin::same(14.0))
                            .show(ui, |ui| {
                                ui.set_min_width(ui.available_width());
                                ui.label(
                                    egui::RichText::new("INCLUDED IN THIS SETUP")
                                        .size(10.5)
                                        .strong()
                                        .color(TEXT_DIM),
                                );
                                ui.add_space(4.0);
                                payload_row(ui, DOT_VIDEO, "AirSlice.exe", "the streaming client, painted to match this theme");
                                payload_row(ui, DOT_IMAGE, "mpv.exe", "hardware decoding for HEVC, x265, DTS and 10-bit");
                                payload_row(ui, DOT_AUDIO, "Shortcuts", "desktop and Start menu, optional, per-user");
                                payload_row(ui, DOT_OTHER, "Uninstaller", "registered in Windows Settings, leaves nothing behind");
                                ui.add_space(2.0);
                                ui.label(
                                    egui::RichText::new(
                                        "Installs into the folder you pick — no admin rights, nothing else is touched.",
                                    )
                                    .size(11.0)
                                    .color(TEXT_DIM),
                                );
                            });

                        ui.add_space(10.0);
                        if let Ok(mut state) = self.shared.lock() {
                            ui.label(
                                egui::RichText::new("Install to")
                                    .size(12.0)
                                    .strong()
                                    .color(TEXT_MAIN),
                            );
                            ui.add_space(2.0);
                            ui.horizontal(|ui| {
                                let edit_width = (ui.available_width() - 110.0).max(160.0);
                                ui.add(
                                    egui::TextEdit::singleline(&mut state.dest)
                                        .font(egui::TextStyle::Small)
                                        .desired_width(edit_width),
                                );
                                if ui.button("Browse…").clicked() {
                                    if let Some(folder) =
                                        rfd::FileDialog::new().pick_folder()
                                    {
                                        state.dest =
                                            folder.to_string_lossy().to_string();
                                    }
                                }
                            });
                            ui.add_space(4.0);
                            ui.horizontal(|ui| {
                                ui.checkbox(
                                    &mut state.desktop_shortcut,
                                    "Desktop shortcut",
                                );
                                ui.checkbox(&mut state.start_menu, "Start menu");
                                ui.checkbox(&mut state.launch_now, "Launch when done");
                            });
                        }

                        ui.add_space(10.0);
                        // Primary action painted by hand so the label sits
                        // dead-center at any width.
                        if primary_button(ui, "Install AirSlice", 40.0) {
                            install_pressed = true;
                        }
                    });
            });
        });
        if install_pressed {
            self.install_clicked();
        }
    }

    fn ui_installing(&mut self, ctx: &egui::Context, progress: f32) {
        // `progress` arrives via the Step enum (synced from the worker each
        // frame by poll_install); only the status text is read live.
        let status = match self.shared.lock() {
            Ok(state) => state.status.clone(),
            Err(_) => String::new(),
        };
        egui::CentralPanel::default().show(ctx, |ui| {
            // Vertically balance the card in the panel so the window does not
            // look top-heavy mid-install.
            ui.add_space(((ui.available_height() - 320.0) / 2.0).max(16.0));
            egui::Frame::default()
                .fill(WINDOW_FILL)
                .rounding(egui::Rounding::same(18.0))
                .inner_margin(egui::Margin::same(32.0))
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.add_space(72.0);
                        ui.label(
                            egui::RichText::new("Installing AirSlice")
                                .size(21.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.add_space(6.0);
                        ui.label(
                            egui::RichText::new(&status)
                                .size(12.5)
                                .color(TEXT_DIM),
                        );
                    });
                    ui.add_space(30.0);
                    // Hand-painted bar: accent fill on the darkest track, without
                    // the default ProgressBar look.
                    let (track, _) = ui.allocate_exact_size(
                        egui::vec2(ui.available_width(), 10.0),
                        egui::Sense::hover(),
                    );
                    ui.painter().rect_filled(track, 5.0, EXTREME_BG);
                    let fill_width = track.width() * progress.clamp(0.0, 1.0);
                    if fill_width > 1.0 {
                        ui.painter().rect_filled(
                            egui::Rect::from_min_size(
                                track.min,
                                egui::vec2(fill_width, track.height()),
                            ),
                            5.0,
                            ACCENT,
                        );
                    }
                    ui.vertical_centered(|ui| {
                        ui.add_space(10.0);
                        ui.label(
                            egui::RichText::new(format!(
                                "{}%",
                                (progress * 100.0).round() as i32
                            ))
                            .size(11.5)
                            .color(TEXT_DIM),
                        );
                    });
                });
        });
    }

    fn ui_done(&mut self, ctx: &egui::Context) {
        let dest = match self.shared.lock() {
            Ok(state) => state.dest.clone(),
            Err(_) => String::new(),
        };
        let mut finish_pressed = false;
        egui::CentralPanel::default().show(ctx, |ui| {
            ui.add_space(((ui.available_height() - 320.0) / 2.0).max(16.0));
            egui::Frame::default()
                .fill(WINDOW_FILL)
                .rounding(egui::Rounding::same(18.0))
                .inner_margin(egui::Margin::same(32.0))
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.add_space(64.0);
                        status_dot(ui, 11.0, DONE_GREEN);
                        ui.add_space(14.0);
                        ui.label(
                            egui::RichText::new("AirSlice is installed.")
                                .size(21.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.add_space(6.0);
                        ui.label(egui::RichText::new(&dest).size(12.5).color(TEXT_DIM));
                        ui.add_space(18.0);
                        ui.label(
                            egui::RichText::new("Connect your phone, tap its screen name in AirSlice and press play.")
                                .size(12.5)
                                .color(TEXT_DIM),
                        );
                    });
                    ui.add_space(20.0);
                    if primary_button(ui, "Finish", 40.0) {
                        finish_pressed = true;
                    }
                });
        });
        if finish_pressed {
            self.finish_clicked(ctx);
        }
    }

    fn ui_failed(&mut self, ctx: &egui::Context, message: &str) {
        let mut back_pressed = false;
        let mut close_pressed = false;
        egui::CentralPanel::default().show(ctx, |ui| {
            ui.add_space(((ui.available_height() - 300.0) / 2.0).max(16.0));
            egui::Frame::default()
                .fill(WINDOW_FILL)
                .rounding(egui::Rounding::same(18.0))
                .inner_margin(egui::Margin::same(32.0))
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.add_space(64.0);
                        status_dot(ui, 11.0, TEXT_ERROR);
                        ui.add_space(14.0);
                        ui.label(
                            egui::RichText::new("Installation failed")
                                .size(21.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.add_space(6.0);
                        ui.label(egui::RichText::new(message).size(13.0).color(TEXT_ERROR));
                        ui.add_space(18.0);
                    });
                    ui.add_space(6.0);
                    ui.horizontal(|ui| {
                        let back = egui::Button::new("Back")
                            .min_size(egui::vec2(120.0, 36.0))
                            .rounding(egui::Rounding::same(10.0));
                        if ui.add(back).clicked() {
                            back_pressed = true;
                        }
                        let close = egui::Button::new("Close")
                            .min_size(egui::vec2(120.0, 36.0))
                            .rounding(egui::Rounding::same(10.0));
                        if ui.add(close).clicked() {
                            close_pressed = true;
                        }
                    });
                });
        });
        if back_pressed {
            self.back_to_welcome();
        }
        if close_pressed {
            ctx.send_viewport_cmd(egui::ViewportCommand::Close);
        }
    }
}

impl eframe::App for InstallerApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.poll_install(ctx);
        #[cfg(feature = "ui-test")]
        self.autodrive(ctx);
        self.ui_titlebar(ctx);
        ui_footer(ctx);
        match self.step.clone() {
            Step::Welcome => self.ui_welcome(ctx),
            Step::Installing { progress } => self.ui_installing(ctx, progress),
            Step::Done => self.ui_done(ctx),
            Step::Failed(message) => self.ui_failed(ctx, &message),
        }
    }
}

/// One bullet row of the "included in this setup" card.
fn payload_row(ui: &mut egui::Ui, dot: egui::Color32, title: &str, detail: &str) {
    ui.horizontal(|ui| {
        let (rect, _) = ui.allocate_exact_size(egui::vec2(9.0, 9.0), egui::Sense::hover());
        ui.painter().circle_filled(rect.center(), 4.0, dot);
        ui.label(egui::RichText::new(title).size(12.5).strong().color(TEXT_MAIN));
        ui.label(egui::RichText::new(detail).size(12.0).color(TEXT_DIM));
    });
}

/// Full-width accent button with a hand-centered label and a soft hover lift.
fn primary_button(ui: &mut egui::Ui, label: &str, height: f32) -> bool {
    let width = ui.available_width();
    let (rect, response) =
        ui.allocate_exact_size(egui::vec2(width, height), egui::Sense::click());
    let fill = if response.hovered() {
        ACCENT.linear_multiply(1.25)
    } else if response.is_pointer_button_down_on() {
        ACCENT.linear_multiply(0.8)
    } else {
        ACCENT
    };
    ui.painter().rect_filled(rect, 10.0, fill);
    ui.painter().text(
        rect.center(),
        egui::Align2::CENTER_CENTER,
        label,
        egui::FontId::proportional(15.0),
        TEXT_MAIN,
    );
    response.clicked()
}

fn ui_footer(ctx: &egui::Context) {
    egui::TopBottomPanel::bottom("footer")
        .exact_height(30.0)
        .frame(egui::Frame::none().fill(PANEL_FILL))
        .show(ctx, |ui| {
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.add_space(14.0);
                ui.label(
                    egui::RichText::new(format!(
                        "AirSlice v{VERSION} — local streaming, reimagined"
                    ))
                    .size(11.0)
                    .color(TEXT_DIM),
                );
            });
        });
}

/// Seamless window button drawn with vectors only (no font-coverage risk):
/// a dash, an outline square, and a cross — with a soft hover highlight.
/// Mirrors desktop/src/app.rs::window_button; returns true when clicked.
fn window_button(ui: &mut egui::Ui, kind: &str) -> bool {
    let (rect, response) = ui.allocate_exact_size(egui::vec2(30.0, 30.0), egui::Sense::click());
    let hover = response.hovered();
    let fill = if hover {
        if kind == "close" {
            CLOSE_HOVER
        } else {
            CHROME_HOVER
        }
    } else {
        egui::Color32::TRANSPARENT
    };
    ui.painter().rect_filled(rect, 6.0, fill);

    let stroke = egui::Stroke::new(1.3_f32, TEXT_MAIN);
    let center = rect.center();
    match kind {
        "minimize" => {
            let from = egui::pos2(center.x - 5.0, center.y);
            let to = egui::pos2(center.x + 5.0, center.y);
            ui.painter().line_segment([from, to], stroke);
        }
        "maximize" => {
            let half = 5.0;
            let rect = egui::Rect::from_center_size(center, egui::vec2(half * 2.0, half * 2.0));
            ui.painter().rect_stroke(rect, 2.0, stroke);
        }
        _ => {
            let half = 4.5;
            ui.painter().line_segment(
                [
                    egui::pos2(center.x - half, center.y - half),
                    egui::pos2(center.x + half, center.y + half),
                ],
                stroke,
            );
            ui.painter().line_segment(
                [
                    egui::pos2(center.x + half, center.y - half),
                    egui::pos2(center.x - half, center.y + half),
                ],
                stroke,
            );
        }
    }
    response.clicked()
}

fn status_dot(ui: &mut egui::Ui, radius: f32, color: egui::Color32) {
    let (rect, _) =
        ui.allocate_exact_size(egui::vec2(radius * 2.0, radius * 2.0), egui::Sense::hover());
    ui.painter().circle_filled(rect.center(), radius, color);
}

fn configure_theme(ctx: &egui::Context) {
    // Mirrors desktop/src/app.rs::configure_theme. egui 0.28 uses Rounding
    // (renamed CornerRadius in 0.29) and f32 Margin fields (i8 in 0.29+).
    let mut style = (*ctx.style()).clone();
    style.visuals = egui::Visuals::dark();
    style.visuals.panel_fill = PANEL_FILL;
    style.visuals.window_fill = WINDOW_FILL;
    style.visuals.extreme_bg_color = EXTREME_BG;
    style.visuals.faint_bg_color = FAINT_BG;
    style.visuals.selection.bg_fill = ACCENT.linear_multiply(0.35);
    style.visuals.widgets.inactive.fg_stroke = egui::Stroke::new(1.0_f32, TEXT_MAIN);
    style.visuals.widgets.hovered.fg_stroke = egui::Stroke::new(1.2_f32, TEXT_MAIN);
    for widget in [
        &mut style.visuals.widgets.inactive,
        &mut style.visuals.widgets.hovered,
        &mut style.visuals.widgets.active,
        &mut style.visuals.widgets.open,
        &mut style.visuals.widgets.noninteractive,
    ] {
        widget.rounding = egui::Rounding::same(8.0);
    }
    style.spacing.item_spacing = egui::vec2(8.0, 8.0);
    style.spacing.button_padding = egui::vec2(14.0, 6.0);
    ctx.set_style(style);
}

// ---- Install worker (std + zip, runs off the UI thread) ----

fn run_install(
    shared: &Arc<Mutex<InstallShared>>,
    ctx: &egui::Context,
    dest: &str,
    want_desktop_shortcut: bool,
    want_start_menu_shortcut: bool,
) {
    let outcome = install_payload(
        shared,
        ctx,
        dest,
        want_desktop_shortcut,
        want_start_menu_shortcut,
    );
    if let Ok(mut state) = shared.lock() {
        state.result = Some(outcome);
    }
    ctx.request_repaint();
}

/// Where the files to install come from.
enum PayloadSource {
    /// CI build: the payload zip is embedded in this exe. Always complete.
    Embedded,
    /// Dev build: placeholder embedded; real files sit next to the installer.
    Sidecar(PathBuf),
    /// Neither — only possible with a broken build; report honestly.
    Missing,
}

fn install_payload(
    shared: &Arc<Mutex<InstallShared>>,
    ctx: &egui::Context,
    dest: &str,
    want_desktop_shortcut: bool,
    want_start_menu_shortcut: bool,
) -> Result<(), String> {
    if dest.trim().is_empty() {
        return Err("Choose an install folder first.".to_string());
    }

    report_milestone(shared, ctx, 0.05, "Preparing files…");
    let exe_dir = std::env::current_exe()
        .ok()
        .and_then(|exe| exe.parent().map(|dir| dir.to_path_buf()))
        .ok_or_else(|| "Could not locate the installer executable.".to_string())?;
    let source = resolve_payload_source(&exe_dir);

    let dest_path = PathBuf::from(dest);
    report_milestone(shared, ctx, 0.1, "Creating destination folder…");
    std::fs::create_dir_all(&dest_path)
        .map_err(|err| format!("Could not create {}: {err}", dest_path.display()))?;

    match source {
        PayloadSource::Embedded => extract_embedded_payload(shared, ctx, &dest_path)?,
        PayloadSource::Sidecar(dir) => copy_sidecar_payload(shared, ctx, &dir, &dest_path)?,
        PayloadSource::Missing => {
            return Err(
                "This build contains no install payload. Please download the official AirSlice-Setup.exe from the GitHub releases page."
                    .to_string(),
            );
        }
    }

    // Shortcuts and the uninstaller are Windows concepts; dev builds on other
    // hosts skip them so the full flow can be exercised headlessly.
    if cfg!(target_os = "windows") {
        if want_desktop_shortcut {
            report_milestone(shared, ctx, 0.78, "Creating desktop shortcut…");
            let lnk = desktop_lnk_path()
                .ok_or_else(|| "Could not resolve the Desktop folder.".to_string())?;
            create_shortcut(&lnk, &dest_path)?;
        }
        if want_start_menu_shortcut {
            report_milestone(shared, ctx, 0.84, "Adding to Start menu…");
            let lnk = start_menu_lnk_path()
                .ok_or_else(|| "Could not resolve the Start menu folder.".to_string())?;
            create_shortcut(&lnk, &dest_path)?;
        }

        report_milestone(shared, ctx, 0.9, "Writing uninstall script…");
        std::fs::write(
            dest_path.join("uninstall.ps1"),
            uninstall_script(&dest_path),
        )
        .map_err(|err| format!("Could not write uninstall.ps1: {err}"))?;

        report_milestone(shared, ctx, 0.97, "Registering uninstall entry…");
        register_uninstaller(&dest_path)?;
    }

    report_milestone(shared, ctx, 1.0, "Finished.");
    Ok(())
}

/// Decides where the payload comes from. The embedded zip is real when it
/// carries AirSlice.exe; the dev placeholder only carries the marker file.
fn resolve_payload_source(exe_dir: &Path) -> PayloadSource {
    if let Ok(mut archive) =
        zip::ZipArchive::new(std::io::Cursor::new(EMBEDDED_PAYLOAD))
    {
        let mut has_app = false;
        for index in 0..archive.len() {
            let name = archive
                .by_index(index)
                .ok()
                .map(|entry| entry.name().to_ascii_lowercase())
                .unwrap_or_default();
            if name.ends_with("airslice.exe") {
                has_app = true;
                break;
            }
        }
        if has_app {
            return PayloadSource::Embedded;
        }
    }
    if find_payload(exe_dir, "airslice.exe").is_some()
        && find_payload(exe_dir, "mpv.exe").is_some()
    {
        return PayloadSource::Sidecar(exe_dir.to_path_buf());
    }
    PayloadSource::Missing
}

/// Streams the embedded zip into the destination folder with live progress.
/// Every file in the payload installs (AirSlice.exe, mpv.exe, README), so
/// future payloads can grow extra DLLs without touching this code.
fn extract_embedded_payload(
    shared: &Arc<Mutex<InstallShared>>,
    ctx: &egui::Context,
    dest: &Path,
) -> Result<(), String> {
    let cursor = std::io::Cursor::new(EMBEDDED_PAYLOAD);
    let mut archive =
        zip::ZipArchive::new(cursor).map_err(|err| format!("Internal payload error: {err}"))?;

    let mut total: u64 = 0;
    for index in 0..archive.len() {
        if let Ok(entry) = archive.by_index(index) {
            if !entry.is_dir() {
                total += entry.size();
            }
        }
    }
    let mut done: u64 = 0;
    let mut buffer = vec![0u8; 256 * 1024];

    for index in 0..archive.len() {
        let mut entry = archive
            .by_index(index)
            .map_err(|err| format!("Internal payload error: {err}"))?;
        if entry.is_dir() {
            continue;
        }
        let Some(safe_name) = entry.enclosed_name().map(|p| p.to_path_buf()) else {
            continue;
        };
        let file_name = match safe_name.file_name().and_then(|n| n.to_str()) {
            Some(name) if !name.eq_ignore_ascii_case(MARKER) => name.to_string(),
            _ => continue,
        };
        let out_path = dest.join(&file_name);
        let mut out = std::fs::File::create(&out_path)
            .map_err(|err| format!("Could not write {file_name}: {err}"))?;
        loop {
            let read = entry
                .read(&mut buffer)
                .map_err(|err| format!("Could not read {file_name}: {err}"))?;
            if read == 0 {
                break;
            }
            std::io::Write::write_all(&mut out, &buffer[..read])
                .map_err(|err| format!("Could not write {file_name}: {err}"))?;
            done += read as u64;
            if total > 0 {
                let fraction = 0.1 + 0.6 * (done as f32 / total as f32);
                report(
                    shared,
                    ctx,
                    fraction,
                    &format!("Unpacking {file_name}…"),
                );
            }
        }
    }
    Ok(())
}

/// Dev-build path: copy the payload files that sit next to the installer.
fn copy_sidecar_payload(
    shared: &Arc<Mutex<InstallShared>>,
    ctx: &egui::Context,
    dir: &Path,
    dest: &Path,
) -> Result<(), String> {
    for (name, installed_name, fraction, label) in [
        ("airslice.exe", "AirSlice.exe", 0.3, "Copying AirSlice.exe…"),
        ("mpv.exe", "mpv.exe", 0.5, "Copying mpv.exe…"),
    ] {
        let from = find_payload(dir, name).ok_or_else(|| {
            "This development build has no payload. Build with AIRSLICE_PAYLOAD or place AirSlice.exe and mpv.exe next to the installer.".to_string()
        })?;
        report_milestone(shared, ctx, fraction, label);
        std::fs::copy(&from, dest.join(installed_name))
            .map_err(|err| format!("Could not copy {installed_name}: {err}"))?;
    }
    Ok(())
}

fn report(shared: &Arc<Mutex<InstallShared>>, ctx: &egui::Context, progress: f32, status: &str) {
    if let Ok(mut state) = shared.lock() {
        state.progress = progress;
        state.status = status.to_string();
    }
    // Wake the UI thread so the bar moves without waiting for the poll timer.
    ctx.request_repaint();
}

/// Milestone reports let each fixed install stage linger long enough to be
/// captured cleanly in ui-test screenshot runs.
fn report_milestone(
    shared: &Arc<Mutex<InstallShared>>,
    ctx: &egui::Context,
    progress: f32,
    status: &str,
) {
    report(shared, ctx, progress, status);
    #[cfg(feature = "ui-test")]
    std::thread::sleep(Duration::from_millis(1200));
}

fn default_install_dir() -> String {
    // Per-user install under %LOCALAPPDATA% needs no admin rights; the public
    // fallback keeps the field populated on odd setups.
    let base = std::env::var("LOCALAPPDATA").unwrap_or_else(|_| r"C:\Users\Public".to_string());
    PathBuf::from(base).join("AirSlice").to_string_lossy().to_string()
}

/// Case-insensitive payload lookup next to the installer exe (dev builds).
fn find_payload(dir: &Path, lower_name: &str) -> Option<PathBuf> {
    let entries = std::fs::read_dir(dir).ok()?;
    for entry in entries.flatten() {
        let name = entry.file_name();
        if name.to_string_lossy().to_ascii_lowercase() == lower_name {
            return Some(entry.path());
        }
    }
    None
}

fn desktop_lnk_path() -> Option<PathBuf> {
    let home = std::env::var("USERPROFILE").ok()?;
    Some(
        PathBuf::from(home)
            .join("Desktop")
            .join("AirSlice.lnk"),
    )
}

fn start_menu_lnk_path() -> Option<PathBuf> {
    let appdata = std::env::var("APPDATA").ok()?;
    Some(
        PathBuf::from(appdata)
            .join("Microsoft")
            .join("Windows")
            .join("Start Menu")
            .join("Programs")
            .join("AirSlice.lnk"),
    )
}

fn create_shortcut(shortcut_path: &Path, dest: &Path) -> Result<(), String> {
    // WScript.Shell COM via PowerShell is the dependable no-dependency way to
    // author .lnk files from Rust. Single quotes keep spaces in paths intact.
    let script = format!(
        "$s=(New-Object -ComObject WScript.Shell).CreateShortcut('{}');$s.TargetPath='{}';$s.WorkingDirectory='{}';$s.Save()",
        shortcut_path.display(),
        dest.join("AirSlice.exe").display(),
        dest.display(),
    );
    run_command(
        "powershell",
        &[
            "-NoProfile",
            "-WindowStyle",
            "Hidden",
            "-ExecutionPolicy",
            "Bypass",
            "-Command",
            &script,
        ],
    )
}

fn uninstall_script(dest: &Path) -> String {
    let desktop_lnk = desktop_lnk_path().unwrap_or_default();
    let start_menu_lnk = start_menu_lnk_path().unwrap_or_default();
    format!(
        "# AirSlice uninstaller (generated by the AirSlice installer).\n\
         $ErrorActionPreference = 'SilentlyContinue'\n\
         Remove-Item -Force '{}\\AirSlice.exe'\n\
         Remove-Item -Force '{}\\mpv.exe'\n\
         Remove-Item -Force '{}\\README.md'\n\
         Remove-Item -Force '{}'\n\
         Remove-Item -Force '{}'\n\
         Remove-Item -Force '{}\\uninstall.ps1'\n\
         Remove-Item -Path 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\AirSlice'\n",
        dest.display(),
        dest.display(),
        dest.display(),
        desktop_lnk.display(),
        start_menu_lnk.display(),
        dest.display(),
    )
}

fn register_uninstaller(dest: &Path) -> Result<(), String> {
    let display_icon = dest.join("AirSlice.exe").display().to_string();
    let uninstall_ps1 = dest.join("uninstall.ps1").display().to_string();
    let uninstall_string =
        format!("powershell -ExecutionPolicy Bypass -File \"{uninstall_ps1}\"");

    // Plain string values; reg defaults to REG_SZ. Each /v pair is passed as
    // separate args so std::process::Command handles the quoting for us.
    let string_values = [
        ("DisplayName", "AirSlice"),
        ("DisplayVersion", VERSION),
        ("Publisher", "Zamin Bhutto"),
        ("DisplayIcon", display_icon.as_str()),
        ("UninstallString", uninstall_string.as_str()),
    ];
    for (name, value) in string_values {
        run_command("reg", &["add", REG_KEY, "/v", name, "/d", value, "/f"])?;
    }
    // DWORD flags must be typed explicitly or reg stores them as strings.
    for name in ["NoModify", "NoRepair"] {
        run_command(
            "reg",
            &["add", REG_KEY, "/v", name, "/t", "REG_DWORD", "/d", "1", "/f"],
        )?;
    }
    Ok(())
}

fn run_command(program: &str, args: &[&str]) -> Result<(), String> {
    let mut command = std::process::Command::new(program);
    command.args(args);
    hide_console(&mut command);
    let output = command
        .output()
        .map_err(|err| format!("Could not start {program}: {err}"))?;
    if output.status.success() {
        Ok(())
    } else {
        Err(format!(
            "{program} failed with exit code {:?}",
            output.status.code()
        ))
    }
}

// PowerShell and reg.exe are console programs; without CREATE_NO_WINDOW they
// flash a black box over the themed installer on every step.
#[cfg(target_os = "windows")]
fn hide_console(command: &mut std::process::Command) {
    use std::os::windows::process::CommandExt;
    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    command.creation_flags(CREATE_NO_WINDOW);
}

#[cfg(not(target_os = "windows"))]
fn hide_console(_command: &mut std::process::Command) {}
