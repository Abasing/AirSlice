// egui UI: connect screen, library browser, search, and playback controls.
// All network work runs on worker threads that publish into AppShared, so the
// UI thread never blocks and the window stays responsive on slow Wi-Fi.

use crate::api::{parse_ndjson_line, AirSliceClient, FileItem, FolderHeader, NdjsonRecord, ServerInfo, StorageInfo};
use crate::discovery::{DiscoveryHandle, DiscoveredPhone};
use crate::player::{resolve_mpv_exe, MpvPlayer, MpvStatus};
use crate::updater::UpdateUiState;
use eframe::egui;
use std::io::BufRead;
use std::process::Command;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

const ACCENT: egui::Color32 = egui::Color32::from_rgb(10, 132, 255);
const TEXT_MAIN: egui::Color32 = egui::Color32::from_rgb(245, 245, 247);
const TEXT_DIM: egui::Color32 = egui::Color32::from_rgb(152, 152, 157);
const TEXT_ERROR: egui::Color32 = egui::Color32::from_rgb(255, 105, 97);
const FOLDER_COLOR: egui::Color32 = egui::Color32::from_rgb(94, 158, 255);
const VIDEO_COLOR: egui::Color32 = egui::Color32::from_rgb(10, 132, 255);
const IMAGE_COLOR: egui::Color32 = egui::Color32::from_rgb(48, 209, 88);
const AUDIO_COLOR: egui::Color32 = egui::Color32::from_rgb(191, 90, 242);
const SUB_COLOR: egui::Color32 = egui::Color32::from_rgb(94, 92, 230);
const OTHER_COLOR: egui::Color32 = egui::Color32::from_rgb(120, 120, 128);
const ROW_HEIGHT: f32 = 34.0;

#[derive(PartialEq, Clone, Copy)]
enum Screen {
    Connect,
    Browse,
}

pub struct NowPlaying {
    pub title: String,
}

pub struct AppShared {
    screen: Screen,
    connecting: bool,
    connect_error: Option<String>,
    host_input: String,
    pin_input: String,
    client: Option<Arc<AirSliceClient>>,
    server_info: Option<ServerInfo>,
    storage: Option<StorageInfo>,
    current_path: Option<String>,
    breadcrumb: String,
    parent_path: Option<String>,
    items: Vec<FileItem>,
    loading_folder: bool,
    folder_error: Option<String>,
    search_input: String,
    search_active: bool,
    search_results: Vec<FileItem>,
    search_status: Option<String>,
    status_line: Option<(String, Instant)>,
    now_playing: Option<NowPlaying>,
    generation: u64,
    pending_initial_load: bool,
    update_state: UpdateUiState,
}

impl AppShared {
    fn new() -> Self {
        Self {
            screen: Screen::Connect,
            connecting: false,
            connect_error: None,
            // Phone hotspot gateway is the most common address; users retype it
            // for Wi-Fi or USB tethering modes.
            host_input: "192.168.43.1:8080".to_string(),
            pin_input: String::new(),
            client: None,
            server_info: None,
            storage: None,
            current_path: None,
            breadcrumb: String::new(),
            parent_path: None,
            items: Vec::new(),
            loading_folder: false,
            folder_error: None,
            search_input: String::new(),
            search_active: false,
            search_results: Vec::new(),
            search_status: None,
            status_line: None,
            now_playing: None,
            generation: 0,
            pending_initial_load: false,
            update_state: UpdateUiState::Idle,
        }
    }
}

pub struct AirSliceApp {
    shared: Arc<Mutex<AppShared>>,
    ctx: egui::Context,
    player: Option<MpvPlayer>,
    volume: f32,
    discovery: DiscoveryHandle,
    last_probe: Instant,
}

impl AirSliceApp {
    pub fn new(cc: &eframe::CreationContext<'_>) -> Self {
        configure_theme(&cc.egui_ctx);
        let app = Self {
            shared: Arc::new(Mutex::new(AppShared::new())),
            ctx: cc.egui_ctx.clone(),
            player: None,
            volume: 0.85,
            discovery: DiscoveryHandle::start(),
            last_probe: Instant::now() - Duration::from_secs(10),
        };
        app.start_update_check();
        app
    }

    /// One quiet check at startup; the result surfaces as a pill in the
    /// chrome bar when a newer build is published.
    fn start_update_check(&self) {
        let shared = Arc::clone(&self.shared);
        self.spawn(move || {
            std::thread::sleep(Duration::from_secs(2));
            let outcome = match crate::updater::check_for_update(env!("CARGO_PKG_VERSION")) {
                Ok(Some(info)) => UpdateUiState::Available(info),
                Ok(None) => UpdateUiState::Latest,
                Err(err) => UpdateUiState::Failed(err),
            };
            if let Ok(mut state) = shared.lock() {
                state.update_state = outcome;
            }
        });
    }

