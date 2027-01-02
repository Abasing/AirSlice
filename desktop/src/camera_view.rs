// Live Camera viewer: the full-screen egui surface that renders the decoded
// camera feed edge-to-edge on a true black stage.
//
// Layout modes: Fit (letterbox, default) and Fill (center-crop). The phone
// reports a clockwise rotation so the image stays upright; mirroring is a
// render-time transform — the stream itself is never re-encoded. The mirror
// state is owned by the phone (welcome/stream-start carry `mirrorPreview`,
// and both ends' Flip buttons broadcast), so flipping on either device keeps
// the desktop view in sync.
//
// Controls fade in on mouse movement and hide again after a few idle seconds;
// keyboard: F11 fullscreen, Esc exit, M mirror, F fit/fill, Space pause.

use crate::camera::{CameraPhase, CameraStats, LiveCameraClient};
use crate::ui::tokens::*;
use eframe::egui;
use egui::{Color32, Mesh, Pos2, Rect, Sense, Shape, TextureHandle, TextureOptions, Ui, Vec2};
use std::time::{Duration, Instant};

const CONTROLS_HIDE_AFTER: Duration = Duration::from_secs(3);
const ACCENT_LIVE: Color32 = Color32::from_rgb(255, 69, 58);

/// One dock button, decoupled from rendering so the row-wrap logic can lay
/// the pills out before any of them is drawn.
#[derive(Clone, Copy)]
enum CamAction {
    Record,
    Mirror,
    Fit,
    Pause,
    Torch,
    SwitchCam,
    Quality,
    Full,
    RotReset,
    Rotate,
    Disconnect,
}

/// Compact pill button for the viewer's overlay controls. Returns true when
/// clicked.
fn pill(ui: &mut Ui, label: &str) -> bool {
    pill_accent(ui, label, false)
}

/// Pill with an accent variant (red outline while a recording is live).
fn pill_accent(ui: &mut Ui, label: &str, accent: bool) -> bool {
    let (fill, stroke) = if accent {
        (
            Color32::from_rgba_unmultiplied(120, 20, 20, 190),
            egui::Stroke::new(1.0_f32, ACCENT_LIVE),
        )
    } else {
        (
            Color32::from_rgba_unmultiplied(28, 28, 30, 190),
            egui::Stroke::new(1.0_f32, HAIRLINE_STRONG),
        )
    };
    ui.add(
        egui::Button::new(egui::RichText::new(label).size(11.5).strong().color(TEXT_1))
            .fill(fill)
            .stroke(stroke)
            .corner_radius(egui::CornerRadius::same((18.0) as u8))
            .min_size(egui::vec2(0.0, 26.0)),
    )
    .clicked()
}

/// Per-session viewer state (persists while the viewer is open).
pub struct CameraView {
    pub client: LiveCameraClient,
    pub fit_mode: FitMode,
    pub paused: bool,
    pub fullscreen: bool,
    /// User-applied rotation offset (90° steps) on top of the phone's
    /// reported rotation — the manual escape hatch when a device's tilt
    /// mapping is ever wrong.
    pub rotation_offset: u32,
    /// Reconnect parameters so a failed session can be retried in one click.
    base_url: String,
    cookie: Option<String>,
    egui_ctx: egui::Context,
    texture: Option<TextureHandle>,
    texture_size: [usize; 2],
    last_mouse_move: Instant,
    pub(crate) controls_visible: bool,
    picking_quality: bool,
    /// One-shot toast when a recording file is finished (path, shown-since).
    recording_toast: Option<(String, Instant)>,
    /// The on-screen video rect from the last frame, so overlay controls
    /// anchor to the video stage instead of the window edge.
    pub(crate) stage_rect: Option<Rect>,
}

#[derive(Clone, Copy, PartialEq)]
pub enum FitMode {
    /// Letterbox: whole image visible, black bars where needed.
    Fit,
    /// Fill: image covers the viewport, edges cropped.
    Fill,
}

/// Texture-corner labels for the rotation mapping below.
#[derive(Clone, Copy, PartialEq, Debug)]
enum Corner {
    Tl,
    Tr,
    Bl,
    Br,
}

