// AirSlice desktop UI — the Fluent-2 / OLED redesign.
//
// Layout mirrors the approved prototype: a seamless 42px title bar with live
// pills (connection, host, visibility), a Fluent nav rail (Stream & Media /
// File Relay / This PC Host / Settings), a 16:9 media grid
// with thumbnails and 2px progress hairlines, and a dynamic-island dock pill
// (top or right edge, per Settings) that keeps playback state visible.
//
// Backend rules are unchanged: every network/player action runs on worker
// threads publishing into AppShared, so the UI thread never blocks.

use crate::camera_view::CameraView;
use crate::api::{parse_ndjson_line, AirSliceClient, FileItem, FolderHeader, NdjsonRecord, ServerInfo, StorageInfo};
use crate::discovery::{DiscoveryHandle, DiscoveredPhone};
use crate::host::{HostConfig, HostEngine};
use crate::player::{resolve_mpv_exe, MpvPlayer};
use crate::resume::ResumeStore;
use crate::settings::Settings;
use crate::theme::*;
use crate::thumb::ThumbCache;
use crate::updater::UpdateUiState;
use eframe::egui;
use egui::Pos2;
use std::collections::HashSet;
use std::io::BufRead;
use std::process::Command;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

#[derive(PartialEq, Clone, Copy)]
enum Screen {
    Connect,
    Browse,
}

#[derive(PartialEq, Clone, Copy)]
enum NavTab {
    Stream,
    Relay,
    Host,
    Settings,
}

pub struct NowPlaying {
    pub title: String,
    pub path: String,
    pub base_url: String,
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
    /// Open the Live Camera viewer as soon as pairing completes.
    open_camera_after_connect: bool,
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
            open_camera_after_connect: false,
        }
    }
}

/// Driven by the `--selftest <seconds> [diag.json]` CLI flag: writes window
/// geometry and pointer-alignment samples while the app runs, so a
/// screenshot run on a real Windows desktop proves both the layout and the
/// input mapping instead of hoping they are right.
struct SelftestHarness {
    started: Instant,
    duration: Duration,
    diag_path: Option<std::path::PathBuf>,
    last_sample: Instant,
    size_applied: bool,
    last_os_cursor: Option<(i32, i32)>,
    record_at: Option<f64>,
    record_done: bool,
    switch_at: Option<f64>,
    switch_done: bool,
}

impl SelftestHarness {
    fn sample(
        &mut self,
        ctx: &egui::Context,
        app_state: Option<(
            String,
            bool,
            bool,
            Option<(String, String, Option<(usize, usize, Vec<u8>)>, u64, String, bool, bool)>,
        )>,
    ) {
        if self.last_sample.elapsed() < Duration::from_millis(500) {
            return;
        }
        // Scripted CI runs park the cursor at new positions between shots; a
        // sample taken mid-move would pair the OS cursor with the previous
        // egui pointer event and read as a false offset. Skip until settled.
        let os_cursor = os_cursor_px();
        if self.last_os_cursor == Some(os_cursor) {
            self.last_sample = Instant::now();
        } else {
            self.last_os_cursor = Some(os_cursor);
            return;
        }
        let geometry = ctx.input(|i| {
            (
                i.viewport().inner_rect,
                i.viewport().outer_rect,
                i.viewport().native_pixels_per_point,
                i.pointer.latest_pos(),
            )
        });
        let (inner, outer, native_ppp, pointer) = geometry;
        let rect_to_json = |r: Option<egui::Rect>| r.map(|r| {
            serde_json::json!([r.min.x, r.min.y, r.max.x, r.max.y])
        });
        let mut sample = serde_json::json!({
            "t_sec": self.started.elapsed().as_secs_f64(),
            "egui_pixels_per_point": ctx.pixels_per_point(),
            "native_pixels_per_point": native_ppp,
            "egui_screen_rect_points": ctx.input(|i| rect_to_json(Some(i.raw.screen_rect.unwrap_or(egui::Rect::NOTHING)))),
            "viewport_inner_rect_points": rect_to_json(inner),
            "viewport_outer_rect_points": rect_to_json(outer),
            "egui_pointer_pos_points": pointer.map(|p| [p.x, p.y]),
            "os_cursor_pos_px": os_cursor_px(),
        });
        if let Some((screen, open_cam_flag, viewer_open, camera)) = app_state {
            sample["app_screen"] = serde_json::Value::String(screen);
            sample["open_camera_after_connect"] = serde_json::Value::Bool(open_cam_flag);
            sample["camera_viewer_open"] = serde_json::Value::Bool(viewer_open);
            if let Some((phase, err, frame, decoded, facing, rec_req, rec_open)) = camera {
                sample["camera_phase"] = serde_json::Value::String(phase);
                sample["camera_error"] = serde_json::Value::String(err);
                sample["camera_frames_decoded"] = serde_json::json!(decoded);
                sample["camera_facing"] = serde_json::Value::String(facing);
                sample["camera_record_requested"] = serde_json::Value::Bool(rec_req);
                sample["camera_recorder_open"] = serde_json::Value::Bool(rec_open);
                if let Some((w, h, px)) = frame {
                    sample["camera_frame"] =
                        serde_json::json!({"width": w, "height": h, "first_px": px});
                }
            }
        }
        if let Some(path) = &self.diag_path {
            if let Ok(mut file) = std::fs::OpenOptions::new().create(true).append(true).open(path) {
                use std::io::Write as _;
                let _ = writeln!(file, "{sample}");
            }
        } else {
            println!("{sample}");
        }
    }

    fn expired(&self) -> bool {
        self.started.elapsed() >= self.duration
    }
}

/// Physical-pixel cursor position straight from the OS, next to the egui
/// pointer position in the same sample: equal values prove the input path
/// maps the cursor where it really is.
#[cfg(windows)]
fn os_cursor_px() -> (i32, i32) {
    use windows_sys::Win32::Foundation::POINT;
    use windows_sys::Win32::UI::WindowsAndMessaging::GetCursorPos;
    let mut pt = POINT { x: 0, y: 0 };
    unsafe {
        GetCursorPos(&mut pt);
    }
    (pt.x, pt.y)
}

#[cfg(not(windows))]
fn os_cursor_px() -> (i32, i32) {
    (-1, -1)
}

/// Largest (w, h) of the requested size that fits the primary screen,
/// expressed in logical points at `ppp` (GetSystemMetrics reports physical
/// pixels; the viewport commands take logical points). Used by `--selftest`
/// so screenshot runs show the whole window even on small CI displays.
#[cfg(windows)]
fn fit_to_primary_screen(w: f32, h: f32, ppp: f32) -> (f32, f32) {
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        GetSystemMetrics, SM_CXSCREEN, SM_CYSCREEN,
    };
    let sw = unsafe { GetSystemMetrics(SM_CXSCREEN) }.max(640) as f32 / ppp;
    let sh = unsafe { GetSystemMetrics(SM_CYSCREEN) }.max(480) as f32 / ppp;
    (w.min(sw - 60.0), h.min(sh - 180.0))
}

#[cfg(not(windows))]
fn fit_to_primary_screen(w: f32, h: f32, _ppp: f32) -> (f32, f32) {
    (w, h)
}

/// Startup flags (currently: --share <folder> from the installer's Explorer
/// context menu, which pins the folder and starts hosting right away).
#[derive(Default)]
pub struct LaunchOptions {
    pub share_folder: Option<String>,
    /// `--selftest <seconds> [diag.json]`: run the UI for a bounded time,
    /// sampling geometry/input diagnostics for screenshot verification.
    pub selftest: Option<(Duration, Option<std::path::PathBuf>)>,
    /// `--fake-phone [pin]`: start the in-process Android stand-in and pair
    /// with it automatically (CI screenshots, phone-free development).
    pub fake_phone: Option<String>,
    /// `--fake-camera`: open the Live Camera viewer once the fake pairing
    /// completes.
    pub fake_camera: bool,
    /// `--ppp <factor>`: simulate a display scale factor for layout checks.
    pub forced_ppp: Option<f32>,
    /// `--record-at <secs>`: toggle camera recording at that selftest second.
    pub record_at: Option<f64>,
    /// `--switch-at <secs>`: switch the camera at that selftest second.
    pub switch_at: Option<f64>,
}

pub struct AirSliceApp {
    shared: Arc<Mutex<AppShared>>,
    ctx: egui::Context,
    /// Headless verification harness: periodic geometry/input diagnostics and
    /// a timed exit, driven by `--selftest` from CI screenshot runs.
    selftest: Option<SelftestHarness>,
    /// `--fake-phone` server handle; dropping it stops the fake servers.
    fake_phone: Option<crate::fake_phone::FakePhone>,
    /// Connect to the fake phone on the first logic frame.
    pending_auto_connect: bool,
    player: Option<MpvPlayer>,
    volume: f32,
    discovery: DiscoveryHandle,
    last_probe: Instant,
    // Persistence-backed app state.
    settings: Settings,
    resume: ResumeStore,
    host: Option<HostEngine>,
    thumbs: ThumbCache,
    // View state.
    nav: NavTab,
    rail_collapsed: bool,
    filter: usize, // 0 all / 1 videos / 2 photos / 3 audio
    sort_mode: usize, // 0 name / 1 modified / 2 size
    sort_asc: bool,
    selection: HashSet<String>,
    // Resume toast ("Resumed at 24:18 • Start Over").
    resume_toast: Option<(String, String, Instant)>, // (message, host|path, at)
    // Dock pill ("dynamic island").
    docked: bool,
    dock_saved: Option<(egui::Pos2, egui::Vec2, f32)>,
    // Host folder text entry (drag-drop is the primary picker).
    host_path_input: String,
    // Settings port field edit buffer.
    port_input: String,
    last_resume_write: Instant,
    // Live Camera viewer (Some while the viewer is open; owns its client).
    camera: Option<CameraView>,
}

