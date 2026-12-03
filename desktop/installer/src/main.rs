// AirSlice installer — the compact obsidian setup from the approved
// prototype: a fixed 430px window, hardware-card option rows with painted
// switches (Start with Windows, Explorer context menu, shortcuts), an inline
// destination drawer, a single white progress bar, and a dynamic-island dock
// pill (top or right edge, user selectable) that survives a minimize during
// the install.
//
// The setup exe is FULLY SELF-CONTAINED: build.rs embeds the payload zip
// (AirSlice.exe + mpv.exe + README) via include_bytes!, so a single
// AirSlice-Setup.exe installs everything with no sidecar files. Dev builds
// embed a placeholder and fall back to payload files next to the exe.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use eframe::egui;
use std::io::Read;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::Duration;

// ---- Theme (mirrors desktop/src/theme.rs) ----
const BG_WINDOW: egui::Color32 = egui::Color32::from_rgb(18, 18, 21);
const BG_CANVAS: egui::Color32 = egui::Color32::from_rgb(9, 9, 11);
const CARD: egui::Color32 = egui::Color32::from_rgb(24, 24, 28);
const CARD_HOVER: egui::Color32 = egui::Color32::from_rgb(32, 32, 38);
const WHITE: egui::Color32 = egui::Color32::from_rgb(250, 250, 250);
const INK: egui::Color32 = egui::Color32::from_rgb(9, 9, 11);
const TEXT_MAIN: egui::Color32 = egui::Color32::from_rgb(250, 250, 250);
const TEXT_SECONDARY: egui::Color32 = egui::Color32::from_rgb(161, 161, 170);
const TEXT_MUTED: egui::Color32 = egui::Color32::from_rgb(113, 113, 122);
const HAIRLINE: egui::Color32 = egui::Color32::from_rgba_premultiplied(20, 20, 20, 20);
const HAIRLINE_STRONG: egui::Color32 = egui::Color32::from_rgba_premultiplied(41, 41, 41, 41);
const DONE_GREEN: egui::Color32 = egui::Color32::from_rgb(34, 197, 94);
const TEXT_ERROR: egui::Color32 = egui::Color32::from_rgb(255, 105, 97);
const CHROME_HOVER: egui::Color32 = egui::Color32::from_rgb(58, 58, 64);
const CLOSE_HOVER: egui::Color32 = egui::Color32::from_rgb(196, 43, 28);

const VERSION: &str = env!("CARGO_PKG_VERSION");
const REG_UNINSTALL: &str = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\AirSlice";
const REG_RUN: &str = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Run";
const REG_CONTEXT_DIR: &str = "HKCU\\Software\\Classes\\Directory\\shell\\AirSlice";
const MARKER: &str = "dev-build-no-payload.txt";

/// The payload zip embedded at compile time (real payload in CI builds,
/// placeholder zip in dev builds — see build.rs).
const EMBEDDED_PAYLOAD: &[u8] = include_bytes!(env!("AIRSLICE_STAGED_PAYLOAD"));

fn main() {
    let viewport = egui::ViewportBuilder::default()
        .with_title("AirSlice Setup")
        .with_inner_size([430.0, 470.0])
        .with_min_inner_size([430.0, 470.0])
        .with_max_inner_size([560.0, 800.0])
        // Seamless chrome: the title bar is drawn by us, not by Windows.
        .with_decorations(false)
        .with_resizable(true);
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

/// The install flow. `Installing` mirrors worker progress into the enum so
/// each screen renders without extra indirection.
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
    // Setup form fields, kept here so UI closures only need `&self`.
    dest: String,
    dest_drawer_open: bool,
    opt_startup: bool,
    opt_context: bool,
    opt_shortcuts: bool,
    launch_now: bool,
}

impl InstallShared {
    fn new() -> Self {
        Self {
            progress: 0.0,
            status: String::new(),
            result: None,
            dest: default_install_dir(),
            dest_drawer_open: false,
            opt_startup: true,
            opt_context: true,
            opt_shortcuts: true,
            launch_now: true,
        }
    }
}