impl Corner {
    fn uv(self) -> Pos2 {
        match self {
            Corner::Tl => Pos2::new(0.0, 0.0),
            Corner::Tr => Pos2::new(1.0, 0.0),
            Corner::Bl => Pos2::new(0.0, 1.0),
            Corner::Br => Pos2::new(1.0, 1.0),
        }
    }
}

/// Which texture corner each display corner samples, in the fixed display
/// order [TL, BL, BR, TR], for a clockwise rotation of the source image.
///
/// Derivation for 90° CW: the source's top-left ends up at the display's
/// top-right, its bottom-left at the display's top-left, and so on.
fn corner_map(rotation: u32) -> [Corner; 4] {
    match rotation {
        90 => [Corner::Bl, Corner::Br, Corner::Tr, Corner::Tl],
        180 => [Corner::Br, Corner::Tr, Corner::Tl, Corner::Bl],
        270 => [Corner::Tr, Corner::Tl, Corner::Bl, Corner::Br],
        _ => [Corner::Tl, Corner::Bl, Corner::Br, Corner::Tr],
    }
}

impl CameraView {
    pub fn new(base_url: &str, cookie: Option<&str>, ctx: egui::Context) -> Self {
        Self {
            client: LiveCameraClient::start(base_url, cookie, ctx.clone()),
            fit_mode: FitMode::Fit,
            paused: false,
            fullscreen: false,
            rotation_offset: 0,
            base_url: base_url.to_string(),
            cookie: cookie.map(|c| c.to_string()),
            egui_ctx: ctx,
            texture: None,
            texture_size: [0, 0],
            stage_rect: None,
            last_mouse_move: Instant::now() - CONTROLS_HIDE_AFTER,
            controls_visible: true,
            picking_quality: false,
            recording_toast: None,
        }
    }

    /// Test scaffolding: viewer around a caller-supplied client (used with
    /// `LiveCameraClient::new_detached` so render tests are deterministic).
    #[cfg(test)]
    fn with_client(client: LiveCameraClient, ctx: egui::Context) -> Self {
        Self {
            client,
            fit_mode: FitMode::Fit,
            paused: false,
            fullscreen: false,
            rotation_offset: 0,
            base_url: String::new(),
            cookie: None,
            egui_ctx: ctx,
            texture: None,
            texture_size: [0, 0],
            stage_rect: None,
            last_mouse_move: Instant::now() - CONTROLS_HIDE_AFTER,
            controls_visible: true,
            picking_quality: false,
            recording_toast: None,
        }
    }