impl AirSliceApp {
    pub fn new(cc: &eframe::CreationContext<'_>, launch: LaunchOptions) -> Self {
        configure_theme(&cc.egui_ctx);
        // The native frame must match the in-app dark surfaces on both theme
        // settings; otherwise a light-mode Windows caption sits above a black
        // canvas.
        cc.egui_ctx
            .send_viewport_cmd(egui::ViewportCommand::SetTheme(egui::SystemTheme::Dark));
        if let Some(ppp) = launch.forced_ppp {
            cc.egui_ctx.set_pixels_per_point(ppp.max(0.5));
        }
        let mut fake_phone = None;
        let mut pending_auto_connect = false;
        let mut prefilled = (String::new(), String::new());
        if let Some(pin) = launch.fake_phone.clone() {
            let phone = crate::fake_phone::FakePhone::start(pin.clone());
            prefilled = (phone.base_url.clone(), pin);
            fake_phone = Some(phone);
            pending_auto_connect = true;
        }
        let settings = Settings::load();
        let volume = settings.volume.clamp(0.0, 1.0);
        let mut app = Self {
            shared: Arc::new(Mutex::new(AppShared::new())),
            ctx: cc.egui_ctx.clone(),
            selftest: launch.selftest.map(|(duration, diag_path)| SelftestHarness {
                started: Instant::now(),
                duration,
                diag_path,
                last_sample: Instant::now(),
                size_applied: false,
                last_os_cursor: None,
                record_at: launch.record_at,
                record_done: false,
                switch_at: launch.switch_at,
                switch_done: false,
            }),
            fake_phone,
            player: None,
            volume,
            discovery: DiscoveryHandle::start(),
            last_probe: Instant::now() - Duration::from_secs(10),
            settings,
            resume: ResumeStore::load(),
            host: None,
            thumbs: ThumbCache::new(),
            nav: NavTab::Stream,
            rail_collapsed: false,
            filter: 0,
            sort_mode: 0,
            sort_asc: true,
            selection: HashSet::new(),
            resume_toast: None,
            docked: false,
            dock_saved: None,
            host_path_input: String::new(),
            port_input: String::new(),
            last_resume_write: Instant::now(),
            pending_auto_connect,
            camera: None,
        };
        if launch.fake_phone.is_some() {
            // Prefill the pairing form against the in-process fake phone.
            if let Ok(mut state) = app.shared.lock() {
                state.host_input = prefilled.0.clone();
                state.pin_input = prefilled.1.clone();
                state.open_camera_after_connect = launch.fake_camera;
            }
        }
        app.port_input = app.settings.host_port.to_string();
        // Explorer "Send with AirSlice": pin the folder and host immediately.
        if let Some(folder) = launch.share_folder {
            if !app.settings.host_folders.contains(&folder) {
                app.settings.host_folders.push(folder);
            }
            app.settings.host_auto_start = true;
            app.nav = NavTab::Host;
            let _ = app.start_host();
        } else if app.settings.host_auto_start && !app.settings.host_folders.is_empty() {
            let _ = app.start_host();
        }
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

    /// Opens the Live Camera viewer for the currently paired host. The viewer
    /// owns its own client threads; mpv playback stops because the camera
    /// takes over as the active viewing surface.
    fn open_camera_viewer(&mut self) {
        if let Some(player) = self.player.as_mut() {
            player.stop();
        }
        self.player = None;
        let pair = self.shared.lock().ok().and_then(|state| {
            state
                .client
                .as_ref()
                .map(|client| (client.base_url.clone(), client.session_cookie()))
        });
        if let Some((base_url, cookie)) = pair {
            self.camera = Some(CameraView::new(&base_url, cookie.as_deref(), self.ctx.clone()));
        }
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
                        // A camera-pairing attempt that failed must not fire
                        // the viewer on some later, unrelated connect.
                        state.open_camera_after_connect = false;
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

    /// Pairs with the phone (PIN as typed) and opens the Live Camera viewer
    /// the moment pairing succeeds.
    fn use_phone_camera(&mut self, phone: &DiscoveredPhone) {
        if let Ok(mut state) = self.shared.lock() {
            state.host_input = phone.endpoint();
            state.open_camera_after_connect = true;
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

    /// Opens a media item: videos stream through bundled mpv (with resume),
    /// everything else opens in the OS default handler.
    fn open_or_play(&mut self, item: &FileItem) {
        if item.is_directory {
            self.selection.clear();
            self.load_folder(Some(item.path.clone()));
            return;
        }
        let (client, hwdec) = {
            let state = self.shared.lock().unwrap();
            (
                state.client.clone(),
                self.settings.hardware_decode,
            )
        };
        let Some(client) = client else { return };
        if item.is_media_video {
            if let Some(player) = self.player.as_mut() {
                player.stop();
            }
            let url = client.media_url(&item.path, true);
            let saved = self.resume.get(&client.base_url, &item.path).cloned();
            let start_sec = saved
                .filter(|entry| entry.position_sec >= 5.0)
                .map(|entry| entry.position_sec);
            let mpv_path = resolve_mpv_exe();
            match MpvPlayer::launch(&mpv_path, &url, &item.name, start_sec, hwdec) {
                Ok(player) => {
                    self.player = Some(player);
                    if let Ok(mut state) = self.shared.lock() {
                        state.now_playing = Some(NowPlaying {
                            title: item.name.clone(),
                            path: item.path.clone(),
                            base_url: client.base_url.clone(),
                        });
                    }
                    if let Some(position) = start_sec {
                        let message =
                            format!("Resumed at {} • Start Over", ResumeStore::fmt_clock(position));
                        self.resume_toast = Some((
                            message,
                            ResumeStore::key(&client.base_url, &item.path),
                            Instant::now(),
                        ));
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

    /// Continue Watching pill: replay the globally last item at its timestamp.
    fn resume_last_played(&mut self) {
        let Some((key, entry)) = self.resume.last_played() else {
            return;
        };
        let (host, path) = ResumeStore::split_key(&key);
        if entry.position_sec < 5.0 {
            return;
        }
        let hwdec = self.settings.hardware_decode;
        let url = format!(
            "{}/api/stream?path={}",
            host.trim_end_matches('/'),
            crate::api::escape_url_component(&path)
        );
        if let Some(player) = self.player.as_mut() {
            player.stop();
        }
        let mpv_path = resolve_mpv_exe();
        match MpvPlayer::launch(&mpv_path, &url, &entry.title, Some(entry.position_sec), hwdec) {
            Ok(player) => {
                self.player = Some(player);
                if let Ok(mut state) = self.shared.lock() {
                    state.now_playing = Some(NowPlaying {
                        title: entry.title.clone(),
                        path: path.clone(),
                        base_url: host.clone(),
                    });
                }
                let message = format!(
                    "Resumed at {} • Start Over",
                    ResumeStore::fmt_clock(entry.position_sec)
                );
                self.resume_toast = Some((message, key, Instant::now()));
            }
            Err(err) => self.set_status(format!("Playback failed: {err}")),
        }
    }

    /// "Start Over" from the resume toast: relaunch from 00:00 and drop the
    /// saved pointer.
    fn start_over(&mut self, key: String) {
        let (host, path) = ResumeStore::split_key(&key);
        let hwdec = self.settings.hardware_decode;
        let url = format!(
            "{}/api/stream?path={}",
            host.trim_end_matches('/'),
            crate::api::escape_url_component(&path)
        );
        if let Some(player) = self.player.as_mut() {
            player.stop();
        }
        let title = self
            .resume
            .get(&host, &path)
            .map(|entry| entry.title.clone())
            .unwrap_or_else(|| "AirSlice".to_string());
        let mpv_path = resolve_mpv_exe();
        match MpvPlayer::launch(&mpv_path, &url, &title, None, hwdec) {
            Ok(player) => {
                self.player = Some(player);
                if let Ok(mut state) = self.shared.lock() {
                    state.now_playing = Some(NowPlaying {
                        title,
                        path: path.clone(),
                        base_url: host.clone(),
                    });
                }
            }
            Err(err) => self.set_status(format!("Playback failed: {err}")),
        }
        self.resume.clear(&host, &path);
    }

    fn sync_player(&mut self) {
        let finished = self
            .player
            .as_mut()
            .map(|p| p.status().finished || !p.is_running())
            .unwrap_or(false);
        if self.player.is_some() {
            // Throttled position writes power the hairlines + Continue Watching.
            if self.last_resume_write.elapsed() >= Duration::from_secs(5) {
                self.last_resume_write = Instant::now();
                let (status, playing_info) = {
                    let status = self.player.as_ref().map(|p| p.status()).unwrap_or_default();
                    let info = self
                        .shared
                        .lock()
                        .ok()
                        .and_then(|s| s.now_playing.as_ref().map(|np| (np.title.clone(), np.path.clone(), np.base_url.clone())));
                    (status, info)
                };
                if let Some((title, path, base_url)) = playing_info {
                    if !finished && status.time_pos > 1.0 {
                        self.resume
                            .record(&base_url, &path, &title, status.time_pos, status.duration);
                    }
                }
            }
        }
        if finished {
            // Save the final state first: near-end plays count as watched,
            // abandoned plays keep their timestamp for next time.
            let (status, playing_info) = {
                let status = self.player.as_ref().map(|p| p.status()).unwrap_or_default();
                let info = self
                    .shared
                    .lock()
                    .ok()
                    .and_then(|s| s.now_playing.as_ref().map(|np| (np.title.clone(), np.path.clone(), np.base_url.clone())));
                (status, info)
            };
            if let Some((title, path, base_url)) = playing_info {
                let watched_to_end =
                    status.duration > 0.0 && status.time_pos >= status.duration - 15.0;
                if watched_to_end {
                    self.resume.clear(&base_url, &path);
                } else if status.time_pos > 1.0 {
                    self.resume
                        .record(&base_url, &path, &title, status.time_pos, status.duration);
                }
            }
            if let Some(player) = self.player.as_mut() {
                player.stop();
            }
            self.player = None;
            if let Ok(mut state) = self.shared.lock() {
                state.now_playing = None;
            }
        }
    }

    // ---- Host engine ("Share from This PC") ----

    fn start_host(&mut self) -> Result<(), String> {
        if self.settings.host_folders.is_empty() {
            self.nav = NavTab::Host;
            return Err("Pin at least one folder before hosting from This PC.".to_string());
        }
        if self.host.is_some() {
            return Ok(());
        }
        let config = HostConfig {
            folders: self.settings.host_folders.clone(),
            port: self.settings.host_port,
            public: self.settings.host_public,
            key: self.settings.host_key.clone(),
        };
        let (engine, port) = HostEngine::start(config)?;
        self.host = Some(engine);
        if port != self.settings.host_port {
            self.settings.host_port = port;
        }
        self.sync_announce();
        self.settings.save();
        Ok(())
    }

    fn stop_host(&mut self) {
        if let Some(engine) = self.host.take() {
            engine.stop();
        }
        self.discovery.set_host_announce("", None, false);
        self.settings.save();
        self.set_status("Hosting stopped — nothing is shared from this PC");
    }

    /// Discovery mirrors visibility: public broadcasts, private is silent.
    fn sync_announce(&mut self) {
        if let (true, Some(engine)) = (self.settings.host_public, self.host.as_ref()) {
            let port = engine.port();
            // host_public == false means the PC demands its share key, so the
            // announce carries pin:true and phone guests show the lock icon.
            self.discovery.set_host_announce("", Some(port), !self.settings.host_public);
        } else {
            self.discovery.set_host_announce("", None, false);
        }
    }

    fn toggle_visibility(&mut self) {
        self.settings.host_public = !self.settings.host_public;
        if self.settings.host_public {
            if self.settings.host_key.is_empty() {
                self.settings.host_key = Settings::generate_key();
            }
        }
        // Auth gating lives in the engine config; restart so it applies.
        if self.host.is_some() {
            if let Some(engine) = self.host.take() {
                engine.stop();
            }
            let folders = self.settings.host_folders.clone();
            if !folders.is_empty() {
                let config = HostConfig {
                    folders,
                    port: self.settings.host_port,
                    public: self.settings.host_public,
                    key: self.settings.host_key.clone(),
                };
                match HostEngine::start(config) {
                    Ok((engine, port)) => {
                        self.host = Some(engine);
                        if port != self.settings.host_port {
                            self.settings.host_port = port;
                        }
                    }
                    Err(err) => self.set_status(format!("Could not restart host: {err}")),
                }
            }
        }
        self.sync_announce();
        self.settings.save();
    }

    fn add_host_folder(&mut self, path: String) {
        let path = path.trim().trim_end_matches(['/', '\\']).to_string();
        if path.is_empty() {
            return;
        }
        if self.settings.host_folders.contains(&path) {
            self.set_status("That folder is already in the shared list");
            return;
        }
        if !std::path::Path::new(&path).is_dir() {
            self.set_status(format!("Not a folder: {path}"));
            return;
        }
        self.settings.host_folders.push(path);
        self.host_path_input.clear();
        // Restart so the new root takes effect immediately.
        if self.host.is_some() {
            if let Some(engine) = self.host.take() {
                engine.stop();
            }
            let _ = self.start_host();
        }
        self.settings.save();
        self.set_status("Folder pinned to the share");
    }

    fn remove_host_folder(&mut self, index: usize) {
        if index < self.settings.host_folders.len() {
            let removed = self.settings.host_folders.remove(index);
            if self.host.is_some() {
                if let Some(engine) = self.host.take() {
                    engine.stop();
                }
                let _ = self.start_host();
            }
            self.settings.save();
            self.set_status(format!("Removed {}", removed));
        }
    }

    fn save_settings(&mut self) {
        self.settings.volume = self.volume;
        self.settings.save();
    }

    // ---- Dock pill ("dynamic island", top or right edge) ----

    fn dock(&mut self) {
        if self.docked {
            return;
        }
        let (outer_rect, native_ppp) = self
            .ctx
            .input(|i| (i.viewport().outer_rect, i.viewport().native_pixels_per_point));
        let Some(rect) = outer_rect else {
            // No window metrics (rare) — fall back to the OS minimize.
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::Minimized(true));
            return;
        };
        let ppp = native_ppp.unwrap_or_else(|| self.ctx.pixels_per_point());
        let size = rect.size();
        // Save the scale the physical values were read with, so the undock
        // roundtrip stays exact even if the monitor or zoom changes while
        // docked (undock previously divided by the egui scale factor, which
        // can differ from the native one and misplace the restored window).
        let saved = (rect.min, size, ppp);
        let (pill_pos, pill_size) = dock_pill_placement(ppp, self.settings.dock_top());
        self.dock_saved = Some(saved);
        self.docked = true;
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::Resizable(false));
        // ViewportCommand::InnerSize/OuterPosition take logical points; the
        // pill geometry comes from GetSystemMetrics (physical pixels), so it
        // must be divided by the native scale or the pill lands past the
        // screen edge on every monitor above 100%.
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::InnerSize(pill_size / ppp));
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::OuterPosition(pill_pos / ppp));
        self.ctx
            .send_viewport_cmd(egui::ViewportCommand::Minimized(false));
        self.ctx.send_viewport_cmd(egui::ViewportCommand::Focus);
    }

    fn undock(&mut self) {
        if !self.docked {
            return;
        }
        if let Some((pos, size, ppp)) = self.dock_saved.take() {
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::Resizable(true));
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::OuterPosition(pos / ppp));
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::InnerSize(size / ppp));
        } else {
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::Resizable(true));
            self.ctx
                .send_viewport_cmd(egui::ViewportCommand::InnerSize(egui::vec2(1120.0, 740.0)));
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
        let pill = egui::vec2(46.0, 300.0);
        let pos = egui::pos2(screen_w - pill.x - 6.0, (screen_h - pill.y) / 2.0);
        (pos / ppp, pill / ppp)
    }
}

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

impl eframe::App for AirSliceApp {
    fn logic(&mut self, ctx: &egui::Context, _frame: &mut eframe::Frame) {
        if std::mem::take(&mut self.pending_auto_connect) {
            self.connect_clicked();
        }
        let diag_state = {
            let camera = self.camera.as_ref().map(|v| {
                let frame_info = v
                    .client
                    .latest_frame()
                    .map(|f| (f.width, f.height, f.rgb[0..3.min(f.rgb.len())].to_vec()));
                let (rec_req, rec_open) = v.client.record_state();
                (
                    format!("{:?}", v.client.phase()),
                    v.client.last_error(),
                    frame_info,
                    v.client.stats().frames_decoded,
                    v.client.camera_facing(),
                    rec_req,
                    rec_open,
                )
            });
            self.shared.lock().ok().map(|s| {
                (
                    match s.screen {
                        Screen::Connect => "Connect",
                        Screen::Browse => "Browse",
                    }
                    .to_string(),
                    s.open_camera_after_connect,
                    self.camera.is_some(),
                    camera,
                )
            })
        };
        if let Some(harness) = self.selftest.as_mut() {
            // Scripted actions fire on the UI thread at exact selftest
            // seconds — no OS input injection required in CI.
            if let Some(at) = harness.record_at {
                if !harness.record_done && harness.started.elapsed().as_secs_f64() >= at {
                    harness.record_done = true;
                    if self.camera.is_some() {
                        self.camera.as_ref().unwrap().client.toggle_recording();
                    }
                }
            }
            if let Some(at) = harness.switch_at {
                if !harness.switch_done && harness.started.elapsed().as_secs_f64() >= at {
                    harness.switch_done = true;
                    if self.camera.is_some() {
                        self.camera.as_ref().unwrap().client.switch_camera();
                    }
                }
            }
            if !harness.size_applied {
                harness.size_applied = true;
                let (w, h) = fit_to_primary_screen(1120.0, 740.0, ctx.pixels_per_point());
                ctx.send_viewport_cmd(egui::ViewportCommand::InnerSize(egui::Vec2::new(w, h)));
                ctx.send_viewport_cmd(egui::ViewportCommand::OuterPosition(
                    Pos2::new(20.0, 30.0),
                ));
            }
            harness.sample(ctx, diag_state);
            if harness.expired() {
                ctx.send_viewport_cmd(egui::ViewportCommand::Close);
                ctx.request_repaint();
            }
        }
        self.sync_player();

        let screen = self
            .shared
            .lock()
            .map(|s| s.screen)
            .unwrap_or(Screen::Connect);

        // Discovery only matters before pairing; keep the probe alive and the
        // roster fresh while the connect screen is visible.
        if screen == Screen::Connect && !self.docked {
            if self.last_probe.elapsed() >= Duration::from_secs(2) {
                self.last_probe = Instant::now();
                self.discovery.send_probe();
            }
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
            .unwrap_or(false)
            || self
                .resume_toast
                .as_ref()
                .map(|(_, _, at)| at.elapsed() < Duration::from_secs(5))
                .unwrap_or(false);
        if toast_live {
            ctx.request_repaint_after(Duration::from_millis(400));
        }
        if self.host.as_ref().map(|h| h.is_running()).unwrap_or(false) {
            ctx.request_repaint_after(Duration::from_secs(1));
        }
        if self.thumbs.inflight_count() > 0 {
            ctx.request_repaint_after(Duration::from_millis(250));
        }
    }

    fn ui(&mut self, ui: &mut egui::Ui, _frame: &mut eframe::Frame) {
        let ctx = ui.ctx().clone();

        let screen = self
            .shared
            .lock()
            .map(|s| s.screen)
            .unwrap_or(Screen::Connect);

        if self.docked {
            self.ui_dock_pill(ui);
            ctx.request_repaint_after(Duration::from_millis(500));
            return;
        }

        // Live Camera viewer: full-takeover surface, no chrome, no rail.
        if let Some(view) = self.camera.as_mut() {
            let leave = view.show(ui);
            if leave {
                if view.fullscreen {
                    ctx.send_viewport_cmd(egui::ViewportCommand::Fullscreen(false));
                }
                self.camera = None;
            }
            return;
        }

        // Pairing just completed with the camera flow armed.
        let wants_camera = self
            .shared
            .lock()
            .map(|mut s| {
                if s.open_camera_after_connect && s.screen == Screen::Browse {
                    s.open_camera_after_connect = false;
                    true
                } else {
                    false
                }
            })
            .unwrap_or(false);
        if wants_camera {
            self.open_camera_viewer();
            return;
        }

        self.ui_title_bar(ui);
        match screen {
            Screen::Connect => self.ui_connect(ui),
            Screen::Browse => {
                self.ui_rail(ui);
                match self.nav {
                    NavTab::Stream | NavTab::Relay => self.ui_media_view(ui),
                    NavTab::Host => self.ui_host(ui),
                    NavTab::Settings => self.ui_settings(ui),
                }
            }
        }
        self.ui_toast(ui);
        if self.selftest.is_some() {
            self.paint_selftest_ruler(ui);
        }
    }
}

impl AirSliceApp {
    /// Visual input-alignment proof for `--selftest` runs: a crosshair drawn
    /// at egui's pointer position plus edge ticks every 50 logical px. On a
    /// correct build the OS cursor arrow sits exactly on the crosshair in a
    /// screenshot; an offset between them is measurable directly.
    fn paint_selftest_ruler(&mut self, ui: &mut egui::Ui) {
        let ctx = ui.ctx().clone();
        let screen = ctx.input(|i| i.raw.screen_rect.unwrap_or(egui::Rect::NOTHING));
        let pointer = ctx.input(|i| i.pointer.latest_pos());
        let painter = ui.painter().clone();
        for y in (0..=screen.height() as i32).step_by(50) {
            let major = y % 100 == 0;
            painter.line_segment(
                [
                    Pos2::new(screen.left() + if major { 0.0 } else { 4.0 }, y as f32),
                    Pos2::new(screen.left() + if major { 18.0 } else { 10.0 }, y as f32),
                ],
                egui::Stroke::new(1.0, egui::Color32::from_rgb(0, 200, 80)),
            );
            if major {
                painter.text(
                    Pos2::new(screen.left() + 22.0, y as f32),
                    egui::Align2::LEFT_CENTER,
                    y.to_string(),
                    egui::FontId::monospace(10.0),
                    egui::Color32::from_rgb(0, 200, 80),
                );
            }
        }
        for x in (0..=screen.width() as i32).step_by(50) {
            let major = x % 100 == 0;
            painter.line_segment(
                [
                    Pos2::new(x as f32, screen.top() + if major { 0.0 } else { 4.0 }),
                    Pos2::new(x as f32, screen.top() + if major { 18.0 } else { 10.0 }),
                ],
                egui::Stroke::new(1.0, egui::Color32::from_rgb(0, 200, 80)),
            );
        }
        if let Some(p) = pointer {
            painter.line_segment(
                [Pos2::new(p.x - 14.0, p.y), Pos2::new(p.x + 14.0, p.y)],
                egui::Stroke::new(1.5, egui::Color32::from_rgb(255, 80, 40)),
            );
            painter.line_segment(
                [Pos2::new(p.x, p.y - 14.0), Pos2::new(p.x, p.y + 14.0)],
                egui::Stroke::new(1.5, egui::Color32::from_rgb(255, 80, 40)),
            );
            painter.text(
                Pos2::new(p.x + 16.0, p.y - 16.0),
                egui::Align2::LEFT_BOTTOM,
                format!("egui pointer {:.0},{:.0}", p.x, p.y),
                egui::FontId::monospace(10.0),
                egui::Color32::from_rgb(255, 80, 40),
            );
        }
        let _ = &screen;
    }
}

impl Drop for AirSliceApp {
    fn drop(&mut self) {
        if let Some(player) = self.player.as_mut() {
            player.stop();
        }
        self.save_settings();
        if let Some(engine) = self.host.take() {
            engine.stop();
        }
    }
}

// ---------------------------------------------------------------------------
// Docked pill ("dynamic island" — top island or right edge per Settings)
// ---------------------------------------------------------------------------

impl AirSliceApp {
    fn ui_dock_pill(&mut self, ui: &mut egui::Ui) {
        let _ctx = ui.ctx();
        let vertical = !self.settings.dock_top();
        let status = self.player.as_ref().map(|p| p.status()).unwrap_or_default();
        let title = self
            .shared
            .lock()
            .ok()
            .and_then(|s| s.now_playing.as_ref().map(|np| np.title.clone()));
        let hosting = self.host.as_ref().map(|h| h.is_running()).unwrap_or(false);

        let panel = egui::CentralPanel::default().frame(
            egui::Frame::default()
                .fill(egui::Color32::from_rgb(2, 2, 3))
                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE_STRONG))
                .corner_radius(egui::CornerRadius::same((999.0) as u8))
                .inner_margin(egui::Margin::same(6)),
        );
        panel.show(ui, |ui| {
            let response = ui.allocate_response(ui.available_size(), egui::Sense::click());
            let mut restore = false;
            let mut retop = false;
            let mut reright = false;
            response.context_menu(|ui| {
                if ui.button("Restore window").clicked() {
                    restore = true;
                }
                if ui.button("Dock on Top island").clicked() {
                    retop = true;
                }
                if ui.button("Dock on Right edge").clicked() {
                    reright = true;
                }
            });
            if response.clicked() {
                restore = true;
            }
            if response.hovered() {
                ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
            }
            if restore {
                self.undock();
            }
            if retop {
                self.settings.dock = "top".to_string();
                self.settings.save();
                self.undock();
                self.dock();
            }
            if reright {
                self.settings.dock = "right".to_string();
                self.settings.save();
                self.undock();
                self.dock();
            }

            let p = ui.painter();
            let rect = response.rect;
            let center = rect.center();
            if let Some(title) = &title {
                // Mini progress ring + title + clock.
                let fraction = if status.duration > 0.0 {
                    ((status.time_pos / status.duration).clamp(0.0, 1.0)) as f32
                } else {
                    0.0_f32
                };
                if vertical {
                    paint_ring(p, egui::pos2(center.x, rect.top() + 26.0), 9.0, fraction, WHITE);
                    p.text(
                        egui::pos2(center.x, rect.top() + 52.0),
                        egui::Align2::CENTER_CENTER,
                        &format!("{}", ResumeStore::fmt_clock(status.time_pos)),
                        egui::FontId::proportional(10.5),
                        TEXT_DIM,
                    );
                    p.text(
                        egui::pos2(center.x, center.y + 6.0),
                        egui::Align2::CENTER_CENTER,
                        "AirSlice",
                        egui::FontId::proportional(11.0),
                        TEXT_MAIN,
                    );
                    draw_glyph(
                        p,
                        egui::pos2(center.x, rect.bottom() - 26.0),
                        if status.paused { IconGlyph::Play } else { IconGlyph::Pause },
                        GREEN,
                    );
                } else {
                    paint_ring(p, egui::pos2(rect.left() + 20.0, center.y), 9.0, fraction, WHITE);
                    p.text(
                        egui::pos2(rect.left() + 36.0, center.y),
                        egui::Align2::LEFT_CENTER,
                        title,
                        egui::FontId::proportional(11.5),
                        TEXT_MAIN,
                    );
                    p.text(
                        egui::pos2(rect.right() - 14.0, center.y),
                        egui::Align2::RIGHT_CENTER,
                        &ResumeStore::fmt_clock(status.time_pos),
                        egui::FontId::proportional(11.0),
                        TEXT_DIM,
                    );
                }
            } else {
                if vertical {
                    p.circle_filled(
                        egui::pos2(center.x, rect.top() + 26.0),
                        4.0,
                        if hosting { GREEN } else { TEXT_FAINT },
                    );
                    p.text(
                        egui::pos2(center.x, center.y),
                        egui::Align2::CENTER_CENTER,
                        "AirSlice",
                        egui::FontId::proportional(11.0),
                        TEXT_MAIN,
                    );
                } else {
                    p.circle_filled(
                        egui::pos2(rect.left() + 18.0, center.y),
                        4.0,
                        if hosting { GREEN } else { TEXT_FAINT },
                    );
                    p.text(
                        egui::pos2(rect.left() + 30.0, center.y),
                        egui::Align2::LEFT_CENTER,
                        "AirSlice",
                        egui::FontId::proportional(11.5),
                        TEXT_MAIN,
                    );
                }
            }
        });
    }
}

// ---------------------------------------------------------------------------
// Title bar with live pills
// ---------------------------------------------------------------------------

impl AirSliceApp {
    fn ui_title_bar(&mut self, ui: &mut egui::Ui) {
        let _ctx = ui.ctx();
        let mut start_download = false;
        let mut toggle_host = false;
        let mut toggle_vis = false;
        let mut toggle_rail = false;
        let mut dock_pressed = false;
        let mut open_camera = false;
        let connected = self
            .shared
            .lock()
            .ok()
            .and_then(|s| s.server_info.as_ref().map(|info| (info.device_name.clone(), info.connection_mode.clone())));
        let hosting = self.host.as_ref().map(|h| h.is_running()).unwrap_or(false);
        let folder_count = self.settings.host_folders.len();
        let host_port = self.host.as_ref().map(|h| h.port());

        egui::Panel::top("chrome")
            .exact_size(TITLE_BAR_H)
            .frame(
                egui::Frame::default()
                    .fill(BG_MICA)
                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                    .inner_margin(egui::Margin::symmetric(10, 6)),
            )
            .show(ui, |ui| {
                ui.horizontal(|ui| {
                    // Rail collapse toggle (mirrors the prototype).
                    if icon_button(ui, IconGlyph::Rail, 28.0) {
                        toggle_rail = true;
                    }
                    brand_mark(ui, 18.0, ACCENT);
                    ui.label(
                        egui::RichText::new("AirSlice")
                            .strong()
                            .size(13.0)
                            .color(TEXT_MAIN),
                    );
                    ui.label(
                        egui::RichText::new("for Windows")
                            .size(11.0)
                            .color(TEXT_FAINT),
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
                                        .size(11.0)
                                        .strong()
                                        .color(TEXT_MAIN),
                                )
                                .fill(ACCENT.linear_multiply(0.22))
                                .stroke(egui::Stroke::new(1.0_f32, ACCENT))
                                .corner_radius(egui::CornerRadius::same((20.0) as u8))
                                .min_size(egui::vec2(0.0, 22.0)),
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
                                    .size(11.0)
                                    .color(TEXT_DIM),
                            );
                        }
                        UpdateUiState::Failed(_) => {
                            let pill = ui.add(
                                egui::Button::new(
                                    egui::RichText::new("Update failed — retry")
                                        .size(11.0)
                                        .color(TEXT_ERROR),
                                )
                                .fill(egui::Color32::TRANSPARENT)
                                .stroke(egui::Stroke::new(1.0_f32, TEXT_ERROR.gamma_multiply(0.6)))
                                .corner_radius(egui::CornerRadius::same((20.0) as u8)),
                            );
                            if pill.clicked() {
                                start_download = true;
                            }
                        }
                        _ => {}
                    }

                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        // Connection pill (who we are streaming from).
                        if let Some((device, mode)) = &connected {
                            let pill = ui.add(
                                egui::Button::new(
                                    egui::RichText::new(format!("{device} · {}", pretty_connection(mode)))
                                        .size(11.0)
                                        .strong()
                                        .color(TEXT_MAIN),
                                )
                                .fill(SURFACE_2)
                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                .corner_radius(egui::CornerRadius::same((20.0) as u8))
                                .min_size(egui::vec2(0.0, 22.0)),
                            );
                            let _ = pill;
                        }

                        // Live Camera pill: phones only (the platform field the
                        // Android app reports). Opens the full-screen viewer.
                        let android_host = self
                            .shared
                            .lock()
                            .ok()
                            .and_then(|s| s.server_info.as_ref().map(|info| info.platform == "android"))
                            .unwrap_or(false);
                        if android_host {
                            let cam_pill = ui.add(
                                egui::Button::new(
                                    egui::RichText::new("Live Camera")
                                        .size(11.0)
                                        .strong()
                                        .color(TEXT_MAIN),
                                )
                                .fill(GREEN.gamma_multiply(0.15))
                                .stroke(egui::Stroke::new(1.0_f32, GREEN.gamma_multiply(0.5)))
                                .corner_radius(egui::CornerRadius::same((20.0) as u8))
                                .min_size(egui::vec2(0.0, 22.0)),
                            );
                            if cam_pill.clicked() {
                                open_camera = true;
                            }
                            if cam_pill.hovered() {
                                ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                            }
                        }

                        // Visibility pill: Public (discoverable) / Private (hidden).
                        let (vis_label, vis_dot, vis_text) = if self.settings.host_public {
                            ("Public", GREEN, TEXT_MAIN)
                        } else {
                            ("Private", AMBER, TEXT_MAIN)
                        };
                        let vis_pill = ui.add(
                            egui::Button::new(
                                egui::RichText::new(vis_label).size(11.0).strong().color(vis_text),
                            )
                            .fill(vis_dot.gamma_multiply(0.15))
                            .stroke(egui::Stroke::new(1.0_f32, vis_dot.gamma_multiply(0.5)))
                            .corner_radius(egui::CornerRadius::same((20.0) as u8))
                            .min_size(egui::vec2(0.0, 22.0)),
                        );
                        if vis_pill.clicked() {
                            toggle_vis = true;
                        }
                        if vis_pill.hovered() {
                            ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                        }

                        // Host pill: Hosting • N folders • :port, or Host off.
                        let (host_label, _host_dot, host_text, host_fill, host_stroke) = if hosting {
                            (
                                format!("Hosting • {folder_count} {}", if folder_count == 1 { "folder" } else { "folders" }),
                                GREEN,
                                TEXT_MAIN,
                                GREEN.gamma_multiply(0.15),
                                GREEN.gamma_multiply(0.5),
                            )
                        } else {
                            ("Host off".to_string(), TEXT_FAINT, TEXT_DIM, SURFACE_2, HAIRLINE)
                        };
                        let port_suffix = host_port
                            .map(|port| format!(" • :{port}"))
                            .unwrap_or_default();
                        let host_pill = ui.add(
                            egui::Button::new(
                                egui::RichText::new(format!("{host_label}{port_suffix}"))
                                    .size(11.0)
                                    .strong()
                                    .color(host_text),
                            )
                            .fill(host_fill)
                            .stroke(egui::Stroke::new(1.0_f32, host_stroke))
                            .corner_radius(egui::CornerRadius::same((20.0) as u8))
                            .min_size(egui::vec2(0.0, 22.0)),
                        );
                        if host_pill.clicked() {
                            toggle_host = true;
                        }
                        if host_pill.hovered() {
                            ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                        }

                        // Dock-to-island toggle: the only window control kept
                        // in-app (minimize/maximize/close belong to the native
                        // frame, where their hit-testing is OS-guaranteed).
                        if icon_button(ui, IconGlyph::Up, 28.0) {
                            dock_pressed = true;
                        }
                    });
                });
            });
        if start_download {
            self.start_update_download();
        }
        if open_camera {
            self.open_camera_viewer();
        }
        if toggle_rail {
            self.rail_collapsed = !self.rail_collapsed;
        }
        if dock_pressed {
            self.dock();
        }
        if toggle_vis {
            self.toggle_visibility();
        }
        if toggle_host {
            if hosting {
                self.stop_host();
            } else if let Err(err) = self.start_host() {
                self.set_status(err);
            } else {
                let port = self.host.as_ref().map(|h| h.port()).unwrap_or_default();
                self.set_status(format!("Hosting {folder_count} folders on port {port}"));
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Connect screen
// ---------------------------------------------------------------------------

impl AirSliceApp {
    fn ui_connect(&mut self, ui: &mut egui::Ui) {
        let _ctx = ui.ctx();
        let mut connect_pressed = false;
        let mut picked_phone: Option<DiscoveredPhone> = None;
        let mut camera_phone: Option<DiscoveredPhone> = None;
        egui::CentralPanel::default()
            .frame(egui::Frame::default().fill(BG_CANVAS))
            .show(ui, |ui| {
                let phones = self.discovered_phones();
                let mut connecting = false;
                let mut error: Option<String> = None;

                // Guest pairing-modal proportions: one ~420px card, centered
                // in the window — not a full-width panel hugging the top.
                egui::ScrollArea::vertical()
                    .auto_shrink([false, true])
                    .show(ui, |ui| {
                        let peer_space = if phones.is_empty() {
                            0.0
                        } else {
                            44.0 + phones.len() as f32 * 40.0
                        };
                        let est_card_h = 396.0 + peer_space;
                        let top_gap = ((ui.available_height() - est_card_h) * 0.5).max(32.0);
                        ui.add_space(top_gap);

                        let col_w = 420.0_f32
                            .min((ui.available_width() - 32.0).max(300.0));
                        ui.vertical_centered(|ui| {
                            egui::Frame::default()
                                .fill(SURFACE_1)
                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                .corner_radius(egui::CornerRadius::same((28.0) as u8))
                                .inner_margin(egui::Margin::same(24))
                                .outer_margin(egui::Margin::symmetric(((ui.available_width() - col_w).max(0.0) / 2.0) as i8, 0))
                                .show(ui, |ui| {
                                    ui.set_min_width(col_w - 48.0);

                                    // Emblem + title block (Guest modal header).
                                    ui.add_space(4.0);
                                    brand_mark(ui, 48.0, ACCENT);
                                    ui.add_space(14.0);
                                    ui.label(
                                        egui::RichText::new("AirSlice")
                                            .size(18.0)
                                            .strong()
                                            .color(TEXT_MAIN),
                                    );
                                    ui.label(
                                        egui::RichText::new(
                                            "Stream from your phone (or another PC) with every codec — HEVC, x265, DTS, 10-bit.",
                                        )
                                        .size(13.0)
                                        .color(TEXT_DIM),
                                    );
                                    ui.add_space(16.0);

                                    if let Ok(mut state) = self.shared.lock() {
                                        connecting = state.connecting;
                                        error = state.connect_error.clone();
                                        ui.vertical_centered(|ui| {
                                            ui.set_min_width(col_w - 48.0);
                                            ui.label(
                                                egui::RichText::new("PHONE / PC ADDRESS")
                                                    .size(10.5)
                                                    .color(TEXT_FAINT),
                                            );
                                            ui.add_space(4.0);
                                            // Full-width surface input, Guest
                                            // search-field treatment.
                                            egui::Frame::default()
                                                .fill(SURFACE_2)
                                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                .corner_radius(egui::CornerRadius::same((12.0) as u8))
                                                .inner_margin(egui::Margin::symmetric(12, 8))
                                                .show(ui, |ui| {
                                                    ui.add_sized(
                                                        [ui.available_width(), 22.0],
                                                        egui::TextEdit::singleline(&mut state.host_input)
                                                            .hint_text("192.168.43.1:8080")
                                                            .frame(egui::Frame::NONE),
                                                    );
                                                });
                                            ui.add_space(12.0);
                                            ui.label(
                                                egui::RichText::new("PAIRING PIN")
                                                    .size(10.5)
                                                    .color(TEXT_FAINT),
                                            );
                                            ui.add_space(4.0);
                                            // Centered compact PIN field, like
                                            // the Guest modal's 150px mono field.
                                            egui::Frame::default()
                                                .fill(SURFACE_DEEP)
                                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                .corner_radius(egui::CornerRadius::same((16.0) as u8))
                                                .inner_margin(egui::Margin::symmetric(14, 10))
                                                .show(ui, |ui| {
                                                    ui.add_sized(
                                                        [150.0, 24.0],
                                                        egui::TextEdit::singleline(&mut state.pin_input)
                                                            .hint_text("••••")
                                                            .password(true)
                                                            .font(egui::TextStyle::Monospace)
                                                            .frame(egui::Frame::NONE),
                                                    );
                                                });
                                        });
                                        ui.add_space(16.0);
                                        connect_pressed = primary_accent_button(
                                            ui,
                                            if connecting { "Connecting…" } else { "Connect" },
                                            44.0,
                                        );
                                    }
                                    if let Some(err) = error {
                                        ui.add_space(10.0);
                                        ui.label(
                                            egui::RichText::new(err)
                                                .color(TEXT_ERROR)
                                                .size(12.0),
                                        );
                                    } else {
                                        ui.add_space(28.0);
                                    }

                                    // Nearby peers found by the LocalSend-style
                                    // listener — phones and other AirSlice PCs
                                    // announce the same way.
                                    if !phones.is_empty() {
                                        ui.add_space(2.0);
                                        ui.label(
                                            egui::RichText::new("NEARBY PEERS")
                                                .size(10.0)
                                                .color(TEXT_FAINT),
                                        );
                                        ui.add_space(6.0);
                                        for phone in phones {
                                            let is_pc = phone.platform.eq_ignore_ascii_case("windows")
                                                || phone.platform.eq_ignore_ascii_case("pc_host");
                                            // Register the row's click target BEFORE its
                                            // children: egui hands overlaps to the last
                                            // registered widget, so the "Live Camera" pill
                                            // inside keeps its own clicks instead of being
                                            // swallowed by the row.
                                            let row = ui.interact(
                                                egui::Rect::from_min_size(
                                                    ui.cursor().min,
                                                    egui::vec2(ui.available_width(), 34.0),
                                                ),
                                                egui::Id::new("peer-row").with(&phone.name),
                                                egui::Sense::click(),
                                            );
                                            ui.horizontal(|ui| {
                                                let (dot, _) = ui.allocate_exact_size(egui::vec2(9.0, 9.0), egui::Sense::hover());
                                                ui.painter()
                                                    .circle_filled(dot.center(), 3.5, if is_pc { SKY } else { GREEN });
                                                ui.label(
                                                    egui::RichText::new(&phone.name)
                                                        .size(13.0)
                                                        .color(TEXT_MAIN)
                                                        .strong(),
                                                );
                                                if is_pc {
                                                    ui.label(
                                                        egui::RichText::new("PC")
                                                            .size(10.0)
                                                            .strong()
                                                            .color(SKY),
                                                    );
                                                }
                                                ui.label(
                                                    egui::RichText::new(phone.endpoint())
                                                        .size(11.5)
                                                        .color(TEXT_DIM),
                                                );
                                                if phone.camera_active && !is_pc {
                                                    // The phone has Live Camera armed:
                                                    // pair straight into the viewer.
                                                    let cam = ui.add(
                                                        egui::Button::new(
                                                            egui::RichText::new("Live Camera")
                                                                .size(10.5)
                                                                .strong()
                                                                .color(GREEN),
                                                        )
                                                        .fill(GREEN.gamma_multiply(0.12))
                                                        .stroke(egui::Stroke::new(1.0_f32, GREEN.gamma_multiply(0.5)))
                                                        .corner_radius(egui::CornerRadius::same((16.0) as u8))
                                                        .min_size(egui::vec2(0.0, 20.0)),
                                                    );
                                                    if cam.clicked() {
                                                        camera_phone = Some(phone.clone());
                                                    }
                                                    if cam.hovered() {
                                                        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                                                    }
                                                }
                                            });
                                            if row.clicked() {
                                                picked_phone = Some(phone);
                                            }
                                            if row.hovered() {
                                                ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                                                ui.painter().rect_filled(
                                                    row.rect,
                                                    10.0,
                                                    egui::Color32::from_rgba_unmultiplied(255, 255, 255, 9),
                                                );
                                            }
                                        }
                                        ui.add_space(6.0);
                                        ui.label(
                                            egui::RichText::new("Tap a peer to pair instantly.")
                                                .size(11.0)
                                                .color(TEXT_FAINT),
                                        );
                                    } else {
                                        ui.add_space(4.0);
                                        ui.label(
                                            egui::RichText::new(
                                                "Start the server in the AirSlice phone app (or enable Share from This PC on another machine), then connect.",
                                            )
                                            .size(11.5)
                                            .color(TEXT_FAINT),
                                        );
                                    }
                                });
                        });
                    });
            });
        if connect_pressed {
            self.connect_clicked();
        }
        if let Some(phone) = picked_phone {
            self.use_discovered_phone(&phone);
        }
        if let Some(phone) = camera_phone {
            self.use_phone_camera(&phone);
        }
    }
}

// ---------------------------------------------------------------------------
// Nav rail
// ---------------------------------------------------------------------------

impl AirSliceApp {
    fn ui_rail(&mut self, ui: &mut egui::Ui) {
        let _ctx = ui.ctx();
        let width = if self.rail_collapsed {
            RAIL_W_COLLAPSED
        } else {
            RAIL_W
        };
        let mut switch_to: Option<NavTab> = None;
        egui::Panel::left("rail")
            .resizable(false)
            .exact_size(width)
            .frame(
                egui::Frame::default()
                    .fill(BG_MICA)
                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                    .inner_margin(egui::Margin::same(8)),
            )
            .show(ui, |ui| {
                for (tab, glyph, tint, label) in [
                    (NavTab::Stream, IconGlyph::Stream, ACCENT, "Stream & Media"),
                    (NavTab::Relay, IconGlyph::Folder, SKY, "File Relay"),
                    (NavTab::Host, IconGlyph::Monitor, GREEN, "This PC (Host)"),
                ] {
                    if self.rail_item(ui, tab, glyph, tint, label) {
                        switch_to = Some(tab);
                    }
                }

                // Bottom section: phone storage card + settings.
                ui.with_layout(egui::Layout::bottom_up(egui::Align::LEFT), |ui| {
                    if self.rail_item(ui, NavTab::Settings, IconGlyph::Gear, TEXT_DIM, "Settings & Diagnostics") {
                        switch_to = Some(NavTab::Settings);
                    }
                    ui.add_space(6.0);
                    if let Ok(state) = self.shared.lock() {
                        if let Some(storage) = &state.storage {
                            if !self.rail_collapsed {
                                egui::Frame::default()
                                    .fill(SURFACE_1)
                                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                    .corner_radius(egui::CornerRadius::same((12.0) as u8))
                                    .inner_margin(egui::Margin::same(10))
                                    .show(ui, |ui| {
                                        ui.set_min_width(ui.available_width());
                                        ui.horizontal(|ui| {
                                            ui.label(
                                                egui::RichText::new("Phone storage")
                                                    .size(11.5)
                                                    .strong()
                                                    .color(TEXT_MAIN),
                                            );
                                            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                                ui.label(
                                                    egui::RichText::new(format!("{:.0}%", storage.used_percentage))
                                                        .size(11.0)
                                                        .color(TEXT_DIM),
                                                );
                                            });
                                        });
                                        let (track, _) = ui.allocate_exact_size(
                                            egui::vec2(ui.available_width(), 5.0),
                                            egui::Sense::hover(),
                                        );
                                        ui.painter().rect_filled(track, 3.0, SURFACE_3);
                                        let used = (storage.used_percentage / 100.0).clamp(0.0, 1.0) as f32;
                                        ui.painter().rect_filled(
                                            egui::Rect::from_min_size(track.min, egui::vec2(track.width() * used, 5.0)),
                                            3.0,
                                            ACCENT,
                                        );
                                        ui.label(
                                            egui::RichText::new(format!(
                                                "{} free of {}",
                                                storage.formatted_free, storage.formatted_total
                                            ))
                                            .size(10.5)
                                            .color(TEXT_DIM),
                                        );
                                    });
                            }
                        }
                    }
                });
            });
        if let Some(tab) = switch_to {
            self.nav = tab;
            self.selection.clear();
        }
    }

    fn rail_item(
        &mut self,
        ui: &mut egui::Ui,
        tab: NavTab,
        glyph: IconGlyph,
        tint: egui::Color32,
        label: &str,
    ) -> bool {
        let active = self.nav == tab;
        let width = ui.available_width();
        let (rect, response) = ui.allocate_exact_size(egui::vec2(width, 38.0), egui::Sense::click());
        let hover = response.hovered();
        if active || hover {
            ui.painter()
                .rect_filled(rect, 9.0, egui::Color32::from_rgba_unmultiplied(255, 255, 255, if active { 18 } else { 9 }));
        }
        if active {
            // Fluent pill indicator on the left edge.
            let indicator = egui::Rect::from_min_size(
                egui::pos2(rect.left() + 2.0, rect.top() + 9.0),
                egui::vec2(3.0, rect.height() - 18.0),
            );
            ui.painter().rect_filled(indicator, 2.0, ACCENT);
        }
        let color = if active { TEXT_MAIN } else { TEXT_DIM };
        draw_glyph(ui.painter(), egui::pos2(rect.left() + 22.0, rect.center().y), glyph, tint);
        if !self.rail_collapsed {
            ui.painter().text(
                egui::pos2(rect.left() + 40.0, rect.center().y),
                egui::Align2::LEFT_CENTER,
                label,
                egui::FontId::proportional(12.5),
                color,
            );
        }
        if hover {
            ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
        }
        if response.clicked() {
            return true;
        }
        false
    }
}