    /// One click: download the official release zip, stage it, hand over to
    /// the apply-update child and exit. Works for installer and manual installs.
    fn start_update_download(&self) {
        let info = {
            let state = self.shared.lock().unwrap();
            match &state.update_state {
                UpdateUiState::Available(info) => Some(info.clone()),
                _ => None,
            }
        };
        let Some(info) = info else { return };
        {
            let mut state = self.shared.lock().unwrap();
            state.update_state = UpdateUiState::Downloading;
        }
        let shared = Arc::clone(&self.shared);
        self.spawn(move || {
            match crate::updater::download_update(&info.zip_url) {
                Ok(stage_dir) => {
                    let _ = crate::updater::spawn_apply_update(&stage_dir);
                    // The child relaunches us after replacing the exe.
                    std::process::exit(0);
                }
                Err(err) => {
                    if let Ok(mut state) = shared.lock() {
                        state.update_state = UpdateUiState::Failed(err);
                    }
                }
            }
        });
    }

    fn spawn(&self, job: impl FnOnce() + Send + 'static) {
        let ctx = self.ctx.clone();
        std::thread::spawn(move || {
            job();
            ctx.request_repaint();
        });
    }

    fn set_status(&self, message: impl Into<String>) {
        if let Ok(mut state) = self.shared.lock() {
            state.status_line = Some((message.into(), Instant::now()));
        }
    }

    fn connect_clicked(&mut self) {
        let (host_raw, pin) = {
            let mut state = self.shared.lock().unwrap();
            state.connect_error = None;
            state.connecting = true;
            (
                state.host_input.trim().to_string(),
                state.pin_input.trim().to_string(),
            )
        };
        let host = if host_raw.is_empty() {
            "192.168.43.1:8080".to_string()
        } else if host_raw.starts_with("http://") || host_raw.starts_with("https://") {
            host_raw
        } else {
            format!("http://{host_raw}")
        };
        let shared = Arc::clone(&self.shared);
        self.spawn(move || {
            let base = host.trim_end_matches('/').to_string();
            let client = Arc::new(AirSliceClient::new(&base));
            let outcome = client.server_info().and_then(|info| {
                if info.require_pin || !pin.is_empty() {
                    client.login(&pin)?;
                }
                Ok(info)
            });
            if let Ok(mut state) = shared.lock() {
                match &outcome {
                    Ok(info) => {
                        state.client = Some(client);
                        state.server_info = Some(info.clone());
                        state.screen = Screen::Browse;
                        state.connect_error = None;
                        state.current_path = None;
                        state.items.clear();
                        state.search_active = false;
                        state.search_results.clear();
                        state.pending_initial_load = true;
                        state.storage = None;
                    }
                    Err(err) => {
                        state.connect_error = Some(err.clone());
                    }
                }
                state.connecting = false;
            }
            // Storage stats are optional chrome; fetch them in the background.
            if outcome.is_ok() {
                if let Ok(storage) = base_client_storage(&base, &pin) {
                    if let Ok(mut state) = shared.lock() {
                        state.storage = Some(storage);
                    }
                }
            }
        });
    }

    fn disconnect(&mut self) {
        if let Some(player) = self.player.as_mut() {
            player.stop();
        }
        self.player = None;
        if let Ok(mut state) = self.shared.lock() {
            state.screen = Screen::Connect;
            state.client = None;
            state.server_info = None;
            state.storage = None;
            state.items.clear();
            state.search_results.clear();
            state.search_active = false;
            state.now_playing = None;
            state.current_path = None;
            state.pin_input.clear();
        }
    }

    fn discovered_phones(&self) -> Vec<DiscoveredPhone> {
        self.discovery.snapshot()
    }

    fn use_discovered_phone(&mut self, phone: &DiscoveredPhone) {
        if let Ok(mut state) = self.shared.lock() {
            state.host_input = phone.endpoint();
        }
        self.connect_clicked();
    }

    fn load_folder(&self, target: Option<String>) {
        let (client, generation) = {
            let mut state = self.shared.lock().unwrap();
            state.loading_folder = true;
            state.folder_error = None;
            state.search_active = false;
            state.search_results.clear();
            state.search_status = None;
            state.generation += 1;
            match state.client.clone() {
                Some(client) => (client, state.generation),
                None => return,
            }
        };
        let shared = Arc::clone(&self.shared);
        let ctx = self.ctx.clone();
        self.spawn(move || {
            let mut items: Vec<FileItem> = Vec::new();
            let mut header = FolderHeader::default();
            let mut error = None;
            match client.files_reader(target.as_deref()) {
                Ok(reader) => {
                    for line in reader.lines() {
                        let line = match line {
                            Ok(l) => l,
                            Err(e) => {
                                error = Some(format!("Stream interrupted: {e}"));
                                break;
                            }
                        };
                        match parse_ndjson_line(&line) {
                            Some(NdjsonRecord::Header(h)) => header = h,
                            Some(NdjsonRecord::Item(item)) => {
                                items.push(item);
                                if items.len() % 10 == 0 {
                                    ctx.request_repaint();
                                }
                            }
                            Some(NdjsonRecord::Done) => break,
                            None => continue,
                        }
                    }
                }
                Err(err) => error = Some(err),
            }
            if let Ok(mut state) = shared.lock() {
                if state.generation != generation {
                    return; // A newer navigation superseded this one.
                }
                state.loading_folder = false;
                if let Some(err) = error {
                    state.folder_error = Some(err);
                } else {
                    state.items = items;
                    state.current_path = target;
                    state.breadcrumb = if header.folder_name.is_empty() {
                        "Home".to_string()
                    } else {
                        header.folder_name
                    };
                    state.parent_path = header.parent_path;
                }
            }
        });
    }