struct InstallerApp {
    ctx: egui::Context,
    step: Step,
    shared: Arc<Mutex<InstallShared>>,
    // Dock pill ("dynamic island"): top-center island or right edge.
    dock_right: bool,
    docked: bool,
    dock_saved: Option<(egui::Pos2, egui::Vec2)>,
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
            dock_right: read_saved_dock_is_right(),
            docked: false,
            dock_saved: None,
            #[cfg(feature = "ui-test")]
            pilot_step: None,
            #[cfg(feature = "ui-test")]
            pilot_step_since: std::time::Instant::now(),
        }
    }

    fn install_clicked(&mut self) {
        // Flip to Installing first, then hand the blocking work to a thread so
        // the window never freezes mid-copy (worker talks back via the mutex).
        let (dest, opt_startup, opt_context, opt_shortcuts, dock_right) = match self.shared.lock() {
            Ok(mut state) => {
                state.progress = 0.0;
                state.status = "Preparing…".to_string();
                state.result = None;
                (
                    state.dest.trim().to_string(),
                    state.opt_startup,
                    state.opt_context,
                    state.opt_shortcuts,
                    self.dock_right,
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
                opt_startup,
                opt_context,
                opt_shortcuts,
                dock_right,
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
                    if let Ok(dest) = std::env::var("AIRSLICE_TEST_DEST") {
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

    // ---- Dock pill ("dynamic island", top or right) ----

    fn dock(&mut self) {
        if self.docked {
            return;
        }
        let (outer_rect, native_ppp) = self
            .ctx
            .input(|i| (i.viewport().outer_rect, i.viewport().native_pixels_per_point));
        let Some(rect) = outer_rect else {
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::Minimized(true));
            return;
        };
        let ppp = native_ppp.unwrap_or_else(|| self.ctx.pixels_per_point());
        self.dock_saved = Some((rect.min, rect.size()));
        let (pill_pos, pill_size) = dock_pill_placement(ppp, !self.dock_right);
        self.docked = true;
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::Resizable(false));
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::InnerSize(pill_size));
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::OuterPosition(pill_pos));
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::Minimized(false));
    }

    fn undock(&mut self) {
        if !self.docked {
            return;
        }
        if let Some((pos, size)) = self.dock_saved.take() {
            let ppp = self.ctx.pixels_per_point();
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::OuterPosition(pos / ppp));
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::InnerSize(size / ppp));
        } else {
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::InnerSize(egui::vec2(430.0, 470.0)));
        }
        self.docked = false;
        self.ctx.send_viewport_cmd(egui::ViewportCommand::Focus);
    }
}

fn dock_pill_placement(ppp: f32, top: bool) -> (egui::Pos2, egui::Vec2) {
    #[cfg(windows)]
    let (screen_w, screen_h) = {
        use windows_sys::Win32::UI::WindowsAndMessaging::{GetSystemMetrics, SM_CXSCREEN, SM_CYSCREEN};
        let w = unsafe { GetSystemMetrics(SM_CXSCREEN) }.max(800);
        let h = unsafe { GetSystemMetrics(SM_CYSCREEN) }.max(600);
        (w as f32, h as f32)
    };
    #[cfg(not(windows))]
    let (screen_w, screen_h) = (1280.0_f32, 800.0_f32);

    if top {
        let pill = egui::vec2(340.0, 40.0);
        let pos = egui::pos2((screen_w - pill.x) / 2.0, 6.0);
        (pos / ppp, pill / ppp)
    } else {
        let pill = egui::vec2(44.0, 280.0);
        let pos = egui::pos2(screen_w - pill.x - 6.0, (screen_h - pill.y) / 2.0);
        (pos / ppp, pill / ppp)
    }
}

/// Reads the desktop app's saved dock preference so installer and app agree
/// on where the island lives. Missing file = top (the prototype default).
fn read_saved_dock_is_right() -> bool {
    let path = config_dir().join("settings.json");
    std::fs::read_to_string(path)
        .ok()
        .and_then(|text| serde_json::from_str::<serde_json::Value>(&text).ok())
        .and_then(|value| {
            value
                .get("dock")
                .and_then(|dock| dock.as_str())
                .map(|dock| dock == "right")
        })
        .unwrap_or(false)
}

/// Writes the chosen dock position back into the desktop app's settings
/// without clobbering anything the app already stored.
fn persist_dock_preference(dock_right: bool) {
    let path = config_dir().join("settings.json");
    let mut settings = std::fs::read_to_string(&path)
        .ok()
        .and_then(|text| serde_json::from_str::<serde_json::Value>(&text).ok())
        .unwrap_or_else(|| serde_json::json!({}));
    if let Some(map) = settings.as_object_mut() {
        map.insert(
            "dock".to_string(),
            serde_json::Value::String(if dock_right { "right".into() } else { "top".into() }),
        );
    }
    if let Some(parent) = path.parent() {
        let _ = std::fs::create_dir_all(parent);
    }
    if let Ok(text) = serde_json::to_string_pretty(&settings) {
        let _ = std::fs::write(&path, text);
    }
}

#[cfg(target_os = "windows")]
fn config_dir() -> PathBuf {
    let base = std::env::var("APPDATA").unwrap_or_else(|_| ".".to_string());
    PathBuf::from(base).join("AirSlice")
}

#[cfg(not(target_os = "windows"))]
fn config_dir() -> PathBuf {
    let base = std::env::var("HOME").unwrap_or_else(|_| ".".to_string());
    PathBuf::from(base).join(".config").join("AirSlice")
}

impl eframe::App for InstallerApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.poll_install(ctx);
        #[cfg(feature = "ui-test")]
        self.autodrive(ctx);

        if self.docked {
            self.ui_dock_pill(ctx);
            ctx.request_repaint_after(Duration::from_millis(200));
            return;
        }

        self.ui_titlebar(ctx);
        match self.step.clone() {
            Step::Welcome => self.ui_welcome(ctx),
            Step::Installing { progress } => self.ui_installing(ctx, progress),
            Step::Done => self.ui_done(ctx),
            Step::Failed(message) => self.ui_failed(ctx, &message),
        }
    }
}