// ---------------------------------------------------------------------------
// Stream & Media + File Relay (shared toolbar logic)
// ---------------------------------------------------------------------------

#[derive(Clone)]
enum MediaAction {
    Open(FileItem),
    Navigate(String),
    Parent,
    Refresh,
    Search,
    ExitSearch,
    ToggleSelect(String),
    ZipFolder(String),
    ZipSelection(Vec<String>),
    DownloadOne(String),
    SaveSelection,
}

impl AirSliceApp {
    fn filtered_sorted_items(&self, state: &AppShared) -> Vec<FileItem> {
        let mut items: Vec<FileItem> = if state.search_active {
            state.search_results.clone()
        } else {
            state.items.clone()
        };
        if self.filter > 0 {
            items.retain(|item| match self.filter {
                1 => item.is_media_video,
                2 => item.is_media_image,
                3 => item.mime_type.starts_with("audio/"),
                _ => true,
            });
        }
        // Folders first, then the chosen sort.
        items.sort_by(|a, b| {
            if a.is_directory != b.is_directory {
                return if b.is_directory { std::cmp::Ordering::Greater } else { std::cmp::Ordering::Less };
            }
            let ordering = match self.sort_mode {
                // The phone formats dates consistently, so the display string
                // orders chronologically.
                1 => a.formatted_date.cmp(&b.formatted_date),
                2 => b.size_bytes.cmp(&a.size_bytes),
                _ => a.name.to_lowercase().cmp(&b.name.to_lowercase()),
            };
            if self.sort_asc { ordering } else { ordering.reverse() }
        });
        items
    }