    fn start_search(&self) {
        let (client, query, from_path, generation) = {
            let mut state = self.shared.lock().unwrap();
            state.search_active = true;
            state.search_results.clear();
            state.folder_error = None;
            state.search_status = Some("Scanning".to_string());
            state.generation += 1;
            match state.client.clone() {
                Some(client) => (
                    client,
                    state.search_input.trim().to_string(),
                    state.current_path.clone(),
                    state.generation,
                ),
                None => return,
            }
        };
        let shared = Arc::clone(&self.shared);
        let ctx = self.ctx.clone();
        self.spawn(move || {
            let mut found = 0usize;
            match client.search_reader(Some(&query), None, from_path.as_deref()) {
                Ok(reader) => {
                    for line in reader.lines() {
                        let line = match line {
                            Ok(l) => l,
                            Err(_) => break,
                        };
                        match parse_ndjson_line(&line) {
                            Some(NdjsonRecord::Item(item)) => {
                                found += 1;
                                let repaint = found % 4 == 0;
                                if let Ok(mut state) = shared.lock() {
                                    state.search_results.push(item);
                                    if repaint {
                                        state.search_status =
                                            Some(format!("Scanning — {found} matches"));
                                    }
                                }
                                if repaint {
                                    ctx.request_repaint();
                                }
                            }
                            Some(NdjsonRecord::Done) => break,
                            _ => continue,
                        }
                    }
                }
                Err(err) => {
                    if let Ok(mut state) = shared.lock() {
                        state.folder_error = Some(err);
                    }
                }
            }
            if let Ok(mut state) = shared.lock() {
                if state.generation == generation {
                    state.search_status = Some(format!("Done — {found} matches"));
                }
            }
        });
    }

    fn open_or_play(&mut self, item: &FileItem) {
        if item.is_directory {
            self.load_folder(Some(item.path.clone()));
            return;
        }
        let client = {
            let state = self.shared.lock().unwrap();
            match state.client.clone() {
                Some(client) => client,
                None => return,
            }
        };
        if item.is_media_video || item.is_media_image {
            if let Some(player) = self.player.as_mut() {
                player.stop();
            }
            let url = client.media_url(&item.path, item.is_media_video);
            let mpv_path = resolve_mpv_exe();
            match MpvPlayer::launch(&mpv_path, &url, &item.name) {
                Ok(player) => {
                    self.player = Some(player);
                    if let Ok(mut state) = self.shared.lock() {
                        state.now_playing = Some(NowPlaying {
                            title: item.name.clone(),
                        });
                    }
                }
                Err(err) => {
                    self.set_status(format!("Playback failed: {err}"));
                }
            }
        } else {
            // Images, audio, documents: hand them to the OS default handler.
            let url = client.media_url(&item.path, false);
            open_in_browser(&url);
            self.set_status(format!("Opening {} in your default app", item.name));
        }
    }

    fn sync_player(&mut self) {
        let finished = self
            .player
            .as_mut()
            .map(|p| p.status().finished || !p.is_running())
            .unwrap_or(false);
        if finished {
            if let Some(player) = self.player.as_mut() {
                player.stop();
            }
            self.player = None;
            if let Ok(mut state) = self.shared.lock() {
                state.now_playing = None;
            }
        }
    }
}

impl eframe::App for AirSliceApp {
    fn update(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        self.sync_player();

        // Discovery only matters before pairing; keep the probe alive and the
        // roster fresh while the connect screen is visible.
        let screen = self
            .shared
            .lock()
            .map(|s| s.screen)
            .unwrap_or(Screen::Connect);
        if screen == Screen::Connect {
            if self.last_probe.elapsed() >= Duration::from_secs(2) {
                self.last_probe = Instant::now();
                self.discovery.send_probe();
            }
            ctx.request_repaint_after(Duration::from_millis(700));
        }

        let needs_initial_load = self
            .shared
            .lock()
            .map(|mut s| {
                if s.pending_initial_load {
                    s.pending_initial_load = false;
                    true
                } else {
                    false
                }
            })
            .unwrap_or(false);
        if needs_initial_load {
            self.load_folder(None);
        }

        if self.player.is_some() {
            ctx.request_repaint_after(Duration::from_millis(300));
        }
        let toast_live = self
            .shared
            .lock()
            .ok()
            .and_then(|s| s.status_line.as_ref().map(|(_, t)| t.elapsed() < Duration::from_secs(4)))
            .unwrap_or(false);
        if toast_live {
            ctx.request_repaint_after(Duration::from_millis(500));
        }
        self.ui_title_bar(ctx);
        match screen {
            Screen::Connect => self.ui_connect(ctx),
            Screen::Browse => {
                self.ui_top_bar(ctx);
                self.ui_sidebar(ctx);
                self.ui_browse(ctx);
            }
        }
        self.ui_toast(ctx);
    }
}