    /// Draws the viewer as the whole central panel. Returns true when the
    /// user wants to leave the viewer.
    pub fn show(&mut self, ui: &mut egui::Ui) -> bool {
        let ctx = ui.ctx();
        let _ = ctx;
        let mut leave = false;

        // Keyboard shortcuts (viewer-only, so they cannot interfere with the
        // rest of the app).
        ctx.input(|i| {
            if i.key_pressed(egui::Key::Escape) {
                if self.picking_quality {
                    self.picking_quality = false;
                } else if self.fullscreen {
                    self.fullscreen = false;
                    ctx.send_viewport_cmd(egui::ViewportCommand::Fullscreen(false));
                } else {
                    leave = true;
                }
            }
            if i.key_pressed(egui::Key::F11) {
                self.toggle_fullscreen(ctx);
            }
            if i.key_pressed(egui::Key::M) {
                self.client.toggle_mirror();
            }
            if i.key_pressed(egui::Key::F) {
                self.fit_mode = match self.fit_mode {
                    FitMode::Fit => FitMode::Fill,
                    FitMode::Fill => FitMode::Fit,
                };
            }
            if i.key_pressed(egui::Key::Space) {
                self.paused = !self.paused;
            }
            if i.key_pressed(egui::Key::R) {
                self.rotation_offset = (self.rotation_offset + 90) % 360;
            }
            if i.key_pressed(egui::Key::C) {
                self.client.toggle_recording();
            }
            if i.key_pressed(egui::Key::S) {
                self.client.switch_camera();
            }
        });

        // Mouse activity reveals the controls.
        let pointer_moved = ctx.input(|i| {
            i.pointer.velocity().length() > 0.5
                || i.pointer.any_click()
                || i.pointer.any_pressed()
                || i.pointer.any_released()
        });
        if pointer_moved {
            self.last_mouse_move = Instant::now();
        }
        self.controls_visible = self.last_mouse_move.elapsed() < CONTROLS_HIDE_AFTER;

        // A finished recording surfaces as a short toast (file path).
        if let Some((_, at)) = &self.recording_toast {
            if at.elapsed() > Duration::from_secs(8) {
                self.recording_toast = None;
            }
        }
        if let Some(path) = self.client.take_last_recording() {
            self.recording_toast = Some((path, Instant::now()));
        }

        // The decoder thread nudges repaints per frame; this keeps stats and
        // the auto-hiding timer fresh when it is idle.
        ctx.request_repaint_after(Duration::from_millis(120));

        let panel = egui::CentralPanel::default().frame(
            egui::Frame::default()
                .fill(BG_OLED)
                .inner_margin(egui::Margin::same(0)),
        );
        panel.show(ui, |ui| {
            let available = ui.available_rect_before_wrap();
            let phase = self.client.phase();

            match phase {
                CameraPhase::Streaming => self.paint_stream(ui, available),
                CameraPhase::Failed(ref error) => {
                    self.paint_failure(ui, available, error);
                }
                CameraPhase::WaitingForPhone => self.paint_message(
                    ui,
                    available,
                    "Live Camera is off",
                    "Tap Start Live Camera in the AirSlice app on your phone.",
                    AMBER,
                ),
                CameraPhase::Reconnecting => {
                    let detail = self.client.last_error();
                    self.paint_message_detail(
                        ui,
                        available,
                        "Reconnecting…",
                        "The camera link dropped. Retrying automatically.",
                        if detail.is_empty() {
                            None
                        } else {
                            Some(detail)
                        },
                        AMBER,
                    );
                }
                CameraPhase::Connecting | CameraPhase::SessionUp => {
                    let (title, hint) = if phase == CameraPhase::Connecting {
                        ("Connecting…", "Asking the phone for the camera stream.")
                    } else {
                        ("Starting the stream…", "Negotiating camera settings.")
                    };
                    let detail = self.client.last_error();
                    self.paint_message_detail(
                        ui,
                        available,
                        title,
                        hint,
                        if detail.is_empty() {
                            None
                        } else {
                            Some(detail)
                        },
                        TEXT_2,
                    );
                }
                CameraPhase::Stopped => {
                    leave = true;
                }
            }

            if self.controls_visible && phase != CameraPhase::Stopped {
                self.paint_controls(ui, available);
                self.paint_recording_toast(ui);
            }
        });

        leave
    }

    fn toggle_fullscreen(&mut self, ctx: &egui::Context) {
        self.fullscreen = !self.fullscreen;
        ctx.send_viewport_cmd(egui::ViewportCommand::Fullscreen(self.fullscreen));
    }

    // ---------------------------------------------------------------------