    fn ui_media_view(&mut self, ui: &mut egui::Ui) {
        let _ctx = ui.ctx();
        let is_stream = self.nav == NavTab::Stream;
        let last_played = if is_stream { self.resume.last_played() } else { None };
        let mut actions: Vec<MediaAction> = Vec::new();
        let mut do_search = false;
        let mut exit_search = false;

        egui::CentralPanel::default()
            .frame(egui::Frame::default().fill(BG_CANVAS).inner_margin(egui::Margin::same(18)))
            .show(ui, |ui| {
                // Drag-and-drop overlay lives on the Host view; media views
                // simply ignore drops.

                // ---- Hero (Stream only) ----
                if is_stream {
                    let (endpoint, mode) = self
                        .shared
                        .lock()
                        .ok()
                        .and_then(|s| {
                            s.server_info.as_ref().map(|info| {
                                (s.client.as_ref().map(|c| c.base_url.clone()), info.connection_mode.clone())
                            })
                        })
                        .unwrap_or((None, String::new()));
                    card(ui, |ui| {
                        ui.horizontal(|ui| {
                            let (platter, _) = ui.allocate_exact_size(egui::vec2(52.0, 52.0), egui::Sense::hover());
                            ui.painter().rect_filled(platter, 14.0, ACCENT.gamma_multiply(0.16));
                            draw_glyph(ui.painter(), platter.center(), IconGlyph::Stream, SKY);
                            ui.add_space(4.0);
                            ui.vertical(|ui| {
                                ui.horizontal(|ui| {
                                    ui.label(
                                        egui::RichText::new("Direct Media Receiver")
                                            .size(17.0)
                                            .strong()
                                            .color(TEXT_MAIN),
                                    );
                                    ui.label(
                                        egui::RichText::new(match mode.as_str() {
                                            "USB_TETHERING" => "USB TETHERING · 1 HOP",
                                            "HOTSPOT_DIRECT" => "HOTSPOT TURBO",
                                            _ => "LOCAL LINK",
                                        })
                                        .size(10.0)
                                        .strong()
                                        .color(GREEN)
                                        .background_color(GREEN.gamma_multiply(0.12)),
                                    );
                                });
                                ui.label(
                                    egui::RichText::new(match &endpoint {
                                        Some(url) => format!("{url} · D3D11VA/NVDEC hardware decode ready"),
                                        None => "Connect a phone or PC to start streaming".to_string(),
                                    })
                                    .size(11.5)
                                    .color(TEXT_DIM),
                                );
                            });
                            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                if let Some((key, entry)) = &last_played {
                                    if entry.position_sec >= 5.0 {
                                        let resume_pill = ui.add(
                                            egui::Button::new(
                                                egui::RichText::new(format!(
                                                    "Resume {} at {}",
                                                    entry.title,
                                                    ResumeStore::fmt_clock(entry.position_sec)
                                                ))
                                                .size(11.5)
                                                .strong()
                                                .color(egui::Color32::from_rgb(9, 9, 11)),
                                            )
                                            .fill(WHITE)
                                            .stroke(egui::Stroke::NONE)
                                            .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                            .min_size(egui::vec2(0.0, 30.0)),
                                        );
                                        if resume_pill.clicked() {
                                            actions.push(MediaAction::Open(FileItem {
                                                name: entry.title.clone(),
                                                path: ResumeStore::split_key(key).1,
                                                is_directory: false,
                                                is_media_video: true,
                                                ..Default::default()
                                            }));
                                        }
                                        if resume_pill.hovered() {
                                            ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                                        }
                                    }
                                }
                            });
                        });
                    });
                    ui.add_space(8.0);
                }

                // ---- Section header + filter pills (Stream) / toolbar (Relay) ----
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(
                            egui::RichText::new(if is_stream { "Device media library" } else { "Remote file relay" })
                                .size(15.0)
                                .strong()
                                .color(TEXT_MAIN),
                        );
                        ui.label(
                            egui::RichText::new(if is_stream {
                                "Click any item to stream it — hairlines mark saved timestamps"
                            } else {
                                "Multi-select, sort and batch-download from the phone"
                            })
                            .size(11.5)
                            .color(TEXT_DIM),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if is_stream {
                            for (index, label) in [(0, "All media"), (1, "Videos"), (2, "Photos"), (3, "Audio")] {
                                let active = self.filter == index;
                                let fill = if active { WHITE } else { SURFACE_2 };
                                let text_color = if active {
                                    egui::Color32::from_rgb(9, 9, 11)
                                } else {
                                    TEXT_DIM
                                };
                                let pill = ui.add(
                                    egui::Button::new(
                                        egui::RichText::new(label).size(11.5).strong().color(text_color),
                                    )
                                    .fill(fill)
                                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                    .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                    .min_size(egui::vec2(0.0, 24.0)),
                                );
                                if pill.clicked() {
                                    self.filter = index;
                                }
                            }
                        } else {
                            // Sort controls (guest keys: name/modified/size).
                            match segmented(ui, &["Name", "Modified", "Size"], self.sort_mode) {
                                Some(1) => self.sort_mode = 1,
                                Some(2) => self.sort_mode = 2,
                                _ => {}
                            }
                            let dir_label = match (self.sort_mode, self.sort_asc) {
                                (1, true) => "oldest → newest",
                                (1, false) => "newest → oldest",
                                (2, true) => "small → large",
                                (2, false) => "large → small",
                                (_, true) => "A → Z",
                                _ => "Z → A",
                            };
                            if ui
                                .add(
                                    egui::Button::new(egui::RichText::new(dir_label).size(11.0).color(TEXT_DIM))
                                        .fill(SURFACE_2)
                                        .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                        .corner_radius(egui::CornerRadius::same((999.0) as u8)),
                                )
                                .clicked()
                            {
                                self.sort_asc = !self.sort_asc;
                            }
                        }
                    });
                });
                ui.add_space(8.0);

                // ---- Breadcrumb + search toolbar ----
                ui.horizontal(|ui| {
                    if let Ok(mut state) = self.shared.lock() {
                        let back_label = if state.search_active { "Results" } else { "Up" };
                        if ui
                            .add(
                                egui::Button::new(egui::RichText::new(back_label).size(11.5).color(TEXT_MAIN))
                                    .fill(SURFACE_2)
                                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                    .corner_radius(egui::CornerRadius::same((10.0) as u8))
                                    .min_size(egui::vec2(0.0, 26.0)),
                            )
                            .clicked()
                        {
                            if state.search_active {
                                exit_search = true;
                            } else if state.parent_path.is_some() {
                                actions.push(MediaAction::Parent);
                            }
                        }
                        ui.label(
                            egui::RichText::new(if state.search_active {
                                format!("Results for \"{}\"", state.search_input)
                            } else if state.breadcrumb.is_empty() {
                                "Home".to_string()
                            } else {
                                state.breadcrumb.clone()
                            })
                            .size(13.5)
                            .strong()
                            .color(TEXT_MAIN),
                        );
                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                            let search_width = (ui.available_width() - 90.0).clamp(160.0, 340.0);
                            if ui
                                .add_sized(
                                    [search_width, 26.0],
                                    egui::TextEdit::singleline(&mut state.search_input)
                                        .hint_text("Search everything under this folder… (Enter)"),
                                )
                                .lost_focus()
                                && ui.input(|i| i.key_pressed(egui::Key::Enter))
                            {
                                do_search = true;
                            }
                            if ui
                                .add(
                                    egui::Button::new(egui::RichText::new("Search").size(11.5).color(TEXT_MAIN))
                                        .fill(SURFACE_2)
                                        .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                        .corner_radius(egui::CornerRadius::same((10.0) as u8))
                                        .min_size(egui::vec2(0.0, 26.0)),
                                )
                                .clicked()
                            {
                                do_search = true;
                            }
                        });
                    }
                });
                ui.add_space(6.0);

                // ---- Status rows ----
                if let Ok(state) = self.shared.lock() {
                    if let Some(err) = &state.folder_error {
                        ui.label(
                            egui::RichText::new(format!("Couldn't load this folder: {err}"))
                                .color(TEXT_ERROR)
                                .size(12.5),
                        );
                    }
                    if state.loading_folder {
                        ui.horizontal(|ui| {
                            ui.add(egui::Spinner::new().size(14.0));
                            ui.label(egui::RichText::new("Loading…").size(12.0).color(TEXT_DIM));
                        });
                    }
                    if let Some(status) = &state.search_status {
                        ui.label(egui::RichText::new(status).size(11.5).color(TEXT_DIM));
                    }
                }

                // ---- Batch strip (Relay, when items are selected) ----
                if !is_stream && !self.selection.is_empty() {
                    let count = self.selection.len();
                    ui.add_space(4.0);
                    egui::Frame::default()
                        .fill(ACCENT.gamma_multiply(0.14))
                        .stroke(egui::Stroke::new(1.0_f32, ACCENT.gamma_multiply(0.5)))
                        .corner_radius(egui::CornerRadius::same((14.0) as u8))
                        .inner_margin(egui::Margin::symmetric(14, 8))
                        .show(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.label(
                                    egui::RichText::new(format!("{count} selected"))
                                        .size(12.5)
                                        .strong()
                                        .color(SKY),
                                );
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    if ui
                                        .add(
                                            egui::Button::new(
                                                egui::RichText::new("Download selected as ZIP")
                                                    .size(11.5)
                                                    .strong()
                                                    .color(egui::Color32::from_rgb(9, 9, 11)),
                                            )
                                            .fill(WHITE)
                                            .corner_radius(egui::CornerRadius::same((999.0) as u8)),
                                        )
                                        .clicked()
                                    {
                                        let mut paths: Vec<String> = self.selection.iter().cloned().collect();
                                        paths.sort();
                                        actions.push(MediaAction::ZipSelection(paths));
                                    }
                                    if ui
                                        .add(
                                            egui::Button::new(egui::RichText::new("Clear").size(11.5).color(TEXT_MAIN))
                                                .fill(SURFACE_2)
                                                .corner_radius(egui::CornerRadius::same((999.0) as u8)),
                                        )
                                        .clicked()
                                    {
                                        self.selection.clear();
                                    }
                                });
                            });
                        });
                }

                // ---- Content: grid (Stream) or table (Relay) ----
                let Some(items) = self
                    .shared
                    .lock()
                    .ok()
                    .map(|state| self.filtered_sorted_items(&state))
                else {
                    return;
                };
                let item_count = items.len();
                if item_count == 0 {
                    ui.vertical_centered(|ui| {
                        ui.add_space(60.0);
                        ui.label(
                            egui::RichText::new(if is_stream {
                                "No media here yet — open AirSlice on the phone and start the server."
                            } else {
                                "This folder is empty (or the scan is still running)."
                            })
                            .size(13.5)
                            .color(TEXT_DIM),
                        );
                    });
                } else if is_stream {
                    ui.add_space(4.0);
                    let width = ui.available_width();
                    // Guest grid: auto-fill columns of ~260px, 14-20px gap.
                    let min_card = 260.0_f32;
                    let gap = 14.0;
                    let cols = (((width + gap) / (min_card + gap)).floor() as usize).max(1);
                    // Columns stretch to fill the row (Guest `minmax(260px, 1fr)`).
                    let cell_w = ((width - gap * (cols - 1) as f32) / cols as f32).max(min_card - 40.0);
                    egui::ScrollArea::vertical()
                        .auto_shrink([false, false])
                        .show(ui, |ui| {
                            for chunk in items.chunks(cols) {
                                ui.horizontal(|ui| {
                                    for item in chunk {
                                        self.media_card(ui, item, cell_w, &mut actions);
                                    }
                                });
                                ui.add_space(gap);
                            }
                        });
                } else {
                    // Relay table.
                    ui.add_space(4.0);
                    let width = ui.available_width();
                    egui::ScrollArea::vertical()
                        .auto_shrink([false, false])
                        .show_rows(ui, ROW_H + 6.0, item_count, |ui, range| {
                            for index in range {
                                let item = &items[index];
                                let name_width = (width - 380.0).max(180.0);
                                let selected = self.selection.contains(&item.path);
                                // Row hitbox registered first so the inner
                                // checkbox and Save/ZIP buttons keep their
                                // own clicks (last-registered widget wins).
                                let row = ui.interact(
                                    egui::Rect::from_min_size(
                                        ui.cursor().min,
                                        egui::vec2(ui.available_width(), ROW_H + 6.0),
                                    ),
                                    egui::Id::new("relay-row").with(index),
                                    egui::Sense::click(),
                                );
                                ui.horizontal(|ui| {
                                        // Checkbox for multi-select.
                                        let (box_rect, box_response) = ui.allocate_exact_size(
                                            egui::vec2(16.0, 16.0),
                                            egui::Sense::click(),
                                        );
                                        let checked_fill = if selected { ACCENT } else { SURFACE_2 };
                                        ui.painter().rect_stroke(box_rect, 4.0, egui::Stroke::new(1.0_f32, HAIRLINE_STRONG), egui::StrokeKind::Middle);
                                        ui.painter().rect_filled(box_rect, 4.0, checked_fill.gamma_multiply(if selected { 1.0 } else { 0.0 }));
                                        if selected {
                                            draw_glyph(ui.painter(), box_rect.center(), IconGlyph::Check, WHITE);
                                        }
                                        if box_response.clicked() {
                                            actions.push(MediaAction::ToggleSelect(item.path.clone()));
                                        }
                                        let (dot, _) = ui.allocate_exact_size(egui::vec2(12.0, 12.0), egui::Sense::hover());
                                        ui.painter().rect_filled(dot, 3.0, kind_color(file_kind(item)));
                                        ui.add_sized(
                                            [name_width, ROW_H - 6.0],
                                            egui::Label::new(
                                                egui::RichText::new(item.name.clone())
                                                    .size(13.0)
                                                    .color(if item.is_directory { SKY } else { TEXT_MAIN })
                                                    .strong(),
                                            )
                                            .truncate(),
                                        );
                                        if state_search_active(self) {
                                            if let Some(dir) = &item.dir_path {
                                                ui.add_sized(
                                                    [130.0, ROW_H - 6.0],
                                                    egui::Label::new(
                                                        egui::RichText::new(dir.clone()).size(10.5).color(TEXT_DIM),
                                                    )
                                                    .truncate(),
                                                );
                                            }
                                        }
                                        ui.add_sized(
                                            [76.0, ROW_H - 6.0],
                                            egui::Label::new(
                                                egui::RichText::new(item.formatted_size.clone()).size(11.5).color(TEXT_DIM),
                                            )
                                            .truncate(),
                                        );
                                        ui.add_sized(
                                            [104.0, ROW_H - 6.0],
                                            egui::Label::new(
                                                egui::RichText::new(item.formatted_date.clone()).size(11.5).color(TEXT_DIM),
                                            )
                                            .truncate(),
                                        );
                                        ui.label(
                                            egui::RichText::new(ext_label(item))
                                                .size(10.0)
                                                .strong()
                                                .color(kind_color(file_kind(item))),
                                        );
                                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                            if item.is_directory {
                                                if ui
                                                    .add(
                                                        egui::Button::new(
                                                            egui::RichText::new("ZIP").size(10.5).strong().color(TEXT_MAIN),
                                                        )
                                                        .fill(SURFACE_2)
                                                        .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                        .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                                        .min_size(egui::vec2(0.0, 22.0)),
                                                    )
                                                    .clicked()
                                                {
                                                    actions.push(MediaAction::ZipFolder(item.path.clone()));
                                                }
                                            } else if ui
                                                .add(
                                                    egui::Button::new(
                                                        egui::RichText::new("Save").size(10.5).strong().color(TEXT_MAIN),
                                                    )
                                                    .fill(SURFACE_2)
                                                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                    .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                                    .min_size(egui::vec2(0.0, 22.0)),
                                                )
                                                .clicked()
                                            {
                                                actions.push(MediaAction::DownloadOne(item.path.clone()));
                                            }
                                        });
                                    });
                                if row.clicked() {
                                    actions.push(MediaAction::Open(item.clone()));
                                }
                                if row.hovered() {
                                    ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
                                }
                                row.on_hover_text(item.path.clone());
                            }
                        });
                }
            });

        // Deferred actions (safe: no shared-lock guard held).
        for action in actions {
            match action {
                MediaAction::Open(item) => {
                    if item.is_media_video && item.path.starts_with('/') {
                        // Continue-watching pill synthesizes a video item.
                        self.resume_direct(item);
                    } else {
                        self.open_or_play(&item);
                    }
                }
                MediaAction::Navigate(path) => {
                    self.selection.clear();
                    self.load_folder(Some(path));
                }
                MediaAction::Parent => {
                    let parent = self.shared.lock().ok().and_then(|s| s.parent_path.clone());
                    if let Some(parent) = parent {
                        self.selection.clear();
                        self.load_folder(Some(parent));
                    }
                }
                MediaAction::Refresh => {
                    let target = self.shared.lock().ok().and_then(|s| s.current_path.clone());
                    self.load_folder(target);
                }
                MediaAction::Search => self.start_search(),
                MediaAction::ExitSearch => {
                    if let Ok(mut state) = self.shared.lock() {
                        state.search_active = false;
                        state.search_status = None;
                    }
                }
                MediaAction::ToggleSelect(path) => {
                    if !self.selection.insert(path.clone()) {
                        self.selection.remove(&path);
                    }
                }
                MediaAction::ZipFolder(path) => {
                    if let Some(client) = self.shared.lock().ok().and_then(|s| s.client.clone()) {
                        open_in_browser(&client.zip_url(&[path]));
                        self.set_status("Preparing ZIP in your browser…");
                    }
                }
                MediaAction::ZipSelection(paths) => {
                    if let Some(client) = self.shared.lock().ok().and_then(|s| s.client.clone()) {
                        open_in_browser(&client.zip_url(&paths));
                        self.set_status("Preparing batch ZIP in your browser…");
                    }
                }
                MediaAction::DownloadOne(path) => {
                    if let Some(client) = self.shared.lock().ok().and_then(|s| s.client.clone()) {
                        open_in_browser(&client.download_url(&path));
                        self.set_status("Download started in your browser…");
                    }
                }
                MediaAction::SaveSelection => {
                    if let Some(client) = self.shared.lock().ok().and_then(|s| s.client.clone()) {
                        for path in self.selection.clone() {
                            open_in_browser(&client.download_url(&path));
                        }
                    }
                }
            }
        }
        if exit_search {
            if let Ok(mut state) = self.shared.lock() {
                state.search_active = false;
                state.search_status = None;
            }
        }
        if do_search {
            self.start_search();
        }
    }

    /// Continue-watching replay (synthesized item already carries the path).
    fn resume_direct(&mut self, item: FileItem) {
        let Some((key, entry)) = self.resume.last_played() else { return };
        if entry.title != item.name {
            // Fall through to the plain path-based resume.
        }
        let _ = item;
        self.resume_last_played();
        let _ = key;
    }

    /// 16:9 media card with thumbnail (when fetched) or painted gradient tile,
    /// kind chip, and the 2px progress hairline for partially watched items.
    fn media_card(
        &mut self,
        ui: &mut egui::Ui,
        item: &FileItem,
        card_w: f32,
        actions: &mut Vec<MediaAction>,
    ) {
        // Guest card proportions: 16:10 media stage over a 44px text footer.
        let tile_h = (card_w * 10.0 / 16.0).clamp(96.0, 240.0);
        let kind = file_kind(item);
        let is_video = kind == "video";

        let (rect, response) = ui.allocate_exact_size(egui::vec2(card_w, tile_h + 44.0), egui::Sense::click());
        let tile = egui::Rect::from_min_size(rect.min, egui::vec2(card_w, tile_h));
        let p = ui.painter();

        // Thumbnail (photo/video) or gradient tile.
        let mut drew_image = false;
        if item.is_media_image || item.is_media_video {
            let client = self.shared.lock().ok().and_then(|s| s.client.clone());
            if let Some(client) = client {
                let url = client.thumbnail_url(&item.path);
                let cookie = client.session_cookie();
                if let Some(handle) = self.thumbs.get(ui.ctx(), &url, cookie.as_deref()) {
                    p.image(handle.id(), tile, egui::Rect::from_min_max(egui::pos2(0.0, 0.0), egui::pos2(1.0, 1.0)), WHITE);
                    drew_image = true;
                }
            }
        }
        if !drew_image {
            let tint = match kind {
                "folder" => KIND_FOLDER,
                "video" => KIND_VIDEO,
                "image" => KIND_IMAGE,
                "audio" => KIND_AUDIO,
                "subtitle" => KIND_SUB,
                _ => KIND_OTHER,
            };
            paint_gradient_tile(p, tile, tint);
            let glyph = match kind {
                "folder" => IconGlyph::Folder,
                "video" => IconGlyph::Film,
                "image" => IconGlyph::Image,
                "audio" => IconGlyph::Audio,
                _ => IconGlyph::Folder,
            };
            if kind == "folder" {
                // Guest .icon-folder: one big filled blue glyph, no chip.
                draw_folder_glyph(p, tile.center(), ACCENT, 54.0);
            } else {
                // Guest .icon-large: a 64px translucent chip with a white glyph.
                let chip = egui::Rect::from_center_size(tile.center(), egui::vec2(64.0, 64.0));
                p.rect_filled(chip, 19.0, egui::Color32::from_rgba_unmultiplied(255, 255, 255, 18));
                p.rect_stroke(chip, 19.0, egui::Stroke::new(0.5, egui::Color32::from_rgba_unmultiplied(255, 255, 255, 31)), egui::StrokeKind::Middle);
                draw_glyph(p, tile.center(), glyph, egui::Color32::from_rgba_unmultiplied(255, 255, 255, 235));
            }
        }

        // Tile frame — Guest --radius-card 16, border brightens on hover.
        p.rect_stroke(
            tile,
            16.0,
            egui::Stroke::new(
                1.0_f32,
                if response.hovered() {
                    egui::Color32::from_rgba_unmultiplied(255, 255, 255, 51)
                } else {
                    HAIRLINE
                },
            ),
            egui::StrokeKind::Middle,
        );

        // Kind badge (top-right inside the tile, guest position).
        if kind != "folder" {
            let chip = egui::Rect::from_min_size(
                egui::pos2(tile.right() - 8.0 - 52.0, tile.top() + 8.0),
                egui::vec2(52.0, 18.0),
            );
            p.rect_filled(chip, 9.0, egui::Color32::from_rgba_unmultiplied(0, 0, 0, 150));
            p.text(
                chip.center(),
                egui::Align2::CENTER_CENTER,
                ext_label(item),
                egui::FontId::proportional(9.5),
                WHITE,
            );
        }

        // Progress hairline (Apple-blue, 2px) for partially watched videos.
        if is_video && !item.is_directory {
            if let Some(fraction) = self.resume.hairline(&current_base_url(self), &item.path) {
                let bar = egui::Rect::from_min_size(
                    egui::pos2(tile.left() + 1.0, tile.bottom() - 3.0),
                    egui::vec2((tile.width() - 2.0) * fraction, 2.5),
                );
                p.rect_filled(bar, 2.0, ACCENT);
            }
        }

        // Guest card-footer: title 13/600, sub 11/500.
        if response.hovered() {
            // Guest .item-card:hover background (#232326) under the footer.
            let footer = egui::Rect::from_min_size(
                egui::pos2(rect.left(), tile.bottom()),
                egui::vec2(rect.width(), rect.height() - tile_h),
            );
            p.rect_filled(footer, 12.0, SURFACE_HOVER);
        }
        p.text(
            egui::pos2(rect.left() + 2.0, tile.bottom() + 14.0),
            egui::Align2::LEFT_CENTER,
            &item.name,
            egui::FontId::proportional(13.0),
            TEXT_MAIN,
        );
        let caption = if item.is_directory {
            "Folder".to_string()
        } else {
            let size = if item.formatted_size.is_empty() { String::new() } else { format!(" · {}", item.formatted_size) };
            format!("{}{}", kind, size)
        };
        p.text(
            egui::pos2(rect.left() + 2.0, tile.bottom() + 30.0),
            egui::Align2::LEFT_CENTER,
            caption,
            egui::FontId::proportional(11.0),
            TEXT_DIM,
        );

        if response.clicked() {
            if item.is_directory {
                actions.push(MediaAction::Navigate(item.path.clone()));
            } else {
                actions.push(MediaAction::Open(item.clone()));
            }
        }
        if response.hovered() {
            ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
        }
        response.on_hover_text(item.path.clone());
    }
}