impl Drop for AirSliceApp {
    fn drop(&mut self) {
        if let Some(player) = self.player.as_mut() {
            player.stop();
        }
    }
}

fn configure_theme(ctx: &egui::Context) {
    let mut style = (*ctx.style()).clone();
    style.visuals = egui::Visuals::dark();
    style.visuals.panel_fill = egui::Color32::from_rgb(16, 16, 20);
    style.visuals.window_fill = egui::Color32::from_rgb(22, 22, 27);
    style.visuals.extreme_bg_color = egui::Color32::from_rgb(10, 10, 13);
    style.visuals.faint_bg_color = egui::Color32::from_rgb(24, 24, 30);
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

fn pretty_connection(mode: &str) -> &'static str {
    match mode {
        "HOTSPOT_DIRECT" => "hotspot turbo",
        "USB_TETHERING" => "USB tethering",
        _ => "Wi-Fi",
    }
}

fn format_time(seconds: f64) -> String {
    if seconds <= 0.0 || !seconds.is_finite() {
        return "--:--".to_string();
    }
    let total = seconds as u64;
    let h = total / 3600;
    let m = (total % 3600) / 60;
    let s = total % 60;
    if h > 0 {
        format!("{h}:{m:02}:{s:02}")
    } else {
        format!("{m}:{s:02}")
    }
}

fn file_kind(item: &FileItem) -> &'static str {
    if item.is_directory {
        return "folder";
    }
    let ext = item
        .name
        .rsplit('.')
        .next()
        .unwrap_or("")
        .to_ascii_lowercase();
    if item.is_media_video {
        "video"
    } else if item.is_media_image {
        "image"
    } else if item.mime_type.starts_with("audio/")
        || matches!(
            ext.as_str(),
            "mp3" | "flac" | "wav" | "aac" | "ogg" | "m4a" | "opus" | "wma" | "amr" | "mid"
        )
    {
        "audio"
    } else if matches!(ext.as_str(), "srt" | "ass" | "vtt" | "ssa" | "sub") {
        "subtitle"
    } else {
        "other"
    }
}

fn kind_color(kind: &str) -> egui::Color32 {
    match kind {
        "folder" => FOLDER_COLOR,
        "video" => VIDEO_COLOR,
        "image" => IMAGE_COLOR,
        "audio" => AUDIO_COLOR,
        "subtitle" => SUB_COLOR,
        _ => OTHER_COLOR,
    }
}

fn ext_label(item: &FileItem) -> String {
    if item.is_directory {
        return "DIR".to_string();
    }
    item.name
        .rsplit('.')
        .next()
        .unwrap_or("FILE")
        .to_ascii_uppercase()
        .chars()
        .take(4)
        .collect()
}

fn kind_dot(ui: &mut egui::Ui, item: &FileItem) {
    let (rect, _) = ui.allocate_exact_size(egui::vec2(14.0, 14.0), egui::Sense::hover());
    ui.painter()
        .rect_filled(rect, 4.0, kind_color(file_kind(item)));
}