    fn paint_stream(&mut self, ui: &mut Ui, available: Rect) {
        let Some(frame) = self.client.latest_frame() else {
            self.paint_message(
                ui,
                available,
                "Starting the stream…",
                "Waiting for the first frame.",
                TEXT_2,
            );
            return;
        };

        // Upload the newest frame into the GPU texture: allocate once per
        // size, then update in place (no per-frame allocation).
        if self.texture.is_none() || self.texture_size != [frame.width, frame.height] {
            let image = egui::ColorImage::from_rgb([frame.width, frame.height], &frame.rgb);
            self.texture = Some(ui.ctx().load_texture(
                "live-camera-frame",
                image,
                TextureOptions::LINEAR,
            ));
            self.texture_size = [frame.width, frame.height];
        } else if !self.paused {
            if let Some(texture) = self.texture.as_mut() {
                texture.set(
                    egui::ColorImage::from_rgb([frame.width, frame.height], &frame.rgb),
                    TextureOptions::LINEAR,
                );
            }
        }
        let Some(texture) = self.texture.as_ref() else {
            return;
        };

        let rotation = (self.client.rotation() + self.rotation_offset) % 360;
        let size = texture.size_vec2();
        let rotated = matches!(rotation, 90 | 270);
        let image_w = if rotated { size.y } else { size.x };
        let image_h = if rotated { size.x } else { size.y };

        // Fit or Fill against the viewport, preserving aspect (never stretch).
        let scale = match self.fit_mode {
            FitMode::Fit => (available.width() / image_w).min(available.height() / image_h),
            FitMode::Fill => (available.width() / image_w).max(available.height() / image_h),
        };
        let draw_w = image_w * scale;
        let draw_h = image_h * scale;
        let min = Pos2::new(
            available.center().x - draw_w / 2.0,
            available.center().y - draw_h / 2.0,
        );
        let rect = Rect::from_min_size(min, Vec2::new(draw_w, draw_h));
        self.stage_rect = Some(rect);

        // Display corners in the fixed order the mapping uses.
        let display = [
            rect.left_top(),
            Pos2::new(rect.left(), rect.bottom()),
            rect.right_bottom(),
            Pos2::new(rect.right(), rect.top()),
        ];
        let mut uvs: [Pos2; 4] = corner_map(rotation % 360).map(|c| c.uv());
        if self.client.mirror() {
            // Horizontal flip of the final image: swap left/right corners.
            uvs.swap(0, 3);
            uvs.swap(1, 2);
        }

        let mut mesh = Mesh::default();
        mesh.texture_id = texture.id();
        for (pos, uv) in display.iter().zip(uvs.iter()) {
            mesh.vertices.push(egui::epaint::Vertex {
                pos: *pos,
                uv: *uv,
                color: WHITE,
            });
        }
        mesh.add_triangle(0, 1, 2);
        mesh.add_triangle(0, 2, 3);
        ui.painter().add(Shape::mesh(mesh));
    }

    fn paint_message(
        &self,
        ui: &mut Ui,
        available: Rect,
        title: &str,
        hint: &str,
        accent: Color32,
    ) {
        self.paint_message_detail(ui, available, title, hint, None, accent);
    }

    /// Center message with an optional diagnostic line, so a stuck session
    /// explains itself instead of spinning on a bare "Reconnecting…".
    fn paint_message_detail(
        &self,
        ui: &mut Ui,
        available: Rect,
        title: &str,
        hint: &str,
        detail: Option<String>,
        accent: Color32,
    ) {
        let painter = ui.painter().clone();
        let center = available.center();
        painter.circle_filled(center, 3.5, accent);
        painter.text(
            Pos2::new(center.x, center.y + 26.0),
            egui::Align2::CENTER_CENTER,
            title,
            egui::FontId::proportional(20.0),
            TEXT_1,
        );
        painter.text(
            Pos2::new(center.x, center.y + 52.0),
            egui::Align2::CENTER_CENTER,
            hint,
            egui::FontId::proportional(13.0),
            TEXT_2,
        );
        if let Some(detail) = detail {
            // Long transport errors wrap onto a couple of lines, centered.
            let max_w = (available.width() - 80.0).max(240.0);
            let galley = painter.layout(detail, egui::FontId::proportional(11.5), TEXT_3, max_w);
            let galley_pos = Pos2::new(center.x - galley.size().x / 2.0, center.y + 70.0);
            painter.galley(galley_pos, galley, TEXT_3);
        }
    }

    fn paint_failure(&mut self, ui: &mut Ui, available: Rect, error: &str) {
        self.paint_message(ui, available, "Camera stopped", error, RED);
        // Retry affordance sits just below the message.
        let area = egui::Area::new(egui::Id::new("camera-retry"))
            .anchor(egui::Align2::CENTER_CENTER, egui::vec2(0.0, 92.0))
            .order(egui::Order::Foreground);
        area.show(ui.ctx(), |ui| {
            ui.horizontal(|ui| {
                if pill(ui, "Try again") {
                    let base = self.base_url.clone();
                    let cookie = self.cookie.clone();
                    let ctx = self.egui_ctx.clone();
                    self.client = LiveCameraClient::start(&base, cookie.as_deref(), ctx);
                    self.texture = None;
                    self.texture_size = [0, 0];
                }
                if pill(ui, "Back") {
                    self.client.stop();
                }
            });
        });
    }