fn state_search_active(_app: &AirSliceApp) -> bool {
    // Search results carry dir_path; the check is cheap enough per row.
    true
}

fn current_base_url(app: &AirSliceApp) -> String {
    app.shared
        .lock()
        .ok()
        .and_then(|s| s.client.as_ref().map(|c| c.base_url.clone()))
        .unwrap_or_default()
}

// ---------------------------------------------------------------------------
// This PC (Host) — scoped folders, visibility, endpoint
// ---------------------------------------------------------------------------

#[derive(Clone)]
enum HostAction {
    ToggleHosting,
    AddFolder(String),
    RemoveFolder(usize),
    ToggleVisibility,
    RegenerateKey,
    SavePort,
    SaveAutoStart(bool),
    SaveSettings,
}

impl AirSliceApp {
    fn ui_host(&mut self, ui: &mut egui::Ui) {
        let ctx = ui.ctx();
        // Folders dragged straight onto the window are pinned (prototype UX).
        let dropped = ctx.input(|i| i.raw.dropped_files.clone());
        for file in &dropped {
            let path = file.path();
            if path.exists() {
                self.add_host_folder(path.to_string_lossy().to_string());
            }
        }
        let drag_hovered = ctx.input(|i| !i.raw.hovered_files.is_empty());

        let mut actions: Vec<HostAction> = Vec::new();
        let hosting = self.host.as_ref().map(|h| h.is_running()).unwrap_or(false);
        let stats = self.host.as_ref().map(|h| h.stats());
        let endpoint = self.host.as_ref().and_then(|h| h.endpoint());
        let _port = self.host.as_ref().map(|h| h.port()).unwrap_or(self.settings.host_port);

        egui::CentralPanel::default()
            .frame(egui::Frame::default().fill(BG_CANVAS).inner_margin(egui::Margin::same(18)))
            .show(ui, |ui| {
                egui::ScrollArea::vertical()
                    .auto_shrink([false, false])
                    .show(ui, |ui| {
                        // ---- Status card ----
                        card(ui, |ui| {
                            ui.horizontal(|ui| {
                                let (platter, _) =
                                    ui.allocate_exact_size(egui::vec2(52.0, 52.0), egui::Sense::hover());
                                ui.painter().rect_filled(platter, 14.0, GREEN.gamma_multiply(0.16));
                                draw_glyph(ui.painter(), platter.center(), IconGlyph::Monitor, GREEN);
                                ui.add_space(4.0);
                                ui.vertical(|ui| {
                                    ui.horizontal(|ui| {
                                        ui.label(
                                            egui::RichText::new("Share from This PC")
                                                .size(17.0)
                                                .strong()
                                                .color(TEXT_MAIN),
                                        );
                                        let (badge, color) = if hosting {
                                            ("HOSTING ACTIVE", GREEN)
                                        } else {
                                            ("STOPPED", TEXT_FAINT)
                                        };
                                        ui.label(
                                            egui::RichText::new(badge)
                                                .size(10.0)
                                                .strong()
                                                .color(color)
                                                .background_color(color.gamma_multiply(0.12)),
                                        );
                                    });
                                    ui.label(
                                        egui::RichText::new(match (&endpoint, hosting) {
                                            (Some(url), _) => format!("{url} · serving scoped PC folders"),
                                            _ => "Host paused · toggle on to share PC folders with the phone".to_string(),
                                        })
                                        .size(11.5)
                                        .color(TEXT_DIM),
                                    );
                                    if hosting {
                                        if let Some(stats) = stats {
                                            if let Some(started) = stats.started_at {
                                                let mins = started.elapsed().as_secs() / 60;
                                                ui.label(
                                                    egui::RichText::new(format!(
                                                        "{mins} min up · {} requests served",
                                                        stats.requests
                                                    ))
                                                    .size(10.5)
                                                    .color(TEXT_FAINT),
                                                );
                                            }
                                        }
                                    }
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    let label = if hosting { "Stop Hosting" } else { "Start Hosting" };
                                    let (fill, text_color) = if hosting {
                                        (RED.gamma_multiply(0.16), RED)
                                    } else {
                                        (WHITE, egui::Color32::from_rgb(9, 9, 11))
                                    };
                                    if ui
                                        .add(
                                            egui::Button::new(
                                                egui::RichText::new(label).size(12.0).strong().color(text_color),
                                            )
                                            .fill(fill)
                                            .stroke(egui::Stroke::NONE)
                                            .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                            .min_size(egui::vec2(0.0, 32.0)),
                                        )
                                        .clicked()
                                    {
                                        actions.push(HostAction::ToggleHosting);
                                    }
                                });
                            });
                        });
                        ui.add_space(10.0);

                        // ---- Scope behavior notice ----
                        let count = self.settings.host_folders.len();
                        let hint = match count {
                            0 => "0 folders shared: nothing is exposed yet. Pin a folder below (or drag one onto this window) — full drive access stays blocked.".to_string(),
                            1 => format!("1 folder shared ({}): guests land straight inside it — zero extra hops.", self.settings.host_folders[0]),
                            n => format!("{n} folders shared: the virtual root lists exactly these pinned folders; anything outside them is rejected."),
                        };
                        egui::Frame::default()
                            .fill(SURFACE_1)
                            .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                            .corner_radius(egui::CornerRadius::same((12.0) as u8))
                            .inner_margin(egui::Margin::symmetric(14, 10))
                            .show(ui, |ui| {
                                ui.label(egui::RichText::new(hint).size(11.5).color(TEXT_DIM));
                            });
                        ui.add_space(10.0);

                        // ---- Scoped folders ----
                        ui.horizontal(|ui| {
                            section_label(ui, "Scoped shared folders");
                            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                ui.label(egui::RichText::new(format!("{count} {}", if count == 1 { "folder" } else { "folders" })).size(11.0).color(TEXT_FAINT));
                            });
                        });
                        ui.add_space(6.0);
                        if self.settings.host_folders.is_empty() {
                            egui::Frame::default()
                                .fill(egui::Color32::TRANSPARENT)
                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                .corner_radius(egui::CornerRadius::same((14.0) as u8))
                                .inner_margin(egui::Margin::same(20))
                                .show(ui, |ui| {
                                    ui.vertical_centered(|ui| {
                                        ui.label(egui::RichText::new("No folders shared yet").size(13.5).strong().color(TEXT_MAIN));
                                        ui.label(
                                            egui::RichText::new("Drag a folder onto this window, or type a path below.")
                                                .size(11.5)
                                                .color(TEXT_DIM),
                                        );
                                    });
                                });
                        } else {
                            for index in 0..self.settings.host_folders.len() {
                                let path = self.settings.host_folders[index].clone();
                                let name = std::path::Path::new(&path)
                                    .file_name()
                                    .map(|n| n.to_string_lossy().to_string())
                                    .unwrap_or_else(|| path.clone());
                                egui::Frame::default()
                                    .fill(SURFACE_1)
                                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                    .corner_radius(egui::CornerRadius::same((12.0) as u8))
                                    .inner_margin(egui::Margin::symmetric(14, 8))
                                    .show(ui, |ui| {
                                        ui.horizontal(|ui| {
                                            let (chip, _) = ui.allocate_exact_size(egui::vec2(30.0, 30.0), egui::Sense::hover());
                                            ui.painter().rect_filled(chip, 9.0, SKY.gamma_multiply(0.15));
                                            draw_glyph(ui.painter(), chip.center(), IconGlyph::Folder, SKY);
                                            ui.vertical(|ui| {
                                                ui.label(egui::RichText::new(name).size(13.0).strong().color(TEXT_MAIN));
                                                ui.label(egui::RichText::new(&path).size(10.5).color(TEXT_DIM));
                                            });
                                            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                                if ui
                                                    .add(
                                                        egui::Button::new(
                                                            egui::RichText::new("Remove").size(11.0).strong().color(TEXT_DIM),
                                                        )
                                                        .fill(SURFACE_2)
                                                        .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                        .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                                        .min_size(egui::vec2(0.0, 26.0)),
                                                    )
                                                    .clicked()
                                                {
                                                    actions.push(HostAction::RemoveFolder(index));
                                                }
                                            });
                                        });
                                    });
                                ui.add_space(6.0);
                            }
                        }
                        ui.add_space(8.0);
                        ui.horizontal(|ui| {
                            let input_width = (ui.available_width() - 90.0).clamp(200.0, 520.0);
                            ui.add_sized(
                                [input_width, 28.0],
                                egui::TextEdit::singleline(&mut self.host_path_input)
                                    .hint_text(r"C:\Users\you\Videos  (or drag the folder here)"),
                            );
                            if ui
                                .add(
                                    egui::Button::new(
                                        egui::RichText::new("+ Add Folder").size(12.0).strong().color(egui::Color32::from_rgb(9, 9, 11)),
                                    )
                                    .fill(WHITE)
                                    .stroke(egui::Stroke::NONE)
                                    .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                    .min_size(egui::vec2(0.0, 28.0)),
                                )
                                .clicked()
                            {
                                actions.push(HostAction::AddFolder(self.host_path_input.clone()));
                            }
                        });

                        ui.add_space(16.0);

                        // ---- Visibility card ----
                        card(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new("Sharing visibility").size(14.0).strong().color(TEXT_MAIN));
                                    ui.label(
                                        egui::RichText::new(if self.settings.host_public {
                                            "Public · discoverable — announces on the local network so AirSlice peers list this PC."
                                        } else {
                                            "Private · unlisted — zero discovery packets; guests connect by address + passphrase."
                                        })
                                        .size(11.5)
                                        .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    let selected = if self.settings.host_public { 0 } else { 1 };
                                    // Evaluate once: the old if/else-if chain
                                    // painted a second, overlapping segmented
                                    // control whenever "Public" was picked.
                                    if let Some(picked) = segmented(ui, &["Public", "Private"], selected) {
                                        let wants_public = picked == 0;
                                        if wants_public != self.settings.host_public {
                                            actions.push(HostAction::ToggleVisibility);
                                        }
                                    }
                                });
                            });
                            if !self.settings.host_public {
                                ui.add_space(6.0);
                                ui.separator();
                                ui.add_space(6.0);
                                ui.horizontal(|ui| {
                                    ui.label(egui::RichText::new("Passphrase").size(11.5).color(TEXT_DIM));
                                    ui.label(
                                        egui::RichText::new(if self.settings.host_key.is_empty() { "—".to_string() } else { self.settings.host_key.clone() })
                                            .size(13.0)
                                            .strong()
                                            .color(AMBER),
                                    );
                                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                        if ui
                                            .add(
                                                egui::Button::new(egui::RichText::new("Regenerate").size(11.0).color(TEXT_MAIN))
                                                    .fill(SURFACE_2)
                                                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                    .corner_radius(egui::CornerRadius::same((999.0) as u8)),
                                            )
                                            .clicked()
                                        {
                                            actions.push(HostAction::RegenerateKey);
                                        }
                                    });
                                });
                                ui.label(
                                    egui::RichText::new("Guests open the endpoint in any browser and enter this passphrase, or type it as the PIN in the AirSlice desktop client.")
                                        .size(10.5)
                                        .color(TEXT_FAINT),
                                );
                            }
                        });

                        ui.add_space(16.0);

                        // ---- Quick settings ----
                        card(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new("Port").size(13.0).strong().color(TEXT_MAIN));
                                    ui.label(
                                        egui::RichText::new("Guests browse http://<this-pc-ip>:<port> — change if 8080 is taken.")
                                            .size(11.0)
                                            .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    if ui
                                        .add_sized([90.0, 26.0], egui::TextEdit::singleline(&mut self.port_input))
                                        .lost_focus()
                                        && ui.input(|i| i.key_pressed(egui::Key::Enter))
                                    {
                                        actions.push(HostAction::SavePort);
                                    }
                                });
                            });
                            ui.separator();
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new("Start hosting automatically on launch").size(13.0).strong().color(TEXT_MAIN));
                                    ui.label(
                                        egui::RichText::new("The share comes back up with the app — no clicks needed.")
                                            .size(11.0)
                                            .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    let mut on = self.settings.host_auto_start;
                                    if toggle_switch(ui, &mut on).changed() {
                                        actions.push(HostAction::SaveAutoStart(on));
                                    }
                                });
                            });
                        });
                    });
            });

        if drag_hovered {
            // Nothing to draw here — the OS cursor + drop handler suffice.
        }

        for action in actions {
            match action {
                HostAction::ToggleHosting => {
                    if hosting {
                        self.stop_host();
                    } else if let Err(err) = self.start_host() {
                        self.set_status(err);
                    } else {
                        let port = self.host.as_ref().map(|h| h.port()).unwrap_or_default();
                        self.set_status(format!("Hosting {} folders on port {port}", self.settings.host_folders.len()));
                    }
                }
                HostAction::AddFolder(path) => self.add_host_folder(path),
                HostAction::RemoveFolder(index) => self.remove_host_folder(index),
                HostAction::ToggleVisibility => self.toggle_visibility(),
                HostAction::RegenerateKey => {
                    self.settings.host_key = Settings::generate_key();
                    // Restart so the new key is enforced immediately.
                    if self.host.is_some() {
                        if let Some(engine) = self.host.take() {
                            engine.stop();
                        }
                        let _ = self.start_host();
                    }
                    self.settings.save();
                }
                HostAction::SavePort => {
                    if let Ok(port) = self.port_input.trim().parse::<u16>() {
                        if port != self.settings.host_port {
                            self.settings.host_port = port;
                            if self.host.is_some() {
                                if let Some(engine) = self.host.take() {
                                    engine.stop();
                                }
                                if let Err(err) = self.start_host() {
                                    self.set_status(err);
                                }
                            }
                            self.settings.save();
                        }
                    } else {
                        self.set_status("Port must be a number between 1 and 65535");
                    }
                }
                HostAction::SaveAutoStart(on) => {
                    self.settings.host_auto_start = on;
                    self.settings.save();
                }
                HostAction::SaveSettings => self.save_settings(),
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Settings & diagnostics
// ---------------------------------------------------------------------------

impl AirSliceApp {
    fn ui_settings(&mut self, ui: &mut egui::Ui) {
        let _ctx = ui.ctx();
        let mut save = false;
        let mut open_releases = false;
        let hw = self.settings.hardware_decode;
        egui::CentralPanel::default()
            .frame(egui::Frame::default().fill(BG_CANVAS).inner_margin(egui::Margin::same(18)))
            .show(ui, |ui| {
                egui::ScrollArea::vertical()
                    .auto_shrink([false, false])
                    .show(ui, |ui| {
                        ui.label(egui::RichText::new("Settings & Diagnostics").size(17.0).strong().color(TEXT_MAIN));
                        ui.label(
                            egui::RichText::new("Engine, window behavior and about — everything persists instantly.")
                                .size(11.5)
                                .color(TEXT_DIM),
                        );
                        ui.add_space(12.0);

                        // Engine.
                        section_label(ui, "Engine");
                        ui.add_space(4.0);
                        card(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new("Hardware video decoding (D3D11VA / NVDEC)").size(13.0).strong().color(TEXT_MAIN));
                                    ui.label(
                                        egui::RichText::new("Zero-copy GPU pipeline for 4K HEVC / AV1; applies to the next stream you open.")
                                            .size(11.0)
                                            .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    let mut on = hw;
                                    if toggle_switch(ui, &mut on).changed() {
                                        self.settings.hardware_decode = on;
                                        save = true;
                                    }
                                });
                            });
                            ui.separator();
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new("Default volume").size(13.0).strong().color(TEXT_MAIN));
                                    ui.label(
                                        egui::RichText::new(format!("{}%", (self.volume * 100.0).round() as i32))
                                            .size(11.0)
                                            .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    if ui.add_sized([180.0, 20.0], egui::Slider::new(&mut self.volume, 0.0..=1.0).show_value(false)).changed() {
                                        save = true;
                                    }
                                });
                            });
                        });

                        ui.add_space(12.0);
                        // Window behavior.
                        section_label(ui, "Window");
                        ui.add_space(4.0);
                        card(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new("Dock pill position").size(13.0).strong().color(TEXT_MAIN));
                                    ui.label(
                                        egui::RichText::new("Where the app docks when minimized — a dynamic-island pill on the top edge, or a vertical pill on the right.")
                                            .size(11.0)
                                            .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    let selected = if self.settings.dock_top() { 0 } else { 1 };
                                    match segmented(ui, &["Top island", "Right edge"], selected) {
                                        Some(0) => {
                                            self.settings.dock = "top".to_string();
                                            save = true;
                                        }
                                        Some(1) => {
                                            self.settings.dock = "right".to_string();
                                            save = true;
                                        }
                                        _ => {}
                                    }
                                });
                            });
                            ui.separator();
                            ui.horizontal(|ui| {
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new("Try the dock now").size(13.0).strong().color(TEXT_MAIN));
                                    ui.label(
                                        egui::RichText::new("Click the pill (or its context menu) to restore. Playback keeps running while docked.")
                                            .size(11.0)
                                            .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    if ui
                                        .add(
                                            egui::Button::new(egui::RichText::new("Minimize to pill").size(11.5).strong().color(TEXT_MAIN))
                                                .fill(SURFACE_2)
                                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                                .min_size(egui::vec2(0.0, 28.0)),
                                        )
                                        .clicked()
                                    {
                                        self.dock();
                                    }
                                });
                            });
                        });

                        ui.add_space(12.0);
                        // About.
                        section_label(ui, "About");
                        ui.add_space(4.0);
                        card(ui, |ui| {
                            ui.horizontal(|ui| {
                                brand_mark(ui, 36.0, ACCENT);
                                ui.vertical(|ui| {
                                    ui.label(
                                        egui::RichText::new(format!("AirSlice for Windows v{}", env!("CARGO_PKG_VERSION")))
                                            .size(13.0)
                                            .strong()
                                            .color(TEXT_MAIN),
                                    );
                                    ui.label(
                                        egui::RichText::new("Pure Rust client · bundled mpv · zero telemetry · © 2026 Zamin Bhutto")
                                            .size(11.0)
                                            .color(TEXT_DIM),
                                    );
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    if ui
                                        .add(
                                            egui::Button::new(egui::RichText::new("GitHub releases").size(11.5).strong().color(TEXT_MAIN))
                                                .fill(SURFACE_2)
                                                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                                                .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                                .min_size(egui::vec2(0.0, 28.0)),
                                        )
                                        .clicked()
                                    {
                                        open_releases = true;
                                    }
                                });
                            });
                        });
                    });
            });
        if save {
            self.save_settings();
        }
        if open_releases {
            open_in_browser("https://github.com/Abasing/AirSlice/releases");
        }
    }
}

