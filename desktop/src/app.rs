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

use crate::api::{
    parse_ndjson_line, AirSliceClient, FileItem, FolderHeader, NdjsonRecord, ServerInfo,
    StorageInfo,
};
use crate::camera_view::CameraView;
use crate::discovery::{DiscoveredPhone, DiscoveryHandle};
use crate::host::{HostConfig, HostEngine};
use crate::player::{resolve_mpv_exe, MpvPlayer};
use crate::resume::ResumeStore;
use crate::settings::Settings;
use crate::thumb::ThumbCache;
use crate::ui::icons::Icon as UiIcon;
use crate::ui::tokens::*;
use crate::ui::widgets as uiw;
use crate::updater::UpdateUiState;
use eframe::egui;
use egui::Pos2;
use std::collections::HashSet;
use std::io::BufRead;
use std::process::Command;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

#[derive(PartialEq, Clone, Copy)]
pub(crate) enum Screen {
    Connect,
    Browse,
}

/// Overlay sheets on top of the library (guest has no rail; Host/Settings
/// are modal surfaces reached from the navbar icon buttons).
#[derive(PartialEq, Clone, Copy)]
pub enum View {
    Library,
    Host,
    Settings,
}

pub struct NowPlaying {
    pub title: String,
    pub path: String,
    pub base_url: String,
}

pub struct AppShared {
    pub(crate) screen: Screen,
    pub(crate) connecting: bool,
    pub(crate) connect_error: Option<String>,
    pub(crate) host_input: String,
    pub(crate) pin_input: String,
    pub(crate) client: Option<Arc<AirSliceClient>>,
    pub(crate) server_info: Option<ServerInfo>,
    pub(crate) storage: Option<StorageInfo>,
    pub(crate) current_path: Option<String>,
    pub(crate) breadcrumb: String,
    pub(crate) parent_path: Option<String>,
    pub(crate) items: Vec<FileItem>,
    pub(crate) loading_folder: bool,
    pub(crate) folder_error: Option<String>,
    pub(crate) search_input: String,
    pub(crate) search_active: bool,
    /// Active media-kind filter ("video"/"photo"/"audio") — the guest's
    /// Videos/Photos/Audio pills run streamed type searches, and the query
    /// box combines with them (app.js 900-905).
    pub(crate) search_kind: Option<String>,
    pub(crate) search_results: Vec<FileItem>,
    pub(crate) search_status: Option<String>,
    pub(crate) status_line: Option<(String, Instant)>,
    pub(crate) now_playing: Option<NowPlaying>,
    pub(crate) generation: u64,
    pub(crate) pending_initial_load: bool,
    pub(crate) update_state: UpdateUiState,
    /// Open the Live Camera viewer as soon as pairing completes.
    pub(crate) open_camera_after_connect: bool,
}