impl AirSliceApp {
    /// Seamless in-theme chrome: brand, drag region, update pill and the
    /// window buttons — replaces the OS title bar entirely.
    fn ui_title_bar(&mut self, ctx: &egui::Context) {
        let mut start_download = false;
        egui::TopBottomPanel::top("chrome")
            .exact_height(42.0)
            .frame(
                egui::Frame::default()
                    .fill(egui::Color32::from_rgb(16, 16, 20))
                    .inner_margin(egui::Margin::symmetric(12.0, 6.0)),
            )
            .show(ctx, |ui| {
                ui.horizontal(|ui| {
                    // Brand chip
                    let (chip_rect, _) = ui.allocate_exact_size(egui::vec2(16.0, 16.0), egui::Sense::hover());
                    ui.painter().rect_filled(chip_rect, 4.0, ACCENT);
                    ui.label(
                        egui::RichText::new("AirSlice")
                            .strong()
                            .size(13.5)
                            .color(TEXT_MAIN),
                    );

                    // Update pill: only visible when there is something to say.
                    let update_state = self
                        .shared
                        .lock()
                        .ok()
                        .map(|s| s.update_state.clone())
                        .unwrap_or(UpdateUiState::Idle);
                    match &update_state {
                        UpdateUiState::Available(info) => {
                            let pill = ui.add(
                                egui::Button::new(
                                    egui::RichText::new(format!("Update ready — v{}", info.version))
                                        .size(11.5)
                                        .strong(),
                                )
                                .fill(ACCENT.linear_multiply(0.22))
                                .stroke(egui::Stroke::new(1.0, ACCENT))
                                .rounding(egui::Rounding::same(20.0)),
                            );
                            if pill.clicked() {
                                start_download = true;
                            }
                            if pill.hovered() {
                                ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                            }
                        }
                        UpdateUiState::Downloading => {
                            ui.add(egui::Spinner::new().size(14.0));
                            ui.label(
                                egui::RichText::new("Installing update…")
                                    .size(11.5)
                                    .color(TEXT_DIM),
                            );
                        }
                        UpdateUiState::Failed(_) => {
                            let pill = ui.add(
                                egui::Button::new(
                                    egui::RichText::new("Update failed — retry")
                                        .size(11.5)
                                        .color(TEXT_ERROR),
                                )
                                .fill(egui::Color32::TRANSPARENT)
                                .stroke(egui::Stroke::new(1.0, TEXT_ERROR.gamma_multiply(0.6)))
                                .rounding(egui::Rounding::same(20.0)),
                            );
                            if pill.clicked() {
                                start_download = true;
                            }
                        }
                        _ => {}
                    }

                    // Drag surface between the header widgets and the buttons.
                    let drag_width = (ui.available_width() - 132.0).max(0.0);
                    let (drag_rect, drag_response) = ui.allocate_exact_size(
                        egui::vec2(drag_width, 30.0),
                        egui::Sense::click_and_drag(),
                    );
                    if drag_response.dragged() {
                        ui.ctx().send_viewport_cmd(egui::ViewportCommand::StartDrag);
                    }
                    if drag_response.double_clicked() {
                        toggle_maximize(ui);
                    }
                    let _ = drag_rect;

                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        window_button(ui, "close", |ui| {
                            ui.ctx().send_viewport_cmd(egui::ViewportCommand::Close);
                        });
                        window_button(ui, "maximize", |ui| {
                            toggle_maximize(ui);
                        });
                        window_button(ui, "minimize", |ui| {
                            ui.ctx().send_viewport_cmd(egui::ViewportCommand::Minimized(true));
                        });
                    });
                });
            });
        if start_download {
            self.start_update_download();
        }
    }

    fn ui_connect(&mut self, ctx: &egui::Context) {
        let mut connect_pressed = false;
        let mut picked_phone: Option<DiscoveredPhone> = None;
        egui::CentralPanel::default().show(ctx, |ui| {
            let mut connecting = false;
            let mut error: Option<String> = None;
            egui::Frame::default()
                .fill(egui::Color32::from_rgb(22, 22, 27))
                .rounding(egui::Rounding::same(18.0))
                .inner_margin(egui::Margin::same(28.0))
                .show(ui, |ui| {
                    ui.set_min_width(400.0);
                    ui.vertical_centered(|ui| {
                        ui.add_space(4.0);
                        ui.label(
                            egui::RichText::new("AirSlice")
                                .size(30.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.label(
                            egui::RichText::new(
                                "Stream from your phone with full codec support (HEVC / x265 / DTS)",
                            )
                            .size(13.0)
                            .color(TEXT_DIM),
                        );
                        ui.add_space(16.0);
                    });

                    if let Ok(mut state) = self.shared.lock() {
                        connecting = state.connecting;
                        error = state.connect_error.clone();
                        ui.horizontal(|ui| {
                            ui.label(
                                egui::RichText::new("Phone address")
                                    .color(TEXT_DIM)
                                    .size(13.0),
                            );
                            ui.add_sized(
                                [ui.available_width(), 26.0],
                                egui::TextEdit::singleline(&mut state.host_input)
                                    .hint_text("192.168.43.1:8080"),
                            );
                        });
                        ui.add_space(6.0);
                        ui.horizontal(|ui| {
                            ui.label(
                                egui::RichText::new("Pairing PIN").color(TEXT_DIM).size(13.0),
                            );
                            ui.add_sized(
                                [ui.available_width(), 26.0],
                                egui::TextEdit::singleline(&mut state.pin_input)
                                    .hint_text("4-digit code from the app")
                                    .password(true),
                            );
                        });
                        ui.add_space(16.0);
                        connect_pressed = ui
                            .add_sized(
                                [ui.available_width(), 38.0],
                                egui::Button::new(egui::RichText::new(if connecting {
                                    "Connecting…"
                                } else {
                                    "Connect"
                                })
                                .strong()),
                            )
                            .clicked();
                    }
                    if let Some(err) = error {
                        ui.add_space(10.0);
                        ui.label(egui::RichText::new(err).color(TEXT_ERROR).size(13.0));
                    }
                    ui.add_space(10.0);
                    ui.label(
                        egui::RichText::new(
                            "Open AirSlice on your phone, start the server, then enter the address shown there and the PIN.",
                        )
                        .size(12.0)
                        .color(TEXT_DIM),
                    );
                });

                // Phones found on this network by the LocalSend-style listener.
                let phones = self.discovered_phones();
                if !phones.is_empty() {
                    ui.add_space(14.0);
                    ui.separator();
                    ui.add_space(6.0);
                    ui.label(
                        egui::RichText::new("NEARBY PHONES")
                            .size(11.0)
                            .strong()
                            .color(TEXT_DIM),
                    );
                    for phone in phones {
                        let row = ui
                            .horizontal(|ui| {
                                let (dot, _) = ui.allocate_exact_size(egui::vec2(8.0, 8.0), egui::Sense::hover());
                                ui.painter().rect_filled(dot, 4.0, IMAGE_COLOR);
                                ui.label(
                                    egui::RichText::new(&phone.name)
                                        .size(13.0)
                                        .color(TEXT_MAIN)
                                        .strong(),
                                );
                                ui.label(
                                    egui::RichText::new(phone.endpoint())
                                        .size(11.5)
                                        .color(TEXT_DIM),
                                );
                            })
                            .response
                            .interact(egui::Sense::click());
                        if row.clicked() {
                            picked_phone = Some(phone);
                        }
                        if row.hovered() {
                            ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                        }
                    }
                    ui.add_space(4.0);
                    ui.label(
                        egui::RichText::new("Tap a phone to pair instantly.")
                            .size(11.0)
                            .color(TEXT_DIM),
                    );
                }
        });
        if connect_pressed {
            self.connect_clicked();
        }
        if let Some(phone) = picked_phone {
            self.use_discovered_phone(&phone);
        }
    }

    fn ui_top_bar(&mut self, ctx: &egui::Context) {
        let mut disconnect = false;
        egui::TopBottomPanel::top("top_bar").show(ctx, |ui| {
            ui.add_space(8.0);
            ui.horizontal(|ui| {
                ui.add_space(4.0);
                ui.label(
                    egui::RichText::new("AirSlice")
                        .strong()
                        .size(17.0)
                        .color(TEXT_MAIN),
                );
                if let Ok(state) = self.shared.lock() {
                    if let Some(info) = &state.server_info {
                        ui.label(
                            egui::RichText::new(format!(
                                "Connected to {} · {}",
                                info.device_name,
                                pretty_connection(&info.connection_mode)
                            ))
                            .size(12.0)
                            .color(TEXT_DIM),
                        );
                    }
                }
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui.button("Disconnect").clicked() {
                        disconnect = true;
                    }
                });
            });
            ui.add_space(8.0);
        });
        if disconnect {
            self.disconnect();
        }
    }

    fn ui_sidebar(&mut self, ctx: &egui::Context) {
        let mut go_home = false;
        let mut refresh = false;
        egui::SidePanel::left("sidebar")
            .resizable(false)
            .exact_width(264.0)
            .show(ctx, |ui| {
                ui.add_space(10.0);

                // Phone storage card
                if let Ok(state) = self.shared.lock() {
                    if let Some(storage) = &state.storage {
                        ui.label(
                            egui::RichText::new("PHONE STORAGE")
                                .size(11.0)
                                .color(TEXT_DIM)
                                .strong(),
                        );
                        ui.add_space(2.0);
                        ui.label(
                            egui::RichText::new(format!(
                                "{} free of {}",
                                storage.formatted_free, storage.formatted_total
                            ))
                            .size(13.0),
                        );
                        ui.add(
                            egui::ProgressBar::new(
                                ((storage.used_percentage / 100.0).clamp(0.0, 1.0)) as f32,
                            )
                            .text(format!("{:.0}% used", storage.used_percentage)),
                        );
                        ui.add_space(10.0);
                    }
                }

                ui.horizontal(|ui| {
                    if ui.button("Home").clicked() {
                        go_home = true;
                    }
                    if ui.button("Refresh").clicked() {
                        refresh = true;
                    }
                });
                ui.add_space(8.0);
                ui.separator();

                // Now-playing card with live controls over IPC.
                let playing = self
                    .shared
                    .lock()
                    .ok()
                    .and_then(|s| s.now_playing.as_ref().map(|p| p.title.clone()));
                if let Some(title) = playing {
                    let status: MpvStatus = self
                        .player
                        .as_ref()
                        .map(|p| p.status())
                        .unwrap_or_default();
                    ui.add_space(6.0);
                    ui.label(
                        egui::RichText::new("NOW PLAYING")
                            .size(11.0)
                            .color(TEXT_DIM)
                            .strong(),
                    );
                    ui.add(
                        egui::Label::new(
                            egui::RichText::new(title).size(13.0).color(TEXT_MAIN),
                        )
                        .truncate(),
                    );
                    if status.duration > 0.0 {
                        ui.add(
                            egui::ProgressBar::new(
                                ((status.time_pos / status.duration).clamp(0.0, 1.0)) as f32,
                            )
                            .text(format!(
                                "{} / {}",
                                format_time(status.time_pos),
                                format_time(status.duration)
                            )),
                        );
                    } else {
                        ui.add(egui::ProgressBar::new(0.0).text(format_time(status.time_pos)));
                    }
                    ui.horizontal(|ui| {
                        if ui.button(if status.paused { "Play" } else { "Pause" }).clicked() {
                            if let Some(player) = self.player.as_ref() {
                                player.toggle_pause();
                            }
                        }
                        if ui.button("<< 10s").clicked() {
                            if let Some(player) = self.player.as_ref() {
                                player.seek_relative(-10.0);
                            }
                        }
                        if ui.button("10s >>").clicked() {
                            if let Some(player) = self.player.as_ref() {
                                player.seek_relative(10.0);
                            }
                        }
                    });
                    ui.horizontal(|ui| {
                        ui.label(egui::RichText::new("Speed").size(12.0).color(TEXT_DIM));
                        for rate in [0.5, 1.0, 1.5, 2.0] {
                            if ui
                                .selectable_label(
                                    (status.speed - rate).abs() < 0.05,
                                    format!("{rate}x"),
                                )
                                .clicked()
                            {
                                if let Some(player) = self.player.as_ref() {
                                    player.set_speed(rate);
                                }
                            }
                        }
                    });
                    ui.horizontal(|ui| {
                        ui.label(egui::RichText::new("Volume").size(12.0).color(TEXT_DIM));
                        if ui
                            .add(egui::Slider::new(&mut self.volume, 0.0..=1.0).show_value(false))
                            .changed()
                        {
                            if let Some(player) = self.player.as_ref() {
                                player.set_volume((self.volume * 100.0).round() as f64);
                            }
                        }
                    });
                    ui.separator();
                }

                ui.with_layout(egui::Layout::bottom_up(egui::Align::LEFT), |ui| {
                    ui.add_space(10.0);
                    ui.label(
                        egui::RichText::new(
                            "Playback runs on bundled mpv - every codec the phone serves plays here, including HEVC/x265 movies that browsers cannot decode.",
                        )
                        .size(11.0)
                        .color(TEXT_DIM),
                    );
                });
            });
        if go_home {
            self.load_folder(None);
        } else if refresh {
            let target = self
                .shared
                .lock()
                .ok()
                .and_then(|s| s.current_path.clone());
            self.load_folder(target);
        }
    }

    fn ui_browse(&mut self, ctx: &egui::Context) {
        let mut open_item: Option<FileItem> = None;
        let mut nav_parent = false;
        let mut do_search = false;
        let mut exit_search = false;

        egui::CentralPanel::default().show(ctx, |ui| {
            let mut state = self.shared.lock().unwrap();

            // Toolbar: back, breadcrumb, search box.
            ui.horizontal(|ui| {
                let back_label = if state.search_active { "← Results" } else { "←" };
                if ui.button(back_label).clicked() {
                    if state.search_active {
                        exit_search = true;
                    } else if state.parent_path.is_some() {
                        nav_parent = true;
                    }
                }
                ui.label(
                    egui::RichText::new(if state.search_active {
                        format!("Search results for \"{}\"", state.search_input)
                    } else {
                        state.breadcrumb.clone()
                    })
                    .size(14.0)
                    .strong()
                    .color(TEXT_MAIN),
                );
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    if ui
                        .add_sized(
                            [260.0, 26.0],
                            egui::TextEdit::singleline(&mut state.search_input)
                                .hint_text("Search everything under this folder…"),
                        )
                        .lost_focus()
                        && ui.input(|i| i.key_pressed(egui::Key::Enter))
                    {
                        do_search = true;
                    }
                    if ui.button("Search").clicked() {
                        do_search = true;
                    }
                });
            });
            ui.add_space(2.0);

            // Status row.
            if let Some(err) = &state.folder_error {
                ui.label(
                    egui::RichText::new(format!("Couldn't load this folder: {err}"))
                        .color(TEXT_ERROR)
                        .size(13.0),
                );
            }
            if state.loading_folder {
                ui.horizontal(|ui| {
                    ui.add(egui::Spinner::new().size(16.0));
                    ui.label(
                        egui::RichText::new("Loading folder…")
                            .size(13.0)
                            .color(TEXT_DIM),
                    );
                });
            }
            if let Some(status) = &state.search_status {
                ui.label(egui::RichText::new(status).size(12.0).color(TEXT_DIM));
            }

            // File rows (virtualized: only visible rows are painted).
            let item_count = if state.search_active {
                state.search_results.len()
            } else {
                state.items.len()
            };
            ui.add_space(4.0);
            if item_count == 0 && !state.loading_folder {
                let message = if state.search_active {
                    "No matches yet - the scan is still running."
                } else {
                    "This folder is empty."
                };
                ui.vertical_centered(|ui| {
                    ui.add_space(60.0);
                    ui.label(egui::RichText::new(message).size(14.0).color(TEXT_DIM));
                });
            } else {
                let items = if state.search_active {
                    &state.search_results
                } else {
                    &state.items
                };
                let total_label = egui::RichText::new(format!("{item_count} items"))
                    .size(11.0)
                    .color(TEXT_DIM);
                ui.label(total_label);
                let width = ui.available_width();
                egui::ScrollArea::vertical()
                    .auto_shrink([false, false])
                    .show_rows(ui, ROW_HEIGHT, item_count, |ui, range| {
                        for index in range {
                            let item = &items[index];
                            let name_width = (width - 330.0).max(180.0);
                            let row = ui
                                .horizontal(|ui| {
                                    kind_dot(ui, item);
                                    ui.add_sized(
                                        [name_width, ROW_HEIGHT - 6.0],
                                        egui::Label::new(
                                            egui::RichText::new(item.name.clone())
                                                .size(13.5)
                                                .color(if item.is_directory {
                                                    ACCENT
                                                } else {
                                                    TEXT_MAIN
                                                })
                                                .strong(),
                                        )
                                        .truncate(),
                                    );
                                    if state.search_active {
                                        if let Some(dir) = &item.dir_path {
                                            ui.add_sized(
                                                [120.0, ROW_HEIGHT - 6.0],
                                                egui::Label::new(
                                                    egui::RichText::new(dir.clone())
                                                        .size(11.0)
                                                        .color(TEXT_DIM),
                                                )
                                                .truncate(),
                                            );
                                        }
                                    }
                                    ui.add_sized(
                                        [80.0, ROW_HEIGHT - 6.0],
                                        egui::Label::new(
                                            egui::RichText::new(item.formatted_size.clone())
                                                .size(12.0)
                                                .color(TEXT_DIM),
                                        )
                                        .truncate(),
                                    );
                                    ui.add_sized(
                                        [110.0, ROW_HEIGHT - 6.0],
                                        egui::Label::new(
                                            egui::RichText::new(item.formatted_date.clone())
                                                .size(12.0)
                                                .color(TEXT_DIM),
                                        )
                                        .truncate(),
                                    );
                                    ui.label(
                                        egui::RichText::new(ext_label(item))
                                            .size(10.5)
                                            .color(kind_color(file_kind(item))),
                                    );
                                })
                                .response
                                .interact(egui::Sense::click());
                            if row.clicked() {
                                open_item = Some(item.clone());
                            }
                            if row.hovered() {
                                ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                            }
                            row.on_hover_text(item.path.clone());
                        }
                    });
            }
        });

        if exit_search {
            if let Ok(mut state) = self.shared.lock() {
                state.search_active = false;
                state.search_status = None;
            }
        }
        if do_search {
            self.start_search();
        }
        if nav_parent {
            let parent = self.shared.lock().ok().and_then(|s| s.parent_path.clone());
            if let Some(parent) = parent {
                self.load_folder(Some(parent));
            }
        }
        if let Some(item) = open_item {
            self.open_or_play(&item);
        }
    }

    fn ui_toast(&mut self, ctx: &egui::Context) {
        let toast = self
            .shared
            .lock()
            .ok()
            .and_then(|s| s.status_line.clone())
            .filter(|(_, at)| at.elapsed() < Duration::from_secs(4));
        if let Some((message, _)) = toast {
            egui::Area::new(egui::Id::new("status_toast"))
                .anchor(egui::Align2::CENTER_BOTTOM, [0.0, -28.0])
                .show(ctx, |ui| {
                    egui::Frame::default()
                        .fill(egui::Color32::from_rgb(44, 44, 48))
                        .rounding(egui::Rounding::same(20.0))
                        .inner_margin(egui::Margin::symmetric(16.0, 10.0))
                        .stroke(egui::Stroke::new(1.0, egui::Color32::from_rgb(70, 70, 78)))
                        .show(ui, |ui| {
                            ui.label(egui::RichText::new(message).size(13.0).color(TEXT_MAIN));
                        });
                });
        }
    }
}

