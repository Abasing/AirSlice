// Window chrome and the guest navbar.
//
// The window keeps NATIVE decorations (an undecorated window currently hits
// the unrepaired emilk/egui #7108 / #2770 offset bug on Windows, where the
// reported client area disagrees with the real one). "Seamless" is achieved
// by recoloring that native frame with DWM attributes so the caption band
// becomes exactly the navbar color and the 1px window border is removed:
// the OS-drawn caption visually merges into the in-app navbar, while
// dragging, snapping, resizing, window controls and DPI behavior stay OS
// guarantees instead of hand-rolled hit-test code.

use crate::app::AirSliceApp;
use crate::ui::icons::Icon;
use crate::ui::tokens::*;
use crate::ui::widgets;
use eframe::egui::{self, Color32, Stroke};

// ---------------------------------------------------------------------------
// DWM seamless caption (Windows)
// ---------------------------------------------------------------------------

#[cfg(windows)]
mod dwm {
    use std::sync::atomic::{AtomicUsize, Ordering};
    use windows_sys::Win32::Foundation::{BOOL, COLORREF, HWND, LPARAM};
    use windows_sys::Win32::UI::WindowsAndMessaging::{
        EnumWindows, GetWindowTextW, GetWindowThreadProcessId, IsWindowVisible,
    };

    static FOUND: AtomicUsize = AtomicUsize::new(0);

    unsafe extern "system" fn find_window(hwnd: HWND, _lparam: LPARAM) -> BOOL {
        let mut pid = 0u32;
        GetWindowThreadProcessId(hwnd, &mut pid);
        if pid == std::process::id() && IsWindowVisible(hwnd) != 0 {
            let mut buf = [0u16; 32];
            let len = GetWindowTextW(hwnd, buf.as_mut_ptr(), 32).max(0) as usize;
            const TITLE: [u16; 8] = [65, 105, 114, 83, 108, 105, 99, 101]; // "AirSlice"
            if len == TITLE.len() && buf[..len] == TITLE {
                FOUND.store(hwnd as usize, Ordering::Relaxed);
                return 0; // stop enumerating
            }
        }
        1
    }

    const fn colorref(c: eframe::egui::Color32) -> COLORREF {
        (c.b() as u32) << 16 | (c.g() as u32) << 8 | (c.r() as u32)
    }

    /// Apply the DWM caption recolor; returns true when all attributes stuck.
    pub fn apply() -> bool {
        use windows_sys::Win32::Graphics::Dwm::{
            DwmSetWindowAttribute, DWMWA_BORDER_COLOR, DWMWA_CAPTION_COLOR, DWMWA_TEXT_COLOR,
            DWMWA_USE_IMMERSIVE_DARK_MODE,
        };
        unsafe {
            FOUND.store(0, Ordering::Relaxed);
            EnumWindows(Some(find_window), 0);
            let hwnd = FOUND.load(Ordering::Relaxed) as HWND;
            if hwnd.is_null() {
                return false;
            }
            let dark: BOOL = 1;
            let caption = colorref(super::NAVBAR_BG);
            let text = colorref(super::TEXT_2);
            let none: u32 = windows_sys::Win32::Graphics::Dwm::DWMWA_COLOR_NONE;
            let set = |attr: u32, value: *const core::ffi::c_void| {
                DwmSetWindowAttribute(hwnd, attr, value, 4) == 0
            };
            set(
                DWMWA_USE_IMMERSIVE_DARK_MODE as u32,
                &dark as *const _ as *const core::ffi::c_void,
            ) & set(
                DWMWA_CAPTION_COLOR as u32,
                &caption as *const _ as *const core::ffi::c_void,
            ) & set(
                DWMWA_TEXT_COLOR as u32,
                &text as *const _ as *const core::ffi::c_void,
            ) & set(
                DWMWA_BORDER_COLOR as u32,
                &none as *const _ as *const core::ffi::c_void,
            )
        }
    }
}

/// Recolor the native caption to the navbar surface and drop the border.
#[cfg(windows)]
pub fn apply_seamless_caption() -> bool {
    dwm::apply()
}