// ---------------------------------------------------------------------------
// Views
// ---------------------------------------------------------------------------

impl InstallerApp {
    /// Seamless in-theme chrome: brand, drag region and the two window
    /// buttons (minimize docks to the island; close exits).
    fn ui_titlebar(&mut self, ctx: &egui::Context) {
        let mut dock_pressed = false;
        egui::TopBottomPanel::top("titlebar")
            .exact_height(40.0)
            .frame(egui::Frame::none().fill(BG_WINDOW).stroke(egui::Stroke::new(1.0_f32, HAIRLINE)))
            .show(ctx, |ui| {
                ui.with_layout(egui::Layout::left_to_right(egui::Align::Center), |ui| {
                    ui.add_space(12.0);
                    // Monochrome brand mark.
                    brand_mark(ui, 14.0, TEXT_MAIN);
                    ui.add_space(6.0);
                    ui.label(
                        egui::RichText::new("AirSlice Setup")
                            .strong()
                            .size(12.0)
                            .color(TEXT_MAIN),
                    );
                    ui.label(
                        egui::RichText::new(VERSION)
                            .size(11.0)
                            .color(TEXT_MUTED),
                    );

                    // Drag surface; 76px stays reserved for the two buttons.
                    let drag_width = (ui.available_width() - 76.0).max(0.0);
                    let drag = ui.allocate_response(
                        egui::vec2(drag_width, ui.available_height()),
                        egui::Sense::click_and_drag(),
                    );
                    if drag.dragged() {
                        ui.ctx()
                            .send_viewport_cmd(egui::ViewportCommand::StartDrag);
                    }

                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if window_button(ui, "close") {
                            ui.ctx().send_viewport_cmd(egui::ViewportCommand::Close);
                        }
                        if window_button(ui, "minimize") {
                            dock_pressed = true;
                        }
                    });
                });
            });
        if dock_pressed {
            self.dock();
        }
    }

    /// VIEW 1 — compact setup: header block, options card, white Install CTA.
    fn ui_welcome(&mut self, ctx: &egui::Context) {
        let mut install_pressed = false;
        egui::CentralPanel::default()
            .frame(egui::Frame::none().fill(BG_CANVAS).inner_margin(egui::Margin::same(20.0)))
            .show(ctx, |ui| {
                egui::ScrollArea::vertical().show(ui, |ui| {
                    // Header block: 44px rounded squircle + title + subtitle.
                    ui.horizontal(|ui| {
                        let (tile, _) = ui.allocate_exact_size(egui::vec2(44.0, 44.0), egui::Sense::hover());
                        ui.painter().rect_filled(tile, 12.0, CARD);
                        ui.painter().rect_stroke(tile, 12.0, egui::Stroke::new(1.0_f32, HAIRLINE_STRONG));
                        ui.add(
                            egui::Image::new(egui::include_image!("../../assets/app-512.png"))
                                .max_size(egui::vec2(28.0, 28.0))
                                .rounding(egui::Rounding::same(7.0)),
                        );
                        ui.add_space(6.0);
                        ui.vertical(|ui| {
                            ui.label(
                                egui::RichText::new("Install AirSlice")
                                    .size(17.0)
                                    .strong()
                                    .color(TEXT_MAIN),
                            );
                            ui.label(
                                egui::RichText::new("Fast, local-first media streaming and file relay.")
                                    .size(12.0)
                                    .color(TEXT_SECONDARY),
                            );
                        });
                    });
                    ui.add_space(16.0);

                    if let Ok(mut state) = self.shared.lock() {
                        // Options card with painted switches.
                        egui::Frame::default()
                            .fill(CARD)
                            .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                            .rounding(egui::Rounding::same(12.0))
                            .inner_margin(egui::Margin::symmetric(0.0, 0.0))
                            .show(ui, |ui| {
                                option_row(ui, "Start with Windows", "Runs silently in background", &mut state.opt_startup, true);
                                ui.separator();
                                option_row(ui, "Add to Explorer context menu", "\"Share with AirSlice\" on folders", &mut state.opt_context, true);
                                ui.separator();
                                option_row(ui, "Desktop & Start menu shortcuts", "Per-user, no admin rights", &mut state.opt_shortcuts, true);

                                // Destination row + inline drawer.
                                ui.separator();
                                ui.horizontal(|ui| {
                                    ui.add_space(14.0);
                                    let display_width = (ui.available_width() - 74.0).max(120.0);
                                    ui.add_sized(
                                        [display_width, 22.0],
                                        egui::Label::new(
                                            egui::RichText::new(&state.dest).size(11.5).color(TEXT_SECONDARY),
                                        )
                                        .truncate(),
                                    );
                                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                        ui.add_space(10.0);
                                        let open = state.dest_drawer_open;
                                        let label = if open { "Done" } else { "Change" };
                                        let btn = ui.add(
                                            egui::Button::new(
                                                egui::RichText::new(label).size(11.5).strong().color(TEXT_MAIN),
                                            )
                                            .fill(egui::Color32::TRANSPARENT)
                                            .stroke(egui::Stroke::NONE),
                                        );
                                        if btn.clicked() {
                                            state.dest_drawer_open = !open;
                                        }
                                        if btn.hovered() {
                                            ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                                        }
                                    });
                                });
                                if state.dest_drawer_open {
                                    ui.horizontal(|ui| {
                                        ui.add_space(14.0);
                                        let edit_width = (ui.available_width() - 110.0).max(140.0);
                                        ui.add(
                                            egui::TextEdit::singleline(&mut state.dest)
                                                .font(egui::TextStyle::Small)
                                                .desired_width(edit_width),
                                        );
                                        if ui.button("Browse…").clicked() {
                                            if let Some(folder) = rfd::FileDialog::new().pick_folder() {
                                                state.dest = folder.to_string_lossy().to_string();
                                            }
                                        }
                                    });
                                    ui.add_space(8.0);
                                }
                            });
                    }

                    ui.add_space(14.0);
                    if primary_white_button(ui, "Install", 42.0) {
                        install_pressed = true;
                    }
                    ui.add_space(4.0);
                    ui.vertical_centered(|ui| {
                        ui.label(
                            egui::RichText::new(format!("AirSlice for Windows v{VERSION} — installs for the current user only"))
                                .size(10.5)
                                .color(TEXT_MUTED),
                        );
                    });
                });
            });
        if install_pressed {
            self.install_clicked();
        }
    }

    /// VIEW 2 — choreographed single-bar progress with live step label.
    fn ui_installing(&mut self, ctx: &egui::Context, progress: f32) {
        let status = match self.shared.lock() {
            Ok(state) => state.status.clone(),
            Err(_) => String::new(),
        };
        let mut dock_pressed = false;
        egui::CentralPanel::default()
            .frame(egui::Frame::none().fill(BG_CANVAS).inner_margin(egui::Margin::same(20.0)))
            .show(ctx, |ui| {
                // Top row: step label + sub-line, big percentage on the right.
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(
                            egui::RichText::new(if status.is_empty() { "Installing…" } else { &status })
                                .size(13.5)
                                .color(TEXT_MAIN),
                        );
                        ui.label(
                            egui::RichText::new("airslice payload · embedded zip")
                                .size(11.0)
                                .color(TEXT_MUTED),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        ui.label(
                            egui::RichText::new(format!("{}%", (progress * 100.0).round() as i32))
                                .size(17.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                    });
                });
                ui.add_space(12.0);

                // Single precision progress track — white fill, hairline border.
                let (track, _) = ui.allocate_exact_size(
                    egui::vec2(ui.available_width(), 6.0),
                    egui::Sense::hover(),
                );
                ui.painter().rect_filled(track, 3.0, CARD);
                ui.painter().rect_stroke(track, 3.0, egui::Stroke::new(1.0_f32, HAIRLINE));
                let fill_width = track.width() * progress.clamp(0.0, 1.0);
                if fill_width > 1.0 {
                    ui.painter().rect_filled(
                        egui::Rect::from_min_size(track.min, egui::vec2(fill_width, track.height())),
                        3.0,
                        WHITE,
                    );
                }
                ui.add_space(10.0);
                ui.horizontal(|ui| {
                    ui.label(
                        egui::RichText::new("Per-user install · no admin rights")
                            .size(10.5)
                            .color(TEXT_MUTED),
                    );
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        ui.label(
                            egui::RichText::new("Local NVMe")
                                .size(10.5)
                                .color(TEXT_MUTED),
                        );
                    });
                });

                ui.add_space(18.0);
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if secondary_button(ui, "Minimize to Notch") {
                        dock_pressed = true;
                    }
                    // Dock side selector (the "notch thing" is top OR right).
                    let selected = if self.dock_right { 1 } else { 0 };
                    if let Some(picked) = segmented(ui, &["Top", "Right"], selected) {
                        self.dock_right = picked == 1;
                    }
                });
            });
        if dock_pressed {
            self.dock();
        }
    }

    /// VIEW 3 — completion with the drawn check, launch checkbox and buttons.
    fn ui_done(&mut self, ctx: &egui::Context) {
        let dest = match self.shared.lock() {
            Ok(state) => state.dest.clone(),
            Err(_) => String::new(),
        };
        let mut finish_pressed = false;
        let mut close_pressed = false;
        egui::CentralPanel::default()
            .frame(egui::Frame::none().fill(BG_CANVAS).inner_margin(egui::Margin::same(20.0)))
            .show(ctx, |ui| {
                // Header block with drawn checkmark.
                ui.horizontal(|ui| {
                    let (tile, _) = ui.allocate_exact_size(egui::vec2(44.0, 44.0), egui::Sense::hover());
                    ui.painter().rect_filled(tile, 12.0, CARD);
                    ui.painter().rect_stroke(tile, 12.0, egui::Stroke::new(1.0_f32, HAIRLINE_STRONG));
                    draw_check(ui.painter(), tile.center(), DONE_GREEN);
                    ui.add_space(6.0);
                    ui.vertical(|ui| {
                        ui.label(
                            egui::RichText::new("AirSlice is ready")
                                .size(17.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.label(
                            egui::RichText::new(format!("Installed to {dest}"))
                                .size(11.0)
                                .color(TEXT_MUTED),
                        );
                    });
                });
                ui.add_space(14.0);

                if let Ok(mut state) = self.shared.lock() {
                    ui.add(
                        egui::Checkbox::new(&mut state.launch_now, egui::RichText::new("Launch AirSlice now").size(12.0).color(TEXT_SECONDARY)),
                    );
                }
                ui.add_space(14.0);

                // Two buttons: Dock/secondary + primary white Open.
                ui.horizontal(|ui| {
                    let width = (ui.available_width() - 8.0) / 2.0;
                    if ui
                        .add_sized(
                            [width, 42.0],
                            egui::Button::new(egui::RichText::new("Close").size(13.0).color(TEXT_MAIN))
                                .fill(CARD)
                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                .rounding(egui::Rounding::same(12.0)),
                        )
                        .clicked()
                    {
                        close_pressed = true;
                    }
                    let clicked = ui
                        .add_sized(
                            [width, 42.0],
                            egui::Button::new(
                                egui::RichText::new("Open AirSlice")
                                    .size(13.0)
                                    .strong()
                                    .color(INK),
                            )
                            .fill(WHITE)
                            .stroke(egui::Stroke::new(1.0_f32, HAIRLINE_STRONG))
                            .rounding(egui::Rounding::same(12.0)),
                        )
                        .clicked();
                    if clicked {
                        finish_pressed = true;
                    }
                });
            });
        if finish_pressed {
            self.finish_clicked(ctx);
        }
        if close_pressed {
            ctx.send_viewport_cmd(egui::ViewportCommand::Close);
        }
    }

    fn ui_failed(&mut self, ctx: &egui::Context, message: &str) {
        let mut back_pressed = false;
        let mut close_pressed = false;
        egui::CentralPanel::default()
            .frame(egui::Frame::none().fill(BG_CANVAS).inner_margin(egui::Margin::same(20.0)))
            .show(ctx, |ui| {
                ui.horizontal(|ui| {
                    let (tile, _) = ui.allocate_exact_size(egui::vec2(44.0, 44.0), egui::Sense::hover());
                    ui.painter().rect_filled(tile, 12.0, CARD);
                    ui.painter().rect_stroke(tile, 12.0, egui::Stroke::new(1.0_f32, HAIRLINE_STRONG));
                    draw_glyph(ui.painter(), tile.center(), IconGlyph::Close, TEXT_ERROR);
                    ui.add_space(6.0);
                    ui.vertical(|ui| {
                        ui.label(
                            egui::RichText::new("Installation failed")
                                .size(17.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.label(egui::RichText::new(message).size(11.5).color(TEXT_ERROR));
                    });
                });
                ui.add_space(16.0);
                ui.horizontal(|ui| {
                    let width = (ui.available_width() - 8.0) / 2.0;
                    if ui
                        .add_sized(
                            [width, 40.0],
                            egui::Button::new(egui::RichText::new("Back").size(13.0).color(TEXT_MAIN))
                                .fill(CARD)
                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                .rounding(egui::Rounding::same(12.0)),
                        )
                        .clicked()
                    {
                        back_pressed = true;
                    }
                    if ui
                        .add_sized(
                            [width, 40.0],
                            egui::Button::new(egui::RichText::new("Close").size(13.0).color(TEXT_MAIN))
                                .fill(CARD)
                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                .rounding(egui::Rounding::same(12.0)),
                        )
                        .clicked()
                    {
                        close_pressed = true;
                    }
                });
            });
        if back_pressed {
            self.back_to_welcome();
        }
        if close_pressed {
            ctx.send_viewport_cmd(egui::ViewportCommand::Close);
        }
    }

    /// Docked island pill: progress ring while installing, status afterwards.
    fn ui_dock_pill(&mut self, ctx: &egui::Context) {
        let vertical = self.dock_right;
        let (progress, installing) = match &self.step {
            Step::Installing { progress } => (*progress, true),
            Step::Done => (1.0, false),
            Step::Failed(_) => (0.0, false),
            _ => (0.0, false),
        };
        let label = match &self.step {
            Step::Installing { .. } => {
                format!("Installing • {}%", (progress * 100.0).round() as i32)
            }
            Step::Done => "AirSlice • Ready".to_string(),
            Step::Failed(_) => "Setup failed".to_string(),
            _ => "AirSlice Setup".to_string(),
        };

        egui::CentralPanel::default()
            .frame(
                egui::Frame::default()
                    .fill(egui::Color32::from_rgb(2, 2, 3))
                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE_STRONG))
                    .rounding(egui::Rounding::same(999.0))
                    .inner_margin(egui::Margin::same(6.0)),
            )
            .show(ctx, |ui| {
                let response = ui.allocate_response(ui.available_size(), egui::Sense::click());
                if response.clicked() {
                    self.undock();
                }
                if response.hovered() {
                    ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                }
                let p = ui.painter();
                let rect = response.rect;
                let center = rect.center();
                if vertical {
                    paint_ring(p, egui::pos2(center.x, rect.top() + 24.0), 9.0, progress, WHITE);
                    ui.painter().text(
                        egui::pos2(center.x, center.y),
                        egui::Align2::CENTER_CENTER,
                        "AirSlice",
                        egui::FontId::proportional(11.0),
                        TEXT_MAIN,
                    );
                    ui.painter().text(
                        egui::pos2(center.x, rect.bottom() - 24.0),
                        egui::Align2::CENTER_CENTER,
                        &label,
                        egui::FontId::proportional(9.5),
                        TEXT_SECONDARY,
                    );
                } else {
                    if installing {
                        paint_ring(p, egui::pos2(rect.left() + 20.0, center.y), 9.0, progress, WHITE);
                    } else {
                        ui.painter().circle_filled(
                            egui::pos2(rect.left() + 18.0, center.y),
                            4.0,
                            if matches!(self.step, Step::Done) { DONE_GREEN } else { TEXT_MUTED },
                        );
                    }
                    ui.painter().text(
                        egui::pos2(rect.left() + 34.0, center.y),
                        egui::Align2::LEFT_CENTER,
                        &label,
                        egui::FontId::proportional(11.5),
                        TEXT_MAIN,
                    );
                }
            });
    }
}

// ---------------------------------------------------------------------------
// Painted widgets (no font-coverage risk)
// ---------------------------------------------------------------------------

/// One hardware-style option row: title + subtitle on the left, painted
/// switch on the right. `bold` keeps the prototype's hierarchy.
fn option_row(ui: &mut egui::Ui, title: &str, subtitle: &str, value: &mut bool, bold: bool) {
    let width = ui.available_width();
    let (rect, response) = ui.allocate_exact_size(egui::vec2(width, 44.0), egui::Sense::click());
    if response.hovered() {
        ui.painter().rect_filled(rect, 0.0, egui::Color32::from_rgba_premultiplied(255, 255, 255, 5));
    }
    let text_color = if bold { TEXT_MAIN } else { TEXT_SECONDARY };
    ui.painter().text(
        egui::pos2(rect.left() + 14.0, rect.center().y - 8.0),
        egui::Align2::LEFT_CENTER,
        title,
        egui::FontId::proportional(12.5),
        text_color,
    );
    ui.painter().text(
        egui::pos2(rect.left() + 14.0, rect.center().y + 9.0),
        egui::Align2::LEFT_CENTER,
        subtitle,
        egui::FontId::proportional(10.5),
        TEXT_MUTED,
    );
    // Painted switch (38x22, white when on — matches the prototype).
    let switch = egui::Rect::from_center_size(
        egui::pos2(rect.right() - 34.0, rect.center().y),
        egui::vec2(38.0, 22.0),
    );
    let on = *value;
    ui.painter().rect_filled(switch, 11.0, if on { WHITE } else { egui::Color32::from_rgb(39, 39, 42) });
    ui.painter().rect_stroke(switch, 11.0, egui::Stroke::new(1.0_f32, HAIRLINE));
    let thumb_x = if on { switch.right() - 10.0 } else { switch.left() + 10.0 };
    ui.painter().circle_filled(
        egui::pos2(thumb_x, switch.center().y),
        8.0,
        if on { INK } else { TEXT_SECONDARY },
    );
    if response.clicked() {
        *value = !*value;
    }
    if response.hovered() {
        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
    }
}

/// Full-width pure-white CTA, hand-centered label.
fn primary_white_button(ui: &mut egui::Ui, label: &str, height: f32) -> bool {
    let width = ui.available_width();
    let (rect, response) = ui.allocate_exact_size(egui::vec2(width, height), egui::Sense::click());
    let fill = if response.hovered() {
        egui::Color32::WHITE
    } else if response.is_pointer_button_down_on() {
        egui::Color32::from_rgb(224, 224, 226)
    } else {
        WHITE
    };
    ui.painter().rect_filled(rect, 12.0, fill);
    ui.painter().rect_stroke(rect, 12.0, egui::Stroke::new(1.0_f32, HAIRLINE_STRONG));
    ui.painter().text(
        rect.center(),
        egui::Align2::CENTER_CENTER,
        label,
        egui::FontId::proportional(13.5),
        INK,
    );
    if response.hovered() {
        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
    }
    response.clicked()
}

/// Hairline secondary button (Minimize to Notch, etc.).
fn secondary_button(ui: &mut egui::Ui, label: &str) -> bool {
    ui.add(
        egui::Button::new(egui::RichText::new(label).size(11.5).strong().color(TEXT_MAIN))
            .fill(CARD)
            .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
            .rounding(egui::Rounding::same(10.0))
            .min_size(egui::vec2(0.0, 28.0)),
    )
    .clicked()
}

/// Small segmented control (Top | Right). Returns Some(index) on click.
fn segmented(ui: &mut egui::Ui, options: &[&str], selected: usize) -> Option<usize> {
    let mut picked = None;
    ui.horizontal(|ui| {
        egui::Frame::default()
            .fill(CARD)
            .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
            .rounding(egui::Rounding::same(999.0))
            .inner_margin(egui::Margin::symmetric(2.0, 2.0))
            .show(ui, |ui| {
                for (index, option) in options.iter().enumerate() {
                    let active = index == selected;
                    let text = egui::RichText::new(*option).size(10.5);
                    let text = if active {
                        text.strong().color(INK)
                    } else {
                        text.color(TEXT_SECONDARY)
                    };
                    let fill = if active { WHITE } else { egui::Color32::TRANSPARENT };
                    if ui
                        .add(
                            egui::Button::new(text)
                                .fill(fill)
                                .rounding(egui::Rounding::same(999.0))
                                .min_size(egui::vec2(0.0, 20.0)),
                        )
                        .clicked()
                    {
                        picked = Some(index);
                    }
                }
            });
    });
    picked
}

/// Monochrome AirSlice brand mark (circle + waves) for the title bar.
fn brand_mark(ui: &mut egui::Ui, size: f32, color: egui::Color32) {
    let (rect, _) = ui.allocate_exact_size(egui::vec2(size, size), egui::Sense::hover());
    let p = ui.painter();
    let center = rect.center();
    let r = size * 0.5;
    p.circle_filled(center, size * 0.09, color);
    let s = egui::Stroke::new(size * 0.09, color);
    for (radius, alpha) in [(r * 0.55, 1.0_f32), (r * 0.85, 0.45)] {
        let mut points = Vec::new();
        for i in 0..=20 {
            let t = i as f32 / 20.0;
            let angle = -160.0_f32.to_radians() + t * 320.0_f32.to_radians();
            points.push(egui::pos2(
                center.x + angle.cos() * radius,
                center.y + angle.sin() * radius,
            ));
        }
        p.add(egui::Shape::line(
            points,
            egui::Stroke::new(s.width, color.gamma_multiply(alpha)),
        ));
    }
}

/// Crisp drawn checkmark (stroke-dash style like the prototype).
fn draw_check(p: &egui::Painter, center: egui::Pos2, color: egui::Color32) {
    p.add(egui::Shape::line(
        vec![
            egui::pos2(center.x - 9.0, center.y + 1.0),
            egui::pos2(center.x - 2.0, center.y + 8.0),
            egui::pos2(center.x + 10.0, center.y - 8.0),
        ],
        egui::Stroke::new(3.4_f32, color),
    ));
}

#[derive(Clone, Copy)]
enum IconGlyph {
    Close,
}

fn draw_glyph(p: &egui::Painter, center: egui::Pos2, glyph: IconGlyph, color: egui::Color32) {
    let s = egui::Stroke::new(2.4_f32, color);
    match glyph {
        IconGlyph::Close => {
            p.line_segment(
                [
                    egui::pos2(center.x - 6.0, center.y - 6.0),
                    egui::pos2(center.x + 6.0, center.y + 6.0),
                ],
                s,
            );
            p.line_segment(
                [
                    egui::pos2(center.x + 6.0, center.y - 6.0),
                    egui::pos2(center.x - 6.0, center.y + 6.0),
                ],
                s,
            );
        }
    }
}

/// Ring progress for the docked pill.
fn paint_ring(p: &egui::Painter, center: egui::Pos2, radius: f32, fraction: f32, color: egui::Color32) {
    let track = egui::Stroke::new(2.4_f32, egui::Color32::from_rgba_premultiplied(40, 40, 40, 40));
    p.circle_stroke(center, radius, track);
    let clamped = fraction.clamp(0.0, 1.0);
    if clamped > 0.005 {
        let steps = 48;
        let end = (clamped * steps as f32).ceil() as usize;
        let mut points = Vec::with_capacity(end + 1);
        for i in 0..=end {
            let t = i as f32 / steps as f32;
            let angle = -90.0_f32.to_radians() + t * std::f32::consts::TAU;
            points.push(egui::pos2(
                center.x + angle.cos() * radius,
                center.y + angle.sin() * radius,
            ));
        }
        p.add(egui::Shape::line(points, egui::Stroke::new(2.4_f32, color)));
    }
}

/// Seamless window button drawn with vectors only (no font-coverage risk).
/// Mirrors the desktop app's window buttons; returns true when clicked.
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

fn configure_theme(ctx: &egui::Context) {
    // egui 0.28 uses Rounding (renamed CornerRadius in 0.29) and f32 Margin
    // fields (i8 in 0.29+).
    let mut style = (*ctx.style()).clone();
    style.visuals = egui::Visuals::dark();
    style.visuals.panel_fill = BG_WINDOW;
    style.visuals.window_fill = BG_CANVAS;
    style.visuals.extreme_bg_color = CARD;
    style.visuals.faint_bg_color = CARD;
    style.visuals.selection.bg_fill = WHITE.linear_multiply(0.3);
    style.visuals.widgets.inactive.fg_stroke = egui::Stroke::new(1.0_f32, TEXT_MAIN);
    style.visuals.widgets.hovered.fg_stroke = egui::Stroke::new(1.2_f32, TEXT_MAIN);
    for widget in [
        &mut style.visuals.widgets.inactive,
        &mut style.visuals.widgets.hovered,
        &mut style.visuals.widgets.active,
        &mut style.visuals.widgets.open,
        &mut style.visuals.widgets.noninteractive,
    ] {
        widget.rounding = egui::Rounding::same(10.0);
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
    want_startup: bool,
    want_context_menu: bool,
    want_shortcuts: bool,
    dock_right: bool,
) {
    let outcome = install_payload(
        shared,
        ctx,
        dest,
        want_startup,
        want_context_menu,
        want_shortcuts,
        dock_right,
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
    want_startup: bool,
    want_context_menu: bool,
    want_shortcuts: bool,
    dock_right: bool,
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

    // Shortcuts, registry integration and the uninstaller are Windows
    // concepts; dev builds on other hosts skip them so the full flow can be
    // exercised headlessly.
    if cfg!(target_os = "windows") {
        if want_shortcuts {
            report_milestone(shared, ctx, 0.74, "Creating shortcuts…");
            if let Some(lnk) = desktop_lnk_path() {
                create_shortcut(&lnk, &dest_path)?;
            }
            if let Some(lnk) = start_menu_lnk_path() {
                create_shortcut(&lnk, &dest_path)?;
            }
        }

        report_milestone(shared, ctx, 0.82, "Writing uninstall script…");
        std::fs::write(
            dest_path.join("uninstall.ps1"),
            uninstall_script(&dest_path, want_startup, want_context_menu),
        )
        .map_err(|err| format!("Could not write uninstall.ps1: {err}"))?;

        report_milestone(shared, ctx, 0.88, "Registering uninstall entry…");
        register_uninstaller(&dest_path)?;

        if want_startup {
            report_milestone(shared, ctx, 0.92, "Enabling Start with Windows…");
            register_startup(&dest_path)?;
        }

        if want_context_menu {
            report_milestone(shared, ctx, 0.95, "Adding Explorer context menu…");
            register_context_menu(&dest_path)?;
        }

        report_milestone(shared, ctx, 0.97, "Saving preferences…");
        persist_dock_preference(dock_right);
    } else {
        // Keep the preference flow working on dev hosts too.
        persist_dock_preference(dock_right);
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
                    &format!("Writing {file_name}…"),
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

fn uninstall_script(dest: &Path, remove_startup: bool, remove_context_menu: bool) -> String {
    let desktop_lnk = desktop_lnk_path().unwrap_or_default();
    let start_menu_lnk = start_menu_lnk_path().unwrap_or_default();
    let startup_part = if remove_startup {
        "Remove-Item -Path 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Run\\AirSlice'\n         "
    } else {
        ""
    };
    let context_part = if remove_context_menu {
        "Remove-Item -Recurse -Force 'HKCU:\\Software\\Classes\\Directory\\shell\\AirSlice'\n         "
    } else {
        ""
    };
    format!(
        "# AirSlice uninstaller (generated by the AirSlice installer).\n\
         $ErrorActionPreference = 'SilentlyContinue'\n\
         Remove-Item -Force '{}\\AirSlice.exe'\n\
         Remove-Item -Force '{}\\mpv.exe'\n\
         Remove-Item -Force '{}\\README.md'\n\
         Remove-Item -Force '{}\\uninstall.ps1'\n\
         Remove-Item -Force '{}'\n\
         Remove-Item -Force '{}'\n\
         {startup_part}\
         {context_part}\
         Remove-Item -Path 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\AirSlice'\n",
        dest.display(),
        dest.display(),
        dest.display(),
        dest.display(),
        desktop_lnk.display(),
        start_menu_lnk.display(),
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
        run_command("reg", &["add", REG_UNINSTALL, "/v", name, "/d", value, "/f"])?;
    }
    // DWORD flags must be typed explicitly or reg stores them as strings.
    for name in ["NoModify", "NoRepair"] {
        run_command(
            "reg",
            &["add", REG_UNINSTALL, "/v", name, "/t", "REG_DWORD", "/d", "1", "/f"],
        )?;
    }
    Ok(())
}

/// HKCU Run entry so AirSlice launches (silently) at sign-in.
fn register_startup(dest: &Path) -> Result<(), String> {
    let exe = dest.join("AirSlice.exe").display().to_string();
    run_command("reg", &["add", REG_RUN, "/v", "AirSlice", "/d", exe.as_str(), "/f"])
}

/// Explorer context menu: right-click a folder -> "Share with AirSlice",
/// which launches the desktop app with --share so it pins the folder and
/// starts hosting immediately.
fn register_context_menu(dest: &Path) -> Result<(), String> {
    let exe = dest.join("AirSlice.exe").display().to_string();
    let command = format!("\"{exe}\" --share \"%V\"");
    run_command("reg", &["add", REG_CONTEXT_DIR, "/ve", "/d", "Share with AirSlice", "/f"])?;
    run_command("reg", &["add", REG_CONTEXT_DIR, "/v", "Icon", "/d", exe.as_str(), "/f"])?;
    run_command("reg", &["add", &format!("{REG_CONTEXT_DIR}\\command"), "/ve", "/d", command.as_str(), "/f"])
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