    fn paint_controls(&mut self, ui: &mut Ui, _available: Rect) {
        let phase = self.client.phase();
        let caps = self.client.capabilities();
        let stats = self.client.stats();
        let facing = self.client.camera_facing();

        // Top-left: LIVE dot + stats.
        self.paint_status_pill(ui, &stats, phase.clone());

        // Bottom control bar: pinned to the VIDEO stage's bottom edge (14pt
        // inside it), not the window — letterboxing must not push it out of
        // the picture. The pill row wraps onto extra lines when the stage is
        // narrower than the row (min window 860pt; 9+ pills don't fit).
        let stage = self.stage_rect.unwrap_or_else(|| {
            ui.ctx()
                .input(|i| i.raw.screen_rect.unwrap_or(Rect::NOTHING))
        });
        let dock_pos = Pos2::new(
            stage.center().x,
            (stage.bottom() - 14.0).max(stage.top() + 40.0),
        );

        // The action list, computed up front so the row wrap can balance it.
        let recording = self.client.recording_active();
        let rec_label = match self.client.recording_started_at() {
            Some(at) if recording => {
                let secs = at.elapsed().as_secs();
                format!("● Rec {:02}:{:02}", secs / 60, secs % 60)
            }
            _ if recording => "● Rec…".to_string(),
            _ => "Record".to_string(),
        };
        let mut actions: Vec<(String, bool, CamAction)> = vec![
            (rec_label, true, CamAction::Record),
            (
                if self.client.mirror() {
                    "Mirror ✓".to_string()
                } else {
                    "Mirror".to_string()
                },
                false,
                CamAction::Mirror,
            ),
            (
                match self.fit_mode {
                    FitMode::Fit => "Fit".to_string(),
                    FitMode::Fill => "Fill".to_string(),
                },
                false,
                CamAction::Fit,
            ),
            (
                if self.paused { "Resume" } else { "Pause" }.to_string(),
                false,
                CamAction::Pause,
            ),
        ];
        if caps.torch_available {
            actions.push((
                if self.client.torch_on() {
                    "Torch ✓".to_string()
                } else {
                    "Torch".to_string()
                },
                false,
                CamAction::Torch,
            ));
        }
        if caps.cameras.len() > 1 {
            actions.push((
                if facing == "front" {
                    "Use back".to_string()
                } else {
                    "Use front".to_string()
                },
                false,
                CamAction::SwitchCam,
            ));
        }
        if !caps.profiles.is_empty() {
            actions.push(("Quality".to_string(), false, CamAction::Quality));
        }
        actions.push((
            if self.fullscreen { "Exit full" } else { "Full" }.to_string(),
            false,
            CamAction::Full,
        ));
        if self.rotation_offset != 0 {
            actions.push((
                format!("↻ {}", self.rotation_offset),
                false,
                CamAction::RotReset,
            ));
        }
        actions.push(("Rotate".to_string(), false, CamAction::Rotate));
        actions.push(("Disconnect".to_string(), false, CamAction::Disconnect));

        // Greedy wrap: rows may span at most the stage width (minus a 24pt
        // gutter each side). Pill estimate: ~6.8pt per char + 30pt chrome.
        let max_row_w = (stage.width() - 48.0).max(320.0);
        let mut rows: Vec<Vec<(String, bool, CamAction)>> = vec![Vec::new()];
        let mut row_w = 28.0; // frame inner margin
        for action in actions {
            let w = action.0.chars().count() as f32 * 6.8 + 30.0 + 8.0;
            if row_w + w > max_row_w && !rows.last().unwrap().is_empty() {
                rows.push(Vec::new());
                row_w = 28.0;
            }
            row_w += w;
            rows.last_mut().unwrap().push(action);
        }
        let row_count = rows.len();

        let bar = egui::Area::new(egui::Id::new("camera-controls"))
            .pivot(egui::Align2::CENTER_BOTTOM)
            .fixed_pos(dock_pos)
            .order(egui::Order::Foreground);
        bar.show(ui.ctx(), |ui| {
            egui::Frame::default()
                .fill(Color32::from_rgba_unmultiplied(10, 10, 12, 210))
                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE_STRONG))
                .corner_radius(egui::CornerRadius::same((26.0) as u8))
                .inner_margin(egui::Margin::symmetric(14, 8))
                .show(ui, |ui| {
                    ui.style_mut().spacing.item_spacing = egui::vec2(8.0, 6.0);
                    for row in &rows {
                        ui.horizontal_centered(|ui| {
                            for (label, accent, action) in row {
                                let clicked = if *accent {
                                    pill_accent(ui, label, recording)
                                } else {
                                    pill(ui, label)
                                };
                                if clicked {
                                    self.run_cam_action(*action);
                                }
                            }
                        });
                    }
                });
        });

        // Quality / resolution picker above the bar.
        if self.picking_quality {
            let picker_y = (stage.bottom()
                - 14.0
                - (row_count as f32 * 40.0 + 8.0)
                - 8.0)
                .max(stage.top() + 40.0);
            let picker = egui::Area::new(egui::Id::new("camera-quality"))
                .pivot(egui::Align2::CENTER_BOTTOM)
                .fixed_pos(Pos2::new(stage.center().x, picker_y))
                .order(egui::Order::Foreground);
            picker.show(ui.ctx(), |ui| {
                egui::Frame::default()
                    .fill(Color32::from_rgba_unmultiplied(14, 14, 16, 235))
                    .stroke(egui::Stroke::new(1.0_f32, HAIRLINE_STRONG))
                    .corner_radius(egui::CornerRadius::same((16.0) as u8))
                    .inner_margin(egui::Margin::same(12))
                    .show(ui, |ui| {
                        // Bounded height: an unbounded picker inside a
                        // screen-anchored Area can grow past the window top.
                        egui::ScrollArea::vertical()
                            .max_height(320.0)
                            .show(ui, |ui| {
                                ui.set_min_width(280.0);
                                ui.label(
                                    egui::RichText::new("Resolution").size(11.0).color(TEXT_3),
                                );
                                for profile in &caps.profiles {
                                    let selected = profile.id == caps.current_profile;
                                    let label = format!(
                                        "{} · {}×{} @ {}",
                                        profile.label, profile.width, profile.height, profile.fps
                                    );
                                    if ui
                                        .selectable_label(
                                            selected,
                                            egui::RichText::new(label)
                                                .size(13.0)
                                                .color(if selected { TEXT_1 } else { TEXT_2 }),
                                        )
                                        .clicked()
                                    {
                                        self.client.set_profile(&profile.id);
                                    }
                                }
                                ui.add_space(6.0);
                                ui.label(egui::RichText::new("Bitrate").size(11.0).color(TEXT_3));
                                for (id, label) in &caps.qualities {
                                    let selected = *id == caps.current_quality;
                                    if ui
                                        .selectable_label(
                                            selected,
                                            egui::RichText::new(label.clone())
                                                .size(13.0)
                                                .color(if selected { TEXT_1 } else { TEXT_2 }),
                                        )
                                        .clicked()
                                    {
                                        self.client.set_quality(id);
                                    }
                                }
                            });
                    });
            });
        }
    }

    /// Run a dock action; keeps the wrap-layout rendering loop free of
    /// per-action branching.
    fn run_cam_action(&mut self, action: CamAction) {
        match action {
            CamAction::Record => self.client.toggle_recording(),
            CamAction::Mirror => self.client.toggle_mirror(),
            CamAction::Fit => {
                self.fit_mode = match self.fit_mode {
                    FitMode::Fit => FitMode::Fill,
                    FitMode::Fill => FitMode::Fit,
                };
            }
            CamAction::Pause => self.paused = !self.paused,
            CamAction::Torch => self.client.toggle_torch(),
            CamAction::SwitchCam => self.client.switch_camera(),
            CamAction::Quality => self.picking_quality = !self.picking_quality,
            CamAction::Full => {
                self.fullscreen = !self.fullscreen;
                self.egui_ctx
                    .send_viewport_cmd(egui::ViewportCommand::Fullscreen(self.fullscreen));
            }
            CamAction::RotReset => self.rotation_offset = 0,
            CamAction::Rotate => self.rotation_offset = (self.rotation_offset + 90) % 360,
            CamAction::Disconnect => self.client.stop(),
        }
    }

    fn paint_status_pill(&self, ui: &mut Ui, stats: &CameraStats, phase: CameraPhase) {
        let area = egui::Area::new(egui::Id::new("camera-status"))
            .anchor(egui::Align2::LEFT_TOP, egui::vec2(16.0, 16.0))
            .order(egui::Order::Foreground);
        area.show(ui.ctx(), |ui| {
            egui::Frame::default()
                .fill(Color32::from_rgba_unmultiplied(10, 10, 12, 200))
                .stroke(egui::Stroke::new(1.0_f32, HAIRLINE_STRONG))
                .corner_radius(egui::CornerRadius::same((16.0) as u8))
                .inner_margin(egui::Margin::symmetric(10, 5))
                .show(ui, |ui| {
                    ui.horizontal(|ui| {
                        let live = phase == CameraPhase::Streaming;
                        // Recording state outranks the live dot visually.
                        let recording = self.client.recording_active();
                        let dot_color = if recording {
                            ACCENT_LIVE
                        } else if live {
                            ACCENT_LIVE
                        } else {
                            AMBER
                        };
                        let (dot, _) = ui.allocate_exact_size(Vec2::new(8.0, 8.0), Sense::hover());
                        ui.painter().circle_filled(dot.center(), 3.5, dot_color);
                        if recording {
                            ui.label(
                                egui::RichText::new("REC")
                                    .size(11.5)
                                    .strong()
                                    .color(ACCENT_LIVE),
                            );
                            ui.label(egui::RichText::new("·").size(11.5).color(TEXT_3));
                        }
                        let facing = if self.client.camera_facing() == "front" {
                            "front"
                        } else {
                            "back"
                        };
                        let device = &self.client.capabilities().device_name;
                        let text = if live {
                            format!(
                                "LIVE · {device} · {facing} · {:.0} fps · {:.1} Mbps · {:.0} ms",
                                stats.decoded_fps, stats.stream_mbps, stats.rtt_ms
                            )
                        } else {
                            format!("{device} · {facing} camera")
                        };
                        ui.label(egui::RichText::new(text).size(11.5).strong().color(TEXT_1));
                    });
                });
        });
    }

    /// Short-lived toast under the status pill telling the user where the
    /// finished recording was saved.
    fn paint_recording_toast(&mut self, ui: &mut Ui) {
        let Some((path, _)) = self.recording_toast.clone() else {
            return;
        };
        let area = egui::Area::new(egui::Id::new("camera-rec-toast"))
            .anchor(egui::Align2::LEFT_TOP, egui::vec2(16.0, 56.0))
            .order(egui::Order::Foreground);
        area.show(ui.ctx(), |ui| {
            egui::Frame::default()
                .fill(Color32::from_rgba_unmultiplied(10, 10, 12, 220))
                .stroke(egui::Stroke::new(1.0_f32, ACCENT_LIVE.gamma_multiply(0.6)))
                .corner_radius(egui::CornerRadius::same((12.0) as u8))
                .inner_margin(egui::Margin::symmetric(10, 6))
                .show(ui, |ui| {
                    ui.label(
                        egui::RichText::new(format!("Recording saved — {}", short_path(&path)))
                            .size(11.5)
                            .color(TEXT_1),
                    );
                });
        });
    }
}