#[cfg(not(windows))]
pub fn apply_seamless_caption() -> bool {
    true
}

// ---------------------------------------------------------------------------
// Navbar (guest .navbar, style.css 83-250)
// ---------------------------------------------------------------------------

fn brand_mark(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    // .brand-mark: 36px gradient tile with the app logo (style.css 117-150).
    let size = 36.0;
    let (rect, _) = ui.allocate_exact_size(egui::vec2(size, size), egui::Sense::hover());
    let painter = ui.painter_at(rect);
    paint_vertical_gradient(&painter, rect, SURFACE_2, SURFACE_1);
    painter.rect_stroke(
        rect,
        egui::CornerRadius::same(11),
        Stroke::new(0.5, Color32::from_rgba_unmultiplied(255, 255, 255, 38)),
        egui::StrokeKind::Inside,
    );
    let logo = app.logo_texture();
    painter.image(
        logo.id(),
        rect.shrink(3.0),
        egui::Rect::from_min_max(egui::pos2(0.0, 0.0), egui::pos2(1.0, 1.0)),
        Color32::WHITE,
    );
}

fn connection_badge(app: &mut AirSliceApp, ui: &mut egui::Ui, label: &str, online: bool) {
    // .connection-badge (style.css 161-193): green pill with pulsing dot.
    // Right-click offers Disconnect — the desktop's way back to the pairing
    // modal (the guest just closes the browser tab).
    let state = ConnState::new(online);
    let (bg, border, fg) = state.colors();
    egui::Frame::default()
        .fill(bg)
        .stroke(Stroke::new(0.5, border))
        .corner_radius(pill_radius(22.0))
        .inner_margin(egui::Margin::symmetric(10, 3))
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.style_mut().spacing.item_spacing = egui::vec2(6.0, 0.0);
                let (rect, _) = ui.allocate_exact_size(egui::vec2(6.0, 6.0), egui::Sense::hover());
                widgets::status_dot(ui, ui.painter(), rect.center(), fg);
                ui.label(egui::RichText::new(label).size(T_MICRO).strong().color(fg));
            });
        })
        .response
        .context_menu(|ui| {
            if ui.button("Disconnect").clicked() {
                ui.close();
                app.disconnect();
            }
        });
}