/// Optional storage fetch used right after pairing; failures are silent.
fn base_client_storage(base: &str, pin: &str) -> Result<StorageInfo, String> {
    let client = AirSliceClient::new(base);
    if !pin.is_empty() {
        let _ = client.login(pin);
    }
    client.storage()
}

#[cfg(windows)]
fn open_in_browser(url: &str) {
    use std::os::windows::process::CommandExt;
    const CREATE_NO_WINDOW: u32 = 0x0800_0000;
    let _ = Command::new("cmd")
        .args(["/C", "start", "", url])
        .creation_flags(CREATE_NO_WINDOW)
        .spawn();
}

#[cfg(not(windows))]
fn open_in_browser(url: &str) {
    let _ = Command::new("xdg-open").arg(url).spawn();
}

fn toggle_maximize(ui: &egui::Ui) {
    let maximized = ui.input(|i| i.viewport().maximized.unwrap_or(false));
    ui.ctx().send_viewport_cmd(egui::ViewportCommand::Maximized(!maximized));
}

/// Seamless window button drawn with vectors only (no font-coverage risk):
/// a dash, an outline square, and a cross — with a soft hover highlight.
fn window_button(ui: &mut egui::Ui, kind: &str, on_click: impl FnOnce(&mut egui::Ui)) {
    let (rect, response) = ui.allocate_exact_size(egui::vec2(30.0, 30.0), egui::Sense::click());
    let hover = response.hovered();
    let fill = if hover {
        if kind == "close" {
            egui::Color32::from_rgb(196, 43, 28)
        } else {
            egui::Color32::from_rgb(58, 58, 64)
        }
    } else {
        egui::Color32::TRANSPARENT
    };
    ui.painter().rect_filled(rect, 6.0, fill);

    let stroke = egui::Stroke::new(1.3, TEXT_MAIN);
    let center = rect.center();
    match kind {
        "minimize" => {
            let from = egui::pos2(center.x - 5.0, center.y);
            let to = egui::pos2(center.x + 5.0, center.y);
            ui.painter().line_segment([from, to], stroke);
        }
        "maximize" => {
            let half = 5.0;
            let rect = egui::Rect::from_center_size(
                center,
                egui::vec2(half * 2.0, half * 2.0),
            );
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
    if response.clicked() {
        on_click(ui);
    }
}
