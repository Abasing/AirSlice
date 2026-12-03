// FluxLink installer: a small themed egui app that copies the desktop client
// plus its bundled mpv.exe into a folder of the user's choice, creates optional
// shortcuts, and registers an HKCU uninstall entry. The native Windows chrome
// is replaced by a seamless custom title bar, and the theme constants are
// mirrored from desktop/src/app.rs so installer and app feel like one product.

#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

use eframe::egui;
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
// Hover tints for the painted window buttons; close uses the classic Windows red.
const CHROME_HOVER: egui::Color32 = egui::Color32::from_rgb(46, 46, 54);
const CLOSE_HOVER: egui::Color32 = egui::Color32::from_rgb(232, 17, 35);

const VERSION: &str = "0.1.0";
const REG_KEY: &str = "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\FluxLink";

fn main() {
    let viewport = egui::ViewportBuilder::default()
        .with_title("FluxLink Setup")
        .with_inner_size([760.0, 520.0])
        .with_min_inner_size([680.0, 460.0])
        // Seamless chrome: the title bar is drawn by us, not by Windows.
        .with_decorations(false)
        .with_resizable(true)
        .with_transparent(false);

    let options = eframe::NativeOptions {
        viewport,
        ..Default::default()
    };

    if let Err(err) = eframe::run_native(
        "FluxLink Setup",
        options,
        Box::new(|cc| Ok(Box::new(InstallerApp::new(cc)) as Box<dyn eframe::App>)),
    ) {
        eprintln!("FluxLink installer failed to start: {err}");
        std::process::exit(1);
    }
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
            let _ = std::process::Command::new(dest_path.join("FluxLink.exe"))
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

    fn ui_titlebar(&mut self, ctx: &egui::Context) {
        egui::TopBottomPanel::top("titlebar")
            .exact_height(42.0)
            .frame(egui::Frame::none().fill(PANEL_FILL))
            .show(ctx, |ui| {
                ui.with_layout(egui::Layout::left_to_right(egui::Align::Center), |ui| {
                    ui.add_space(12.0);
                    // Brand mark: a tiny accent chip, same idea as app.rs row dots.
                    let (rect, _) =
                        ui.allocate_exact_size(egui::vec2(14.0, 14.0), egui::Sense::hover());
                    ui.painter().rect_filled(rect, 4.0, ACCENT);
                    ui.add_space(8.0);
                    ui.label(
                        egui::RichText::new("FluxLink Setup")
                            .size(13.5)
                            .color(TEXT_MAIN),
                    );

                    // The rest of the bar is a drag surface; 120px stays reserved
                    // for the three 28px chrome buttons so they remain clickable.
                    // click_and_drag (not plain drag) so egui definitely registers
                    // the double-click-to-maximize gesture on every backend.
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

                    if chrome_button(ui, "–", CHROME_HOVER) {
                        ui.ctx()
                            .send_viewport_cmd(egui::ViewportCommand::Minimized(true));
                    }
                    if chrome_button(ui, "□", CHROME_HOVER) {
                        self.toggle_maximized(ui.ctx());
                    }
                    if chrome_button(ui, "✕", CLOSE_HOVER) {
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
                    .inner_margin(egui::Margin::same(28.0))
                    .show(ui, |ui| {
                        ui.vertical_centered(|ui| {
                            ui.add_space(4.0);
                            // Launcher art bundled with the zip. NOTE: in egui 0.28
                            // the macro lives in egui (not egui_extras) and needs the
                            // image loader installed at startup.
                            ui.add(
                                egui::Image::new(egui::include_image!("../../assets/app-512.png"))
                                    .max_size(egui::vec2(96.0, 96.0)),
                            );
                            ui.add_space(10.0);
                            ui.label(
                                egui::RichText::new("FluxLink for Windows")
                                    .size(26.0)
                                    .strong()
                                    .color(TEXT_MAIN),
                            );
                            ui.add_space(2.0);
                            ui.label(
                                egui::RichText::new(
                                    "Watch your phone's library on this PC — every codec, including HEVC and x265.",
                                )
                                .size(13.0)
                                .color(TEXT_DIM),
                            );
                            ui.label(
                                egui::RichText::new(format!(
                                    "Version {VERSION} (bundled with this setup)"
                                ))
                                .size(11.5)
                                .color(TEXT_DIM),
                            );
                            ui.add_space(10.0);
                        });

                        if let Ok(mut state) = self.shared.lock() {
                            // Destination row.
                            ui.horizontal(|ui| {
                                ui.label(
                                    egui::RichText::new("Install to")
                                        .size(13.0)
                                        .color(TEXT_MAIN),
                                );
                                let edit_width =
                                    (ui.available_width() - 100.0).max(120.0);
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

                            ui.add_space(2.0);
                            ui.horizontal(|ui| {
                                ui.checkbox(
                                    &mut state.desktop_shortcut,
                                    "Create desktop shortcut",
                                );
                                ui.checkbox(&mut state.start_menu, "Add to Start menu");
                            });
                        }

                        ui.add_space(6.0);
                        // Quiet expectations: this installer is a zipper, not a
                        // system-wide setup.
                        egui::Frame::default()
                            .fill(FAINT_BG)
                            .rounding(egui::Rounding::same(10.0))
                            .inner_margin(egui::Margin::symmetric(14.0, 10.0))
                            .show(ui, |ui| {
                                ui.set_min_width(ui.available_width());
                                ui.label(
                                    egui::RichText::new("Use portable zip instead")
                                        .size(11.5)
                                        .strong()
                                        .color(TEXT_DIM),
                                );
                                ui.label(
                                    egui::RichText::new(
                                        "This installer copies FluxLink.exe and mpv.exe into the folder you choose and registers an uninstaller entry. Nothing else is touched.",
                                    )
                                    .size(11.5)
                                    .color(TEXT_DIM),
                                );
                            });

                        ui.add_space(10.0);
                        let install_button = egui::Button::new(
                            egui::RichText::new("Install")
                                .size(15.0)
                                .strong()
                                .color(TEXT_MAIN),
                        )
                        .fill(ACCENT)
                        .min_size(egui::vec2(ui.available_width(), 40.0));
                        if ui.add(install_button).clicked() {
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
            egui::Frame::default()
                .fill(WINDOW_FILL)
                .rounding(egui::Rounding::same(18.0))
                .inner_margin(egui::Margin::same(28.0))
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.add_space(48.0);
                        ui.label(
                            egui::RichText::new("Installing FluxLink")
                                .size(20.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.add_space(4.0);
                        ui.label(
                            egui::RichText::new(&status)
                                .size(12.5)
                                .color(TEXT_DIM),
                        );
                    });
                    ui.add_space(24.0);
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
                        ui.add_space(8.0);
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
            egui::Frame::default()
                .fill(WINDOW_FILL)
                .rounding(egui::Rounding::same(18.0))
                .inner_margin(egui::Margin::same(28.0))
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.add_space(40.0);
                        status_dot(ui, 10.0, DONE_GREEN);
                        ui.add_space(10.0);
                        ui.label(
                            egui::RichText::new("FluxLink is installed.")
                                .size(20.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.add_space(4.0);
                        ui.label(egui::RichText::new(&dest).size(12.5).color(TEXT_DIM));
                        ui.add_space(16.0);
                        if let Ok(mut state) = self.shared.lock() {
                            ui.checkbox(&mut state.launch_now, "Launch FluxLink now");
                        }
                    });
                    ui.add_space(8.0);
                    let finish_button = egui::Button::new(
                        egui::RichText::new("Finish")
                            .size(15.0)
                            .strong()
                            .color(TEXT_MAIN),
                    )
                    .fill(ACCENT)
                    .min_size(egui::vec2(ui.available_width(), 40.0));
                    if ui.add(finish_button).clicked() {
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
            egui::Frame::default()
                .fill(WINDOW_FILL)
                .rounding(egui::Rounding::same(18.0))
                .inner_margin(egui::Margin::same(28.0))
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.add_space(40.0);
                        status_dot(ui, 10.0, TEXT_ERROR);
                        ui.add_space(10.0);
                        ui.label(
                            egui::RichText::new("Installation failed")
                                .size(20.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.add_space(4.0);
                        ui.label(egui::RichText::new(message).size(13.0).color(TEXT_ERROR));
                        ui.add_space(16.0);
                    });
                    ui.horizontal(|ui| {
                        if ui.button("Back").clicked() {
                            back_pressed = true;
                        }
                        if ui.button("Close").clicked() {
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

fn ui_footer(ctx: &egui::Context) {
    egui::TopBottomPanel::bottom("footer")
        .exact_height(30.0)
        .frame(egui::Frame::none().fill(PANEL_FILL))
        .show(ctx, |ui| {
            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                ui.add_space(14.0);
                ui.label(
                    egui::RichText::new("FluxLink — local streaming, reimagined")
                        .size(11.0)
                        .color(TEXT_DIM),
                );
            });
        });
}

/// Painted window button (no egui::Button) so the three controls melt into the
/// bar instead of looking like widgets pinned onto it.
fn chrome_button(ui: &mut egui::Ui, glyph: &str, hover_fill: egui::Color32) -> bool {
    let (rect, response) = ui.allocate_exact_size(egui::vec2(28.0, 28.0), egui::Sense::click());
    let hovered = response.hovered();
    if hovered {
        ui.painter().rect_filled(rect, 8.0, hover_fill);
    }
    let glyph_color = if hovered { TEXT_MAIN } else { TEXT_DIM };
    ui.painter().text(
        rect.center(),
        egui::Align2::CENTER_CENTER,
        glyph,
        egui::FontId::proportional(11.0),
        glyph_color,
    );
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

// ---- Install worker (std only, runs off the UI thread) ----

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

    report(shared, ctx, 0.1, "Locating FluxLink.exe and mpv.exe…");
    let exe_dir = std::env::current_exe()
        .ok()
        .and_then(|exe| exe.parent().map(|dir| dir.to_path_buf()))
        .ok_or_else(|| "Could not locate the installer executable.".to_string())?;
    let app_exe = find_payload(&exe_dir, "fluxlink.exe").ok_or_else(|| {
        "FluxLink.exe was not found next to the installer. Use the full zip.".to_string()
    })?;
    let mpv_exe = find_payload(&exe_dir, "mpv.exe").ok_or_else(|| {
        "mpv.exe was not found next to the installer. Use the full zip.".to_string()
    })?;

    let dest_path = PathBuf::from(dest);
    report(shared, ctx, 0.2, "Creating destination folder…");
    std::fs::create_dir_all(&dest_path)
        .map_err(|err| format!("Could not create {}: {err}", dest_path.display()))?;

    report(shared, ctx, 0.35, "Copying FluxLink.exe…");
    std::fs::copy(&app_exe, dest_path.join("FluxLink.exe"))
        .map_err(|err| format!("Could not copy FluxLink.exe: {err}"))?;
    report(shared, ctx, 0.5, "Copying mpv.exe…");
    std::fs::copy(&mpv_exe, dest_path.join("mpv.exe"))
        .map_err(|err| format!("Could not copy mpv.exe: {err}"))?;

    if want_desktop_shortcut {
        report(shared, ctx, 0.6, "Creating desktop shortcut…");
        let lnk = desktop_lnk_path()
            .ok_or_else(|| "Could not resolve the Desktop folder.".to_string())?;
        create_shortcut(&lnk, &dest_path)?;
    }
    if want_start_menu_shortcut {
        report(shared, ctx, 0.7, "Adding to Start menu…");
        let lnk = start_menu_lnk_path()
            .ok_or_else(|| "Could not resolve the Start menu folder.".to_string())?;
        create_shortcut(&lnk, &dest_path)?;
    }
    report(shared, ctx, 0.75, "Shortcuts are in place.");

    report(shared, ctx, 0.9, "Writing uninstall script…");
    std::fs::write(
        dest_path.join("uninstall.ps1"),
        uninstall_script(&dest_path),
    )
    .map_err(|err| format!("Could not write uninstall.ps1: {err}"))?;

    report(shared, ctx, 1.0, "Registering uninstall entry…");
    register_uninstaller(&dest_path)?;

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

fn default_install_dir() -> String {
    // Per-user install under %LOCALAPPDATA% needs no admin rights; the public
    // fallback keeps the field populated on odd setups.
    let base = std::env::var("LOCALAPPDATA").unwrap_or_else(|_| r"C:\Users\Public".to_string());
    PathBuf::from(base).join("FluxLink").to_string_lossy().to_string()
}

/// Case-insensitive payload lookup next to the installer exe; the zip ships the
/// files side by side, so no recursive search is needed.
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
            .join("FluxLink.lnk"),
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
            .join("FluxLink.lnk"),
    )
}

fn create_shortcut(shortcut_path: &Path, dest: &Path) -> Result<(), String> {
    // WScript.Shell COM via PowerShell is the dependable no-dependency way to
    // author .lnk files from Rust. Single quotes keep spaces in paths intact.
    let script = format!(
        "$s=(New-Object -ComObject WScript.Shell).CreateShortcut('{}');$s.TargetPath='{}';$s.WorkingDirectory='{}';$s.Save()",
        shortcut_path.display(),
        dest.join("FluxLink.exe").display(),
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
        "# FluxLink uninstaller (generated by the FluxLink installer).\n\
         $ErrorActionPreference = 'SilentlyContinue'\n\
         Remove-Item -Force '{}\\FluxLink.exe'\n\
         Remove-Item -Force '{}\\mpv.exe'\n\
         Remove-Item -Force '{}'\n\
         Remove-Item -Force '{}'\n\
         Remove-Item -Force '{}\\uninstall.ps1'\n\
         Remove-Item -Path 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Uninstall\\FluxLink'\n",
        dest.display(),
        dest.display(),
        desktop_lnk.display(),
        start_menu_lnk.display(),
        dest.display(),
    )
}

fn register_uninstaller(dest: &Path) -> Result<(), String> {
    let display_icon = dest.join("FluxLink.exe").display().to_string();
    let uninstall_ps1 = dest.join("uninstall.ps1").display().to_string();
    let uninstall_string =
        format!("powershell -ExecutionPolicy Bypass -File \"{uninstall_ps1}\"");

    // Plain string values; reg defaults to REG_SZ. Each /v pair is passed as
    // separate args so std::process::Command handles the quoting for us.
    let string_values = [
        ("DisplayName", "FluxLink"),
        ("DisplayVersion", VERSION),
        ("Publisher", "Zamin"),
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