impl AppShared {
    pub(crate) fn new() -> Self {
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
            search_kind: None,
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
pub(crate) struct SelftestHarness {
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
    pub(crate) fn sample(
        &mut self,
        ctx: &egui::Context,
        app_state: Option<(
            String,
            bool,
            bool,
            Option<(
                String,
                String,
                Option<(usize, usize, Vec<u8>)>,
                u64,
                String,
                bool,
                bool,
                bool,
                Option<[f32; 4]>,
            )>,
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
        let rect_to_json = |r: Option<egui::Rect>| {
            r.map(|r| serde_json::json!([r.min.x, r.min.y, r.max.x, r.max.y]))
        };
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
            if let Some((phase, err, frame, decoded, facing, rec_req, rec_open, vis, stage)) = camera {
                sample["camera_phase"] = serde_json::Value::String(phase);
                sample["camera_error"] = serde_json::Value::String(err);
                sample["camera_frames_decoded"] = serde_json::json!(decoded);
                sample["camera_facing"] = serde_json::Value::String(facing);
                sample["camera_record_requested"] = serde_json::Value::Bool(rec_req);
                sample["camera_recorder_open"] = serde_json::Value::Bool(rec_open);
                sample["camera_controls_visible"] = serde_json::Value::Bool(vis);
                sample["camera_stage_rect_points"] = serde_json::json!(stage);
                if let Some((w, h, px)) = frame {
                    sample["camera_frame"] =
                        serde_json::json!({"width": w, "height": h, "first_px": px});
                }
            }
        }
        if let Some(path) = &self.diag_path {
            if let Ok(mut file) = std::fs::OpenOptions::new()
                .create(true)
                .append(true)
                .open(path)
            {
                use std::io::Write as _;
                let _ = writeln!(file, "{sample}");
            }
        } else {
            println!("{sample}");
        }
    }

    pub(crate) fn expired(&self) -> bool {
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
    use windows_sys::Win32::UI::WindowsAndMessaging::{GetSystemMetrics, SM_CXSCREEN, SM_CYSCREEN};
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
    /// `--size WxH`: explicit logical window size; skips the selftest
    /// harness's fit-to-primary-screen default so CI can drive min layouts.
    pub size_override: Option<[f32; 2]>,
}

pub struct AirSliceApp {
    pub(crate) shared: Arc<Mutex<AppShared>>,
    pub(crate) ctx: egui::Context,
    /// Headless verification harness: periodic geometry/input diagnostics and
    /// a timed exit, driven by `--selftest` from CI screenshot runs.
    pub(crate) selftest: Option<SelftestHarness>,
    /// Explicit logical window size (--size 860x560): skips the selftest
    /// harness's fit-to-primary-screen default so CI can drive min layouts.
    pub(crate) launch_size: Option<[f32; 2]>,
    /// `--fake-phone` server handle; dropping it stops the fake servers.
    pub(crate) fake_phone: Option<crate::fake_phone::FakePhone>,
    /// Connect to the fake phone on the first logic frame.
    pub(crate) pending_auto_connect: bool,
    pub(crate) player: Option<MpvPlayer>,
    pub(crate) volume: f32,
    pub(crate) discovery: DiscoveryHandle,
    pub(crate) last_probe: Instant,
    // Persistence-backed app state.
    pub(crate) settings: Settings,
    pub(crate) resume: ResumeStore,
    pub(crate) host: Option<HostEngine>,
    pub(crate) thumbs: ThumbCache,
    // View state.
    pub(crate) view: View,
    pub(crate) filter: usize, // 0 all / 1 videos / 2 photos / 3 audio / 4 folders
    pub(crate) sort_mode: usize, // 0 name / 1 modified / 2 size
    pub(crate) sort_asc: bool,
    pub(crate) selection: HashSet<String>,
    // Resume toast ("Resumed at 24:18 • Start Over").
    pub(crate) resume_toast: Option<(String, String, Instant)>, // (message, host|path, at)
    // Dock pill ("dynamic island").
    pub(crate) docked: bool,
    pub(crate) dock_saved: Option<(egui::Pos2, egui::Vec2, f32)>,
    // Host folder text entry (drag-drop is the primary picker).
    pub(crate) host_path_input: String,
    // Settings port field edit buffer.
    pub(crate) port_input: String,
    pub(crate) last_resume_write: Instant,
    // Live Camera viewer (Some while the viewer is open; owns its client).
    pub(crate) camera: Option<CameraView>,
    /// DWM seamless-caption application retried until the window is found.
    pub(crate) chrome_applied: bool,
    /// Cached app-logo texture for the brand mark.
    pub(crate) logo: Option<eframe::egui::TextureHandle>,
}

impl AirSliceApp {
    pub fn new(cc: &eframe::CreationContext<'_>, launch: LaunchOptions) -> Self {
        crate::ui::configure_app_theme(&cc.egui_ctx);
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
            launch_size: launch.size_override,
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
            view: View::Library,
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
            chrome_applied: false,
            logo: None,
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
            app.view = View::Host;
            let _ = app.start_host();
        } else if app.settings.host_auto_start && !app.settings.host_folders.is_empty() {
            let _ = app.start_host();
        }
        app.start_update_check();
        app
    }

    /// One quiet check at startup; the result surfaces as a pill in the
    /// chrome bar when a newer build is published.
    pub(crate) fn start_update_check(&self) {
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
    pub(crate) fn start_update_download(&self) {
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
    pub(crate) fn open_camera_viewer(&mut self) {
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
            self.camera = Some(CameraView::new(
                &base_url,
                cookie.as_deref(),
                self.ctx.clone(),
            ));
        }
    }

    pub(crate) fn spawn(&self, job: impl FnOnce() + Send + 'static) {
        let ctx = self.ctx.clone();
        std::thread::spawn(move || {
            job();
            ctx.request_repaint();
        });
    }

    pub(crate) fn set_status(&self, message: impl Into<String>) {
        if let Ok(mut state) = self.shared.lock() {
            state.status_line = Some((message.into(), Instant::now()));
        }
    }

    pub(crate) fn connect_clicked(&mut self) {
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

    pub(crate) fn disconnect(&mut self) {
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

    pub(crate) fn discovered_phones(&self) -> Vec<DiscoveredPhone> {
        self.discovery.snapshot()
    }

    pub(crate) fn use_discovered_phone(&mut self, phone: &DiscoveredPhone) {
        if let Ok(mut state) = self.shared.lock() {
            state.host_input = phone.endpoint();
        }
        self.connect_clicked();
    }

    /// Pairs with the phone (PIN as typed) and opens the Live Camera viewer
    /// the moment pairing succeeds.
    pub(crate) fn use_phone_camera(&mut self, phone: &DiscoveredPhone) {
        if let Ok(mut state) = self.shared.lock() {
            state.host_input = phone.endpoint();
            state.open_camera_after_connect = true;
        }
        self.connect_clicked();
    }

    pub(crate) fn load_folder(&self, target: Option<String>) {
        if std::env::var_os("AIRSLICE_DEBUG_CLICKS").is_some() {
            eprintln!("[debug-clicks] load_folder enter {:?}", target);
        }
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

    pub(crate) fn start_search(&self) {
        // Guest handleSearchIntent (app.js 898-906): the query streams with
        // the active media kind — a typed search under the Videos pill is a
        // video search for that query.
        let kind = match self.filter {
            1 => Some("video"),
            2 => Some("photo"),
            3 => Some("audio"),
            _ => None,
        };
        self.begin_streamed_search(kind);
    }

    /// Media-kind pill: the guest streams a recursive type search from the
    /// current path (app.js 903-905) instead of filtering the local listing.
    pub(crate) fn set_filter(&mut self, index: usize) {
        self.filter = index;
        match index {
            1 => self.begin_streamed_search(Some("video")),
            2 => self.begin_streamed_search(Some("photo")),
            3 => self.begin_streamed_search(Some("audio")),
            _ => {
                // All / Folders: plain listing again — leave any streamed
                // search (the guest reloads the folder, app.js 906-908).
                let was_searching = self
                    .shared
                    .lock()
                    .ok()
                    .map(|s| s.search_active)
                    .unwrap_or(false);
                if was_searching {
                    self.clear_search_state();
                    self.load_folder(None);
                }
            }
        }
        self.ctx.request_repaint();
    }

    /// URL param for a media kind, matching the guest's pill values.
    fn media_kind_param(kind: Option<&'static str>) -> Option<String> {
        kind.map(|k| k.to_string())
    }

    /// Guest searchClear (app.js 874-882): empty the box and fall back to
    /// the plain folder listing.
    pub(crate) fn clear_search_input(&mut self) {
        if std::env::var_os("AIRSLICE_DEBUG_CLICKS").is_some() {
            eprintln!("[debug-clicks] clear_search_input enter");
        }
        let was_searching = self
            .shared
            .lock()
            .ok()
            .map(|s| s.search_active)
            .unwrap_or(false);
        if let Ok(mut state) = self.shared.lock() {
            state.search_input.clear();
        }
        if was_searching {
            self.clear_search_state();
            self.load_folder(None);
        }
        self.ctx.request_repaint();
    }

    pub(crate) fn clear_search_state(&mut self) {
        if std::env::var_os("AIRSLICE_DEBUG_CLICKS").is_some() {
            eprintln!("[debug-clicks] clear_search_state enter");
        }
        if let Ok(mut state) = self.shared.lock() {
            state.search_active = false;
            state.search_kind = None;
            state.search_results.clear();
            state.search_status = None;
            state.generation += 1;
        }
        self.ctx.request_repaint();
    }

    fn begin_streamed_search(&self, kind: Option<&'static str>) {
        let (client, query, from_path, generation) = {
            let mut state = self.shared.lock().unwrap();
            state.search_active = true;
            state.search_kind = Self::media_kind_param(kind);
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
        let kind_owned = Self::media_kind_param(kind);
        let shared = Arc::clone(&self.shared);
        let ctx = self.ctx.clone();
        self.spawn(move || {
            let mut found = 0usize;
            let query_ref = if query.is_empty() { None } else { Some(query.as_str()) };
            let kind_ref = kind_owned.as_deref();
            match client.search_reader(query_ref, kind_ref, from_path.as_deref()) {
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
    pub(crate) fn open_or_play(&mut self, item: &FileItem) {
        if std::env::var_os("AIRSLICE_DEBUG_CLICKS").is_some() {
            eprintln!("[debug-clicks] open_or_play {}", item.path);
        }
        if item.is_directory {
            self.selection.clear();
            self.load_folder(Some(item.path.clone()));
            return;
        }
        let (client, hwdec) = {
            let state = self.shared.lock().unwrap();
            (state.client.clone(), self.settings.hardware_decode)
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
                        let message = format!(
                            "Resumed at {} • Start Over",
                            ResumeStore::fmt_clock(position)
                        );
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

    /// Continue Watching pill: replay the globally last item FROM its saved
    /// timestamp (the pill's label promises a resume — launching from 00:00
    /// while wiping the pointer was the old behavior and contradicted it).
    pub(crate) fn resume_last(&mut self, key: String) {
        let (host, path) = ResumeStore::split_key(&key);
        let Some(entry) = self.resume.get(&host, &path) else {
            return;
        };
        let position = entry.position_sec;
        let title = entry.title.clone();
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
        match MpvPlayer::launch(&mpv_path, &url, &title, Some(position), hwdec) {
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
    }

    /// "Start Over" from the resume toast: relaunch from 00:00 and drop the
    /// saved pointer.
    pub(crate) fn start_over(&mut self, key: String) {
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

    pub(crate) fn sync_player(&mut self) {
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
                    let info = self.shared.lock().ok().and_then(|s| {
                        s.now_playing
                            .as_ref()
                            .map(|np| (np.title.clone(), np.path.clone(), np.base_url.clone()))
                    });
                    (status, info)
                };
                if let Some((title, path, base_url)) = playing_info {
                    if !finished && status.time_pos > 1.0 {
                        self.resume.record(
                            &base_url,
                            &path,
                            &title,
                            status.time_pos,
                            status.duration,
                        );
                    }
                }
            }
        }
        if finished {
            // Save the final state first: near-end plays count as watched,
            // abandoned plays keep their timestamp for next time.
            let (status, playing_info) = {
                let status = self.player.as_ref().map(|p| p.status()).unwrap_or_default();
                let info = self.shared.lock().ok().and_then(|s| {
                    s.now_playing
                        .as_ref()
                        .map(|np| (np.title.clone(), np.path.clone(), np.base_url.clone()))
                });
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

    pub(crate) fn start_host(&mut self) -> Result<(), String> {
        if self.settings.host_folders.is_empty() {
            self.view = View::Host;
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

    pub(crate) fn stop_host(&mut self) {
        if let Some(engine) = self.host.take() {
            engine.stop();
        }
        self.discovery.set_host_announce("", None, false);
        self.settings.save();
        self.set_status("Hosting stopped — nothing is shared from this PC");
    }

    /// Discovery mirrors visibility: public broadcasts, private is silent.
    pub(crate) fn sync_announce(&mut self) {
        if let (true, Some(engine)) = (self.settings.host_public, self.host.as_ref()) {
            let port = engine.port();
            // host_public == false means the PC demands its share key, so the
            // announce carries pin:true and phone guests show the lock icon.
            self.discovery
                .set_host_announce("", Some(port), !self.settings.host_public);
        } else {
            self.discovery.set_host_announce("", None, false);
        }
    }

    pub(crate) fn toggle_visibility(&mut self) {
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

    pub(crate) fn add_host_folder(&mut self, path: String) {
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

    pub(crate) fn remove_host_folder(&mut self, index: usize) {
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

    pub(crate) fn save_settings(&mut self) {
        self.settings.volume = self.volume;
        self.settings.save();
    }

    // ---- Dock pill ("dynamic island", top or right edge) ----

    pub(crate) fn dock(&mut self) {
        if self.docked {
            return;
        }
        let (outer_rect, native_ppp) = self.ctx.input(|i| {
            (
                i.viewport().outer_rect,
                i.viewport().native_pixels_per_point,
            )
        });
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

    pub(crate) fn undock(&mut self) {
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
        use windows_sys::Win32::UI::WindowsAndMessaging::{
            GetSystemMetrics, SM_CXSCREEN, SM_CYSCREEN,
        };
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
                    v.controls_visible,
                    v.stage_rect.map(|r| [r.left(), r.top(), r.right(), r.bottom()]),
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
                match self.launch_size {
                    Some([w, h]) => {
                        ctx.send_viewport_cmd(egui::ViewportCommand::InnerSize(egui::Vec2::new(
                            w, h,
                        )));
                    }
                    None => {
                        let (w, h) =
                            fit_to_primary_screen(1120.0, 740.0, ctx.pixels_per_point());
                        ctx.send_viewport_cmd(egui::ViewportCommand::InnerSize(egui::Vec2::new(
                            w, h,
                        )));
                    }
                }
                ctx.send_viewport_cmd(egui::ViewportCommand::OuterPosition(Pos2::new(20.0, 30.0)));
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
            .and_then(|s| {
                s.status_line
                    .as_ref()
                    .map(|(_, t)| t.elapsed() < Duration::from_secs(4))
            })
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

        // Seamless caption: retry until the native window is found and every
        // DWM attribute applied (cheap no-op after the first success).
        if !self.chrome_applied {
            self.chrome_applied = crate::ui::chrome::apply_seamless_caption();
        }

        if self.docked {
            self.ui_dock_pill(ui);
            ctx.request_repaint_after(Duration::from_millis(500));
            return;
        }

        // Live Camera viewer: full-takeover surface, no navbar.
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

        let screen = self
            .shared
            .lock()
            .map(|s| s.screen)
            .unwrap_or(Screen::Connect);

        match screen {
            Screen::Connect => crate::ui::screens::connect_screen(self, ui),
            Screen::Browse => {
                // Folders dropped on the window pin to the share.
                let dropped = ctx.input(|i| i.raw.dropped_files.clone());
                for file in &dropped {
                    let path = file.path();
                    if path.exists() {
                        self.add_host_folder(path.to_string_lossy().to_string());
                    }
                }
                let open_camera = crate::ui::chrome::navbar(self, ui);
                crate::ui::grid::library(self, ui);
                match self.view {
                    View::Library => {}
                    View::Host => crate::ui::screens::host_sheet(self, ui),
                    View::Settings => crate::ui::screens::settings_sheet(self, ui),
                }
                if open_camera {
                    self.open_camera_viewer();
                }
            }
        }
        crate::ui::screens::toasts(self, ui);
    }
}

impl AirSliceApp {
    // ---- UI helpers consumed by the ui/ modules ----

    pub(crate) fn toggle_view(&mut self, target: View) {
        self.view = if self.view == target {
            View::Library
        } else {
            target
        };
    }

    pub(crate) fn close_view(&mut self) {
        self.view = View::Library;
        self.ctx.request_repaint();
    }

    pub(crate) fn logo_texture(&mut self) -> eframe::egui::TextureHandle {
        if let Some(handle) = &self.logo {
            return handle.clone();
        }
        let image = image::load_from_memory(include_bytes!("../assets/app-128.png"))
            .expect("bundled app icon")
            .to_rgba8();
        let size = [image.width() as usize, image.height() as usize];
        let texture = self.ctx.load_texture(
            "app-logo",
            eframe::egui::ColorImage::from_rgba_unmultiplied(size, image.as_raw()),
            eframe::egui::TextureOptions::default(),
        );
        self.logo = Some(texture.clone());
        texture
    }

    /// Updater pill next to the navbar buttons (desktop-only concern).
    pub(crate) fn render_update_pill(&mut self, ui: &mut egui::Ui) {
        let state = self
            .shared
            .lock()
            .ok()
            .map(|s| s.update_state.clone())
            .unwrap_or(UpdateUiState::Idle);
        match state {
            UpdateUiState::Available(info) => {
                let height = 26.0;
                let (rect, response) =
                    ui.allocate_exact_size(egui::vec2(170.0, height), egui::Sense::click());
                let painter = ui.painter_at(rect);
                painter.rect_filled(rect, uiw::pill_radius(height), BLUE.gamma_multiply(0.22));
                painter.rect_stroke(
                    rect,
                    uiw::pill_radius(height),
                    egui::Stroke::new(0.5, BLUE),
                    egui::StrokeKind::Inside,
                );
                painter.text(
                    rect.center(),
                    egui::Align2::CENTER_CENTER,
                    format!("Update ready — v{}", info.version),
                    egui::FontId::proportional(T_MICRO),
                    TEXT_1,
                );
                if response.clicked() {
                    self.start_update_download();
                }
            }
            UpdateUiState::Downloading => {
                ui.add(egui::Spinner::new().size(14.0));
            }
            _ => {}
        }
    }

    /// Filtered + sorted items for the grid (guest filter pills + sort).
    pub(crate) fn browse_snapshot(&self) -> crate::ui::grid::BrowseSnapshot {
        let state = self.shared.lock().unwrap();
        let items = self.filtered_sorted_items(&state);
        let query = state.search_input.trim().to_string();
        let search_active = state.search_active;
        use crate::ui::grid::BrowseState;
        let state = if let Some(err) = &state.folder_error {
            BrowseState::Error(err.clone())
        } else if state.loading_folder {
            BrowseState::Loading
        } else if state.search_active {
            if items.is_empty()
                && state
                    .search_status
                    .as_deref()
                    .map(|s| s.starts_with("Done"))
                    .unwrap_or(false)
            {
                BrowseState::Empty {
                    message: if let Some(kind) = &state.search_kind {
                        // Guest filterNoMatches (app.js 3606): type-only
                        // searches name the filter, not an empty query.
                        let label = match kind.as_str() {
                            "video" => "Videos",
                            "photo" => "Photos",
                            "audio" => "Audio",
                            _ => "Media",
                        };
                        format!("No {label} found")
                    } else {
                        format!("No files matching \"{query}\"")
                    },
                }
            } else {
                BrowseState::Searching {
                    status: state.search_status.clone(),
                }
            }
        } else if items.is_empty() {
            BrowseState::Empty {
                message: "This folder is empty".to_string(),
            }
        } else {
            BrowseState::Ready
        };
        crate::ui::grid::BrowseSnapshot {
            state,
            items,
            search_active,
        }
    }

    pub(crate) fn filtered_sorted_items(&self, state: &AppShared) -> Vec<FileItem> {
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
                4 => item.is_directory,
                _ => true,
            });
        }
        // Folders first, then the chosen sort.
        items.sort_by(|a, b| {
            if a.is_directory != b.is_directory {
                return if b.is_directory {
                    std::cmp::Ordering::Greater
                } else {
                    std::cmp::Ordering::Less
                };
            }
            let ordering = match self.sort_mode {
                // The phone formats dates consistently, so the display string
                // orders chronologically.
                1 => a.formatted_date.cmp(&b.formatted_date),
                2 => b.size_bytes.cmp(&a.size_bytes),
                _ => a.name.to_lowercase().cmp(&b.name.to_lowercase()),
            };
            if self.sort_asc {
                ordering
            } else {
                ordering.reverse()
            }
        });
        items
    }

    pub(crate) fn is_selected(&self, path: &str) -> bool {
        self.selection.contains(path)
    }

    pub(crate) fn toggle_selection(&mut self, path: &str) {
        if std::env::var_os("AIRSLICE_DEBUG_CLICKS").is_some() {
            eprintln!("[debug-clicks] toggle_selection {}", path);
        }
        if !self.selection.remove(path) {
            self.selection.insert(path.to_string());
        }
        self.ctx.request_repaint();
    }

    pub(crate) fn clear_selection(&mut self) {
        self.selection.clear();
        self.ctx.request_repaint();
    }

    pub(crate) fn selection_count(&self) -> usize {
        self.selection.len()
    }

    pub(crate) fn select_all_selectable(&mut self) {
        let selected_now = self.shared.lock().ok().map(|s| {
            let items = if s.search_active {
                s.search_results.clone()
            } else {
                s.items.clone()
            };
            items
                .iter()
                .filter(|i| !i.is_directory)
                .map(|i| i.path.clone())
                .collect::<Vec<_>>()
        });
        let already_all = selected_now
            .as_ref()
            .map(|paths| paths.iter().all(|p| self.selection.contains(p)));
        match (selected_now, already_all) {
            (Some(paths), Some(true)) => {
                for p in paths {
                    self.selection.remove(&p);
                }
            }
            (Some(paths), _) => {
                for p in paths {
                    self.selection.insert(p);
                }
            }
            _ => {}
        }
        self.ctx.request_repaint();
    }

    pub(crate) fn selected_paths(&self) -> Vec<String> {
        self.selection.iter().cloned().collect()
    }

    /// Total byte size of the current selection (guest .batch-size shows the
    /// sum next to the count; directories contribute 0).
    pub(crate) fn selection_size_bytes(&self) -> u64 {
        let state = self.shared.lock().ok();
        let items = state.as_ref().map(|s| {
            if s.search_active {
                &s.search_results
            } else {
                &s.items
            }
        });
        items
            .map(|items| {
                items
                    .iter()
                    .filter(|i| self.selection.contains(&i.path))
                    .map(|i| i.size_bytes)
                    .sum()
            })
            .unwrap_or(0)
    }

    /// Guest formatBytes (app.js 4009): B..TB, one decimal.
    pub(crate) fn format_bytes(size: u64) -> String {
        if size == 0 {
            return "0 B".to_string();
        }
        const UNITS: [&str; 5] = ["B", "KB", "MB", "GB", "TB"];
        let index = (size as f64).log(1024.0).floor() as usize;
        let index = index.min(UNITS.len() - 1);
        format!(
            "{:.1} {}",
            size as f64 / 1024f64.powi(index as i32),
            UNITS[index]
        )
    }

    pub(crate) fn thumbnail_for(&mut self, item: &FileItem) -> Option<eframe::egui::TextureHandle> {
        let cookie = self.shared.lock().ok().and_then(|s| {
            s.client
                .as_ref()
                .map(|c| (c.thumbnail_url(&item.path), c.session_cookie()))
        });
        let (url, cookie) = cookie?;
        self.thumbs.get(&self.ctx, &url, cookie.as_deref()).cloned()
    }

    pub(crate) fn resume_hairline_for(&self, item: &FileItem) -> Option<f32> {
        let base_url = self
            .shared
            .lock()
            .ok()
            .and_then(|s| s.client.as_ref().map(|c| c.base_url.clone()))?;
        self.resume.hairline(&base_url, &item.path)
    }

    pub(crate) fn zip_url_for(&self, paths: &[String]) -> String {
        self.shared
            .lock()
            .ok()
            .and_then(|s| s.client.as_ref().map(|c| c.zip_url(paths)))
            .unwrap_or_default()
    }

    pub(crate) fn download_file(&mut self, item: &FileItem) {
        let url = self
            .shared
            .lock()
            .ok()
            .and_then(|s| s.client.as_ref().map(|c| c.download_url(&item.path)))
            .unwrap_or_default();
        self.open_url(&url);
    }

    pub(crate) fn copy_text(&self, ui: &egui::Ui, text: String) {
        ui.ctx().copy_text(text);
        self.set_status("Copied to clipboard");
    }

    pub(crate) fn direct_link_for(&self, item: &FileItem) -> Option<String> {
        self.shared.lock().ok().and_then(|s| {
            s.client
                .as_ref()
                .map(|c| c.media_url(&item.path, item.is_media_video))
        })
    }

    pub(crate) fn zip_download_for(&self, path: &str) {
        let url = self.zip_url_for(&[path.to_string()]);
        self.open_url(&url);
    }

    pub(crate) fn open_url(&self, url: &str) {
        if !url.is_empty() {
            open_in_browser(url);
            self.set_status("Preparing download…");
        }
    }

    pub(crate) fn download_current_folder(&mut self) {
        let target = self.shared.lock().ok().and_then(|s| s.current_path.clone());
        let url = self.zip_url_for(&target.into_iter().collect::<Vec<_>>());
        self.open_url(&url);
    }

    pub(crate) fn refresh_current_folder(&mut self) {
        let target = self.shared.lock().ok().and_then(|s| s.current_path.clone());
        self.load_folder(target);
    }

    /// Resume pill above the grid when a video was last played here.
    pub(crate) fn render_resume_pill(&mut self, ui: &mut egui::Ui) {
        let entry = self
            .resume
            .last_played()
            .filter(|(_, e)| e.position_sec >= 5.0);
        if let Some((key, entry)) = entry {
            let height = 30.0;
            let (rect, response) =
                ui.allocate_exact_size(egui::vec2(220.0, height), egui::Sense::click());
            let painter = ui.painter_at(rect);
            painter.rect_filled(rect, uiw::pill_radius(height), WHITE);
            // The pill is a fixed 220pt: clip the title so "Resume … at 0:12"
            // never spills past the pill ends (painter.text doesn't clip).
            let clock = ResumeStore::fmt_clock(entry.position_sec);
            let mut title = entry.title.clone();
            let budget = 20;
            if title.chars().count() > budget {
                title = title.chars().take(budget).collect::<String>() + "…";
            }
            painter.text(
                rect.center(),
                egui::Align2::CENTER_CENTER,
                format!("Resume {title} at {clock}"),
                egui::FontId::proportional(T_MICRO),
                INK,
            );
            if response.clicked() {
                self.resume_last(key);
            }
        }
    }

    // ---- Docked pill ("dynamic island", top or right edge) ----

    pub(crate) fn ui_dock_pill(&mut self, ui: &mut egui::Ui) {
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
                .corner_radius(egui::CornerRadius::same(u8::MAX))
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
                    uiw::paint_ring(
                        p,
                        egui::pos2(center.x, rect.top() + 26.0),
                        9.0,
                        fraction,
                        WHITE,
                    );
                    p.text(
                        egui::pos2(center.x, rect.top() + 52.0),
                        egui::Align2::CENTER_CENTER,
                        &format!("{}", ResumeStore::fmt_clock(status.time_pos)),
                        egui::FontId::proportional(10.5),
                        TEXT_2,
                    );
                    p.text(
                        egui::pos2(center.x, center.y + 6.0),
                        egui::Align2::CENTER_CENTER,
                        "AirSlice",
                        egui::FontId::proportional(11.0),
                        TEXT_1,
                    );
                    let icon = if status.paused {
                        UiIcon::Play
                    } else {
                        UiIcon::Pause
                    };
                    UiIcon::draw(
                        icon,
                        p,
                        egui::pos2(center.x, rect.bottom() - 26.0),
                        16.0,
                        GREEN,
                    );
                } else {
                    uiw::paint_ring(
                        p,
                        egui::pos2(rect.left() + 20.0, center.y),
                        9.0,
                        fraction,
                        WHITE,
                    );
                    p.text(
                        egui::pos2(rect.left() + 36.0, center.y),
                        egui::Align2::LEFT_CENTER,
                        title,
                        egui::FontId::proportional(11.5),
                        TEXT_1,
                    );
                    p.text(
                        egui::pos2(rect.right() - 14.0, center.y),
                        egui::Align2::RIGHT_CENTER,
                        &ResumeStore::fmt_clock(status.time_pos),
                        egui::FontId::proportional(11.0),
                        TEXT_2,
                    );
                }
            } else {
                if vertical {
                    p.circle_filled(
                        egui::pos2(center.x, rect.top() + 26.0),
                        4.0,
                        if hosting { GREEN } else { TEXT_3 },
                    );
                    p.text(
                        egui::pos2(center.x, center.y),
                        egui::Align2::CENTER_CENTER,
                        "AirSlice",
                        egui::FontId::proportional(11.0),
                        TEXT_1,
                    );
                } else {
                    p.circle_filled(
                        egui::pos2(rect.left() + 18.0, center.y),
                        4.0,
                        if hosting { GREEN } else { TEXT_3 },
                    );
                    p.text(
                        egui::pos2(rect.left() + 30.0, center.y),
                        egui::Align2::LEFT_CENTER,
                        "AirSlice",
                        egui::FontId::proportional(11.5),
                        TEXT_1,
                    );
                }
            }
        });
    }

    // ---- Host sheet body ("Share from This PC") ----

    pub(crate) fn ui_host_body(&mut self, ui: &mut egui::Ui) {
        let hosting = self.host.as_ref().map(|h| h.is_running()).unwrap_or(false);
        let stats = self.host.as_ref().map(|h| h.stats());
        let endpoint = self.host.as_ref().and_then(|h| h.endpoint());

        egui::ScrollArea::vertical()
            .auto_shrink(false)
            .max_height(420.0)
            .show(ui, |ui| {
                // Status row.
                ui.horizontal(|ui| {
                    let (platter, _) =
                        ui.allocate_exact_size(egui::vec2(52.0, 52.0), egui::Sense::hover());
                    ui.painter().rect_filled(platter, 14.0, GREEN.gamma_multiply(0.16));
                    UiIcon::draw(UiIcon::Monitor, ui.painter(), platter.center(), 26.0, GREEN);
                    ui.vertical(|ui| {
                        ui.horizontal(|ui| {
                            ui.label(egui::RichText::new("Share from This PC").size(17.0).strong().color(TEXT_1));
                            let (badge, color) = if hosting {
                                ("HOSTING ACTIVE", GREEN)
                            } else {
                                ("STOPPED", TEXT_3)
                            };
                            ui.label(
                                egui::RichText::new(badge)
                                    .size(T_TINY)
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
                            .size(T_MICRO)
                            .color(TEXT_2),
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
                                        .size(T_TINY)
                                        .color(TEXT_3),
                                    );
                                }
                            }
                        }
                    });
                });
                ui.add_space(10.0);

                // Scope notice.
                let count = self.settings.host_folders.len();
                let hint = match count {
                    0 => "0 folders shared: nothing is exposed yet. Pin a folder below (or drag one onto this window) — full drive access stays blocked.".to_string(),
                    1 => format!("1 folder shared ({}): guests land straight inside it — zero extra hops.", self.settings.host_folders[0]),
                    n => format!("{n} folders shared: the virtual root lists exactly these pinned folders; anything outside them is rejected."),
                };
                egui::Frame::default()
                    .fill(SURFACE_DEEP)
                    .stroke(egui::Stroke::new(0.5, HAIRLINE))
                    .corner_radius(egui::CornerRadius::same(12))
                    .inner_margin(egui::Margin::symmetric(14, 10))
                    .show(ui, |ui| {
                        ui.label(egui::RichText::new(hint).size(T_MICRO).color(TEXT_2));
                    });
                ui.add_space(10.0);

                // Folder rows.
                for index in 0..self.settings.host_folders.len() {
                    let path = self.settings.host_folders[index].clone();
                    let name = std::path::Path::new(&path)
                        .file_name()
                        .map(|n| n.to_string_lossy().to_string())
                        .unwrap_or_else(|| path.clone());
                    let remove = egui::Frame::default()
                        .fill(SURFACE_1)
                        .stroke(egui::Stroke::new(0.5, HAIRLINE))
                        .corner_radius(egui::CornerRadius::same(12))
                        .inner_margin(egui::Margin::symmetric(14, 8))
                        .show(ui, |ui| {
                            ui.horizontal(|ui| {
                                let (chip, _) = ui.allocate_exact_size(egui::vec2(30.0, 30.0), egui::Sense::hover());
                                ui.painter().rect_filled(chip, 9.0, BLUE.gamma_multiply(0.15));
                                UiIcon::draw(UiIcon::Folder, ui.painter(), chip.center(), 16.0, BLUE);
                                ui.vertical(|ui| {
                                    ui.label(egui::RichText::new(name).size(T_BODY).strong().color(TEXT_1));
                                    ui.label(egui::RichText::new(&path).size(T_TINY).color(TEXT_2));
                                });
                                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                    if uiw::ghost_button(ui, "Remove", 26.0) {
                                        self.remove_host_folder(index);
                                    }
                                });
                            });
                        });
                    let _ = remove;
                    ui.add_space(6.0);
                }
                ui.add_space(8.0);

                // Add folder input.
                ui.horizontal(|ui| {
                    let input_width = (ui.available_width() - 130.0).clamp(200.0, 520.0);
                    let saved = ui.visuals().clone();
                    {
                        let v = ui.visuals_mut();
                        for w in [&mut v.widgets.inactive, &mut v.widgets.hovered, &mut v.widgets.active] {
                            w.bg_fill = SURFACE_DEEP;
                            w.bg_stroke = egui::Stroke::new(0.5, HAIRLINE);
                            w.fg_stroke = egui::Stroke::new(1.0, TEXT_1);
                            w.corner_radius = uiw::pill_radius(32.0);
                        }
                    }
                    ui.add_sized(
                        [input_width, 32.0],
                        egui::TextEdit::singleline(&mut self.host_path_input)
                            .hint_text(r"C:\Users\you\Videos  (or drag the folder here)"),
                    );
                    *ui.visuals_mut() = saved;
                    if uiw::ghost_button(ui, "+ Add Folder", 32.0) {
                        let path = self.host_path_input.clone();
                        self.add_host_folder(path);
                    }
                });

                ui.add_space(16.0);

                // Visibility.
                ui.label(egui::RichText::new("Sharing visibility").size(14.0).strong().color(TEXT_1));
                ui.label(
                    egui::RichText::new(if self.settings.host_public {
                        "Public · discoverable — announces on the local network so AirSlice peers list this PC."
                    } else {
                        "Private · unlisted — zero discovery packets; guests connect by address + passphrase."
                    })
                    .size(T_MICRO)
                    .color(TEXT_2),
                );
                ui.add_space(6.0);
                ui.horizontal(|ui| {
                    let selected = if self.settings.host_public { 0 } else { 1 };
                    if let Some(picked) = uiw::sort_segmented(ui, &["Public", "Private"], selected) {
                        let wants_public = picked == 0;
                        if wants_public != self.settings.host_public {
                            self.toggle_visibility();
                        }
                    }
                });
                if !self.settings.host_public {
                    ui.add_space(6.0);
                    ui.horizontal(|ui| {
                        ui.label(egui::RichText::new("Passphrase").size(T_MICRO).color(TEXT_2));
                        ui.label(
                            egui::RichText::new(if self.settings.host_key.is_empty() { "—".to_string() } else { self.settings.host_key.clone() })
                                .size(T_BODY)
                                .strong()
                                .color(AMBER),
                        );
                        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                            if uiw::ghost_button(ui, "Regenerate", 26.0) {
                                self.settings.host_key = Settings::generate_key();
                                if self.host.is_some() {
                                    if let Some(engine) = self.host.take() {
                                        engine.stop();
                                    }
                                    let _ = self.start_host();
                                }
                                self.settings.save();
                            }
                        });
                    });
                    ui.label(
                        egui::RichText::new("Guests open the endpoint in any browser and enter this passphrase, or type it as the PIN in the AirSlice desktop client.")
                            .size(T_TINY)
                            .color(TEXT_3),
                    );
                }

                ui.add_space(14.0);

                // Port + auto start.
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(egui::RichText::new("Port").size(T_BODY).strong().color(TEXT_1));
                        ui.label(
                            egui::RichText::new("Guests browse http://<this-pc-ip>:<port> — change if 8080 is taken.")
                                .size(T_TINY)
                                .color(TEXT_2),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if ui
                            .add_sized([90.0, 26.0], egui::TextEdit::singleline(&mut self.port_input))
                            .lost_focus()
                            && ui.input(|i| i.key_pressed(egui::Key::Enter))
                        {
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
                    });
                });
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(egui::RichText::new("Start hosting automatically on launch").size(T_BODY).strong().color(TEXT_1));
                        ui.label(
                            egui::RichText::new("The share comes back up with the app — no clicks needed.")
                                .size(T_TINY)
                                .color(TEXT_2),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        let mut on = self.settings.host_auto_start;
                        if uiw::toggle_switch(ui, &mut on).changed() {
                            self.settings.host_auto_start = on;
                            self.settings.save();
                        }
                    });
                });

                ui.add_space(14.0);
            });

        // Start / stop hosting CTA — pinned below the scroll area so the
        // sheet's primary action is visible without scrolling (the scrollable
        // body is capped at 420px and the CTA used to sit under the fold).
        let label = if hosting { "Stop Hosting" } else { "Start Hosting" };
        if hosting {
            if uiw::secondary_button(ui, label, 44.0) {
                self.stop_host();
            }
        } else if uiw::primary_blue_button(ui, label, 44.0) {
            if let Err(err) = self.start_host() {
                self.set_status(err);
            } else {
                let port = self.host.as_ref().map(|h| h.port()).unwrap_or_default();
                let count = self.settings.host_folders.len();
                self.set_status(format!("Hosting {count} folders on port {port}"));
            }
        }
    }

    // ---- Settings sheet body ----

    pub(crate) fn ui_settings_body(&mut self, ui: &mut egui::Ui) {
        egui::ScrollArea::vertical()
            .auto_shrink(false)
            .max_height(420.0)
            .show(ui, |ui| {
                // Engine.
                ui.label(egui::RichText::new("ENGINE").size(T_TINY).strong().color(TEXT_3));
                ui.add_space(6.0);
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(egui::RichText::new("Hardware video decoding (D3D11VA / NVDEC)").size(T_BODY).strong().color(TEXT_1));
                        ui.label(
                            egui::RichText::new("Zero-copy GPU pipeline for 4K HEVC / AV1; applies to the next stream you open.")
                                .size(T_TINY)
                                .color(TEXT_2),
                        );
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        let mut on = self.settings.hardware_decode;
                        if uiw::toggle_switch(ui, &mut on).changed() {
                            self.settings.hardware_decode = on;
                            self.save_settings();
                        }
                    });
                });
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(egui::RichText::new("Default volume").size(T_BODY).strong().color(TEXT_1));
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        let slider = egui::Slider::new(&mut self.volume, 0.0..=1.0).show_value(false);
                        if ui.add(slider).changed() {
                            self.save_settings();
                        }
                    });
                });

                ui.add_space(14.0);
                ui.label(egui::RichText::new("WINDOW").size(T_TINY).strong().color(TEXT_3));
                ui.add_space(6.0);
                ui.horizontal(|ui| {
                    ui.vertical(|ui| {
                        ui.label(egui::RichText::new("Docked pill position").size(T_BODY).strong().color(TEXT_1));
                        ui.label(egui::RichText::new("Where the minimized pill sits while media plays.").size(T_TINY).color(TEXT_2));
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        let selected = if self.settings.dock_top() { 0 } else { 1 };
                        if let Some(picked) = uiw::sort_segmented(ui, &["Top island", "Right edge"], selected) {
                            self.settings.dock = if picked == 0 { "top" } else { "right" }.to_string();
                            self.settings.save();
                        }
                    });
                });

                ui.add_space(14.0);
                ui.label(egui::RichText::new("ABOUT").size(T_TINY).strong().color(TEXT_3));
                ui.add_space(6.0);
                ui.horizontal(|ui| {
                    let logo = self.logo_texture();
                    let (rect, _) = ui.allocate_exact_size(egui::vec2(36.0, 36.0), egui::Sense::hover());
                    ui.painter().image(
                        logo.id(),
                        rect,
                        egui::Rect::from_min_max(egui::pos2(0.0, 0.0), egui::pos2(1.0, 1.0)),
                        TEXT_1,
                    );
                    ui.vertical(|ui| {
                        ui.label(egui::RichText::new(format!("AirSlice for Windows v{}", env!("CARGO_PKG_VERSION"))).size(T_BODY).strong().color(TEXT_1));
                        ui.label(egui::RichText::new("Pure Rust client · bundled mpv · zero telemetry").size(T_TINY).color(TEXT_2));
                    });
                    ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                        if uiw::ghost_button(ui, "GitHub releases", 30.0) {
                            self.open_url("https://github.com/Abasing/AirSlice/releases");
                        }
                    });
                });
            });
    }
}

impl Drop for AirSliceApp {
    fn drop(&mut self) {
        if let Some(player) = self.player.as_mut() {
            player.stop();
        }
        self.save_settings();
        // Stopping the fake servers happens here too — dropping the handle
        // is what stops them, so the field must stay alive until shutdown.
        drop(self.fake_phone.take());
        if let Some(engine) = self.host.take() {
            engine.stop();
        }
    }
}

/// Transport label for the connection badge (guest app.js 1233-1240).
pub(crate) fn pretty_connection(mode: &str) -> &'static str {
    match mode {
        "HOTSPOT_DIRECT" => "Hotspot",
        "USB_TETHERING" => "USB Tethering",
        "PC_HOST" => "PC share",
        _ => "Wi-Fi Router",
    }
}