/// Collapses a path for the toast line: keeps the file name and the parent
/// folder only.
fn short_path(path: &str) -> String {
    let parts: Vec<&str> = path.split(['\\', '/']).collect();
    if parts.len() >= 2 {
        format!("{}\\{}", parts[parts.len() - 2], parts[parts.len() - 1])
    } else {
        path.to_string()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// The rotation corner map must keep the image upright and un-mirrored:
    /// for each clockwise rotation, display corner TL must sample the source
    /// corner that rotates onto it. Derived from the geometry of rotating the
    /// source image clockwise.
    #[test]
    fn rotation_corner_mapping_is_correct() {
        use Corner::*;
        // 0°: identity.
        assert_eq!(corner_map(0), [Tl, Bl, Br, Tr]);
        // 90° CW: source bottom-left reaches the display's top-left.
        assert_eq!(corner_map(90), [Bl, Br, Tr, Tl]);
        // 180°: both axes flip.
        assert_eq!(corner_map(180), [Br, Tr, Tl, Bl]);
        // 270° CW (= 90° CCW): source top-right reaches the display's top-left.
        assert_eq!(corner_map(270), [Tr, Tl, Bl, Br]);
    }

    /// Headless render pass over the real viewer code: a synthetic frame is
    /// injected and CameraView::show runs inside an egui Context on a 16:9
    /// screen. Asserts the painted output contains a textured quad covering
    /// (nearly) the whole viewport — the aspect-fit geometry actually drew.
    #[test]
    fn show_renders_textured_quad_headless() {
        let ctx = egui::Context::default();
        // Detached client: no session loop fighting the injected frame.
        let mut view =
            CameraView::with_client(LiveCameraClient::new_detached(ctx.clone()), ctx.clone());
        // 16:9 solid teal frame.
        let (w, h) = (320usize, 180usize);
        let mut rgb = vec![0u8; w * h * 3];
        for px in rgb.chunks_exact_mut(3) {
            px[0] = 0;
            px[1] = 128;
            px[2] = 128;
        }
        view.client.inject_test_frame(w, h, rgb);

        let screen = Rect::from_min_size(Pos2::ZERO, Vec2::new(1920.0, 1080.0));
        let mut raw = egui::RawInput::default();
        raw.screen_rect = Some(screen);
        let leave_flag = std::cell::Cell::new(false);
        let output = ctx.run_ui(raw, |ui| {
            leave_flag.set(view.show(ui));
        });
        // Headless test: there is no renderer to apply texture deltas, so
        // drop them explicitly instead of tripping the teardown debug-assert.
        let mut textures = output.textures_delta;
        textures.clear();
        assert!(!leave_flag.get(), "no input -> viewer stays open");

        // Tessellate and find a painted mesh using the video texture.
        let tessellated = ctx.tessellate(output.shapes, output.pixels_per_point);
        let video_meshes: Vec<&egui::epaint::Mesh> = tessellated
            .iter()
            .filter_map(|p| match &p.primitive {
                egui::epaint::Primitive::Mesh(mesh) => Some(mesh),
                _ => None,
            })
            .filter(|m| !m.vertices.is_empty() && m.texture_id != egui::TextureId::default())
            .collect();
        assert!(
            !video_meshes.is_empty(),
            "expected a painted mesh with the video texture"
        );
        let mesh = video_meshes[0];
        let min_x = mesh
            .vertices
            .iter()
            .map(|v| v.pos.x)
            .fold(f32::INFINITY, f32::min);
        let max_x = mesh
            .vertices
            .iter()
            .map(|v| v.pos.x)
            .fold(f32::NEG_INFINITY, f32::max);
        let min_y = mesh
            .vertices
            .iter()
            .map(|v| v.pos.y)
            .fold(f32::INFINITY, f32::min);
        let max_y = mesh
            .vertices
            .iter()
            .map(|v| v.pos.y)
            .fold(f32::NEG_INFINITY, f32::max);
        let drawn_w = max_x - min_x;
        let drawn_h = max_y - min_y;
        assert!(
            drawn_w > 1800.0,
            "quad should span the screen width, got {drawn_w}"
        );
        assert!(
            drawn_h > 1000.0,
            "quad should span the screen height, got {drawn_h}"
        );
        let aspect = drawn_w / drawn_h;
        assert!(
            (aspect - 16.0 / 9.0).abs() < 0.05,
            "16:9 frame on a 16:9 screen must fill it without distortion, aspect {aspect:.3}"
        );
    }

    /// Mirroring swaps the left and right display corners' samples.
    #[test]
    fn mirror_swaps_left_and_right() {
        let mut uvs: [Pos2; 4] = corner_map(0).map(|c| c.uv());
        let before = uvs;
        uvs.swap(0, 3);
        uvs.swap(1, 2);
        // TL now samples what TR sampled before, and vice versa.
        assert_eq!(uvs[0], before[3]);
        assert_eq!(uvs[3], before[0]);
        assert_eq!(uvs[1], before[2]);
        assert_eq!(uvs[2], before[1]);
    }
}