// ---------------------------------------------------------------------------
// Toast
// ---------------------------------------------------------------------------

impl AirSliceApp {
    fn ui_toast(&mut self, ui: &mut egui::Ui) {
        let _ctx = ui.ctx();
        let status = self
            .shared
            .lock()
            .ok()
            .and_then(|s| s.status_line.clone())
            .filter(|(_, at)| at.elapsed() < Duration::from_secs(4));
        let resume = self
            .resume_toast
            .clone()
            .filter(|(_, _, at)| at.elapsed() < Duration::from_secs(5));
        let mut start_over_key: Option<String> = None;
        if resume.is_some() {
            // Resume toast wins; it carries an action.
            let (message, key, _) = resume.unwrap();
            egui::Area::new(egui::Id::new("resume_toast"))
                .anchor(egui::Align2::CENTER_BOTTOM, [0.0, -30.0])
                .show(ui, |ui| {
                    egui::Frame::default()
                        .fill(SURFACE_3.gamma_multiply(0.95))
                        .stroke(egui::Stroke::new(1.0_f32, HAIRLINE_STRONG))
                        .corner_radius(egui::CornerRadius::same((999.0) as u8))
                        .inner_margin(egui::Margin::symmetric(16, 8))
                        .show(ui, |ui| {
                            ui.horizontal(|ui| {
                                ui.label(
                                    egui::RichText::new(message)
                                        .size(12.5)
                                        .strong()
                                        .color(TEXT_MAIN),
                                );
                                if ui
                                    .add(
                                        egui::Button::new(
                                            egui::RichText::new("Start Over")
                                                .size(11.5)
                                                .strong()
                                                .color(SKY),
                                        )
                                        .fill(egui::Color32::from_rgba_unmultiplied(255, 255, 255, 26))
                                        .corner_radius(egui::CornerRadius::same((999.0) as u8))
                                        .min_size(egui::vec2(0.0, 24.0)),
                                    )
                                    .clicked()
                                {
                                    start_over_key = Some(key.clone());
                                }
                            });
                        });
                });
        } else if let Some((message, _)) = status {
            egui::Area::new(egui::Id::new("status_toast"))
                .anchor(egui::Align2::CENTER_BOTTOM, [0.0, -28.0])
                .show(ui, |ui| {
                    egui::Frame::default()
                        .fill(SURFACE_3)
                        .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
                        .corner_radius(egui::CornerRadius::same((20.0) as u8))
                        .inner_margin(egui::Margin::symmetric(16, 10))
                        .show(ui, |ui| {
                            ui.label(egui::RichText::new(message).size(13.0).color(TEXT_MAIN));
                        });
                });
        } else {
            self.resume_toast = None;
        }
        if let Some(key) = start_over_key {
            self.resume_toast = None;
            self.start_over(key);
        }
    }
}

// ---------------------------------------------------------------------------
// Small helpers (kinds, formatting, chrome)
// ---------------------------------------------------------------------------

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
        "folder" => KIND_FOLDER,
        "video" => KIND_VIDEO,
        "image" => KIND_IMAGE,
        "audio" => KIND_AUDIO,
        "subtitle" => KIND_SUB,
        _ => KIND_OTHER,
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

fn pretty_connection(mode: &str) -> &'static str {
    match mode {
        "HOTSPOT_DIRECT" => "hotspot turbo",
        "USB_TETHERING" => "USB tethering",
        "PC_HOST" => "PC share",
        _ => "Wi-Fi",
    }
}