/// Row 1: brand + connection badge + storage inline | search + icon buttons.
/// Row 2: filter pills | sort segmented + direction.
/// Returns true when the Live Camera button was pressed.
pub fn navbar(app: &mut AirSliceApp, ui: &mut egui::Ui) -> bool {
    let mut open_camera = false;
    let (mode, device_online, platform_android, storage) =
        app.shared
            .lock()
            .ok()
            .map_or((String::new(), false, false, None), |s| {
                (
                    s.server_info
                        .as_ref()
                        .map(|i| crate::app::pretty_connection(&i.connection_mode).to_string())
                        .unwrap_or_default(),
                    s.server_info.is_some(),
                    s.server_info
                        .as_ref()
                        .map(|i| i.platform == "android")
                        .unwrap_or(false),
                    s.storage.clone(),
                )
            });

    // The search TextEdit owns its buffer per frame; snapshot it out of the
    // shared state and write it back after the panels close.
    let mut search = app
        .shared
        .lock()
        .ok()
        .map(|s| s.search_input.clone())
        .unwrap_or_default();
    // Guest's search-kbd affordance: Ctrl+K focuses the search field.
    let search_id = egui::Id::new("navbar-search");
    if ui
        .ctx()
        .input(|i| i.modifiers.ctrl && i.key_pressed(egui::Key::K))
    {
        ui.ctx().memory_mut(|m| m.request_focus(search_id));
    }

    // ---- Row 1 -------------------------------------------------------------
    egui::Panel::top("navbar-row1")
        .exact_size(58.0)
        .show_separator_line(false)
        .frame(
            egui::Frame::default()
                .fill(NAVBAR_BG)
                .inner_margin(egui::Margin::symmetric(24, 8)),
        )
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.style_mut().spacing.item_spacing = egui::vec2(12.0, 0.0);
                brand_mark(app, ui);
                ui.label(
                    egui::RichText::new("AirSlice")
                        .size(T_BRAND)
                        .strong()
                        .color(TEXT_1),
                );
                // .brand-side (style.css 1978-2018): column beside the brand —
                // connection badge on top, storage bar + text row below.
                ui.vertical(|ui| {
                    ui.style_mut().spacing.item_spacing = egui::vec2(4.0, 3.0);
                    connection_badge(app, ui, &mode, device_online);
                    if let Some(storage) = &storage {
                        ui.horizontal(|ui| {
                            ui.style_mut().spacing.item_spacing = egui::vec2(6.0, 0.0);
                            let (rect, _) = ui
                                .allocate_exact_size(egui::vec2(108.0, 3.0), egui::Sense::hover());
                            widgets::mini_storage_bar(
                                ui,
                                rect,
                                storage.used_percentage as f32 / 100.0,
                            );
                            ui.label(
                                egui::RichText::new(format!(
                                    "Free: {} / Total: {}",
                                    storage.formatted_free, storage.formatted_total
                                ))
                                .size(9.5)
                                .color(TEXT_2),
                            );
                        });
                    }
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    ui.style_mut().spacing.item_spacing = egui::vec2(10.0, 0.0);
                    if widgets::round_icon_button(ui, Icon::Gear, false) {
                        app.toggle_view(crate::app::View::Settings);
                    }
                    if widgets::round_icon_button(ui, Icon::Monitor, false) {
                        app.toggle_view(crate::app::View::Host);
                    }
                    if widgets::round_icon_button(ui, Icon::Video, platform_android) {
                        open_camera = true;
                    }
                    let search_width = (ui.available_width() - 8.0).clamp(180.0, 420.0);
                    match widgets::capsule_input(
                        ui,
                        &mut search,
                        "Search media & files…",
                        search_width,
                        Some(search_id),
                    ) {
                        widgets::CapsuleEvent::Submit => app.start_search(),
                        widgets::CapsuleEvent::Clear => app.clear_search_input(),
                        widgets::CapsuleEvent::None => {}
                    }
                    app.render_update_pill(ui);
                });
            });
        });

    // ---- Row 2 -------------------------------------------------------------
    egui::Panel::top("navbar-row2")
        .exact_size(44.0)
        .show_separator_line(false)
        .frame(
            egui::Frame::default()
                .fill(NAVBAR_BG)
                .inner_margin(egui::Margin::symmetric(24, 6)),
        )
        .show(ui, |ui| {
            ui.horizontal(|ui| {
                ui.style_mut().spacing.item_spacing = egui::vec2(8.0, 0.0);
                let filters = ["All", "Videos", "Photos", "Audio", "Folders"];
                for (index, label) in filters.iter().enumerate() {
                    if widgets::filter_pill(ui, label, app.filter == index) {
                        app.set_filter(index);
                    }
                }
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    ui.style_mut().spacing.item_spacing = egui::vec2(8.0, 0.0);
                    if widgets::sort_dir_button(ui, app.sort_asc) {
                        app.sort_asc = !app.sort_asc;
                    }
                    // The outer row flows right-to-left; the segmented keeps
                    // its guest order (Name | Modified | Size) via an inner
                    // left-to-right layout.
                    ui.allocate_ui(egui::vec2(290.0, 34.0), |ui| {
                        ui.with_layout(egui::Layout::left_to_right(egui::Align::Center), |ui| {
                            if let Some(picked) = widgets::sort_segmented(
                                ui,
                                &["Name", "Modified", "Size"],
                                app.sort_mode,
                            ) {
                                app.sort_mode = picked;
                            }
                        });
                    });
                });
            });
            // .navbar bottom hairline (style.css 90).
            let rect = ui.max_rect();
            ui.painter().line_segment(
                [
                    egui::pos2(rect.left(), rect.bottom() - 0.5),
                    egui::pos2(rect.right(), rect.bottom() - 0.5),
                ],
                Stroke::new(0.5, HAIRLINE_STRONG),
            );
        });

    // Write the edited search text back to the shared state.
    if let Ok(mut state) = app.shared.lock() {
        state.search_input = search;
    }
    open_camera
}
