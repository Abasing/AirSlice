// Connect screen and overlay sheets — the guest modal language (radius-28
// cards over a dimmed page) applied to the desktop's own surfaces.

use crate::app::AirSliceApp;
use crate::ui::icons::Icon;
use crate::ui::tokens::*;
use crate::ui::widgets;
use eframe::egui::{self, Color32, Sense, Stroke};

// ---------------------------------------------------------------------------
// Connect (guest "AirSlice Pairing" modal, style.css 1178-1288)
// ---------------------------------------------------------------------------

pub fn connect_screen(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    let (connecting, error, mut host, mut pin) = app
        .shared
        .lock()
        .map(|s| {
            (
                s.connecting,
                s.connect_error.clone(),
                s.host_input.clone(),
                s.pin_input.clone(),
            )
        })
        .unwrap_or((false, None, String::new(), String::new()));
    let peers = app.discovered_phones();
    let logo = app.logo_texture();
    let mut pressed = false;

    egui::CentralPanel::default()
        .frame(egui::Frame::default().fill(BG_OLED))
        .show(ui, |ui| {
            egui::ScrollArea::vertical()
                .auto_shrink(false)
                .show(ui, |ui| {
                    ui.vertical_centered(|ui| {
                        ui.add_space(ui.available_height() * 0.08);
                        widgets::modal_frame()
                            .show(ui, |ui| {
                        ui.set_min_width(420.0);
                        ui.set_max_width(420.0);
                        ui.vertical(|ui| {
                            // Brand mark + heading.
                            ui.vertical_centered(|ui| {
                                let size = 48.0;
                                let (rect, _) = ui.allocate_exact_size(
                                    egui::vec2(size, size),
                                    Sense::hover(),
                                );
                                let painter = ui.painter_at(rect);
                                paint_vertical_gradient(&painter, rect, SURFACE_2, SURFACE_1);
                                painter.rect_stroke(
                                    rect,
                                    egui::CornerRadius::same(11),
                                    Stroke::new(0.5, Color32::from_rgba_unmultiplied(255, 255, 255, 38)),
                                    egui::StrokeKind::Inside,
                                );
                                painter.image(
                                    logo.id(),
                                    rect.shrink(4.0),
                                    egui::Rect::from_min_max(egui::pos2(0.0, 0.0), egui::pos2(1.0, 1.0)),
                                    Color32::WHITE,
                                );
                                ui.add_space(12.0);
                                ui.label(
                                    egui::RichText::new("AirSlice Pairing")
                                        .size(T_BRAND)
                                        .strong()
                                        .color(TEXT_1),
                                );
                                ui.add_space(6.0);
                                ui.label(
                                    egui::RichText::new(
                                        "Enter the phone's address, or pick a nearby peer. The 4-digit pairing PIN submits itself.",
                                    )
                                    .size(T_SECONDARY)
                                    .color(TEXT_2),
                                );
                            });
                            ui.add_space(18.0);

                            // Address field.
                            ui.label(egui::RichText::new("PHONE / PC ADDRESS").size(T_TINY).strong().color(TEXT_3));
                            ui.add_space(4.0);
                            let saved = ui.visuals().clone();
                            {
                                let v = ui.visuals_mut();
                                for w in [
                                    &mut v.widgets.inactive,
                                    &mut v.widgets.hovered,
                                    &mut v.widgets.active,
                                ] {
                                    w.bg_fill = Color32::from_rgba_unmultiplied(28, 28, 30, 230);
                                    w.bg_stroke = Stroke::new(0.5, HAIRLINE);
                                    w.fg_stroke = Stroke::new(1.0, TEXT_1);
                                    w.corner_radius = pill_radius(44.0);
                                }
                                v.widgets.active.bg_stroke =
                                    Stroke::new(0.5, Color32::from_rgba_unmultiplied(10, 132, 255, 153));
                            }
                            ui.add(
                                egui::TextEdit::singleline(&mut host)
                                    .hint_text("192.168.43.1:8080")
                                    .desired_width(ui.available_width())
                                    .min_size(egui::vec2(0.0, 44.0)),
                            );
                            *ui.visuals_mut() = saved;

                            ui.add_space(12.0);
                            ui.label(egui::RichText::new("PAIRING PIN").size(T_TINY).strong().color(TEXT_3));
                            ui.add_space(4.0);
                            ui.vertical_centered(|ui| {
                                // Guest PIN display: 22px mono, wide letter-spacing.
                                let pin_style = egui::TextStyle::Monospace.resolve(ui.style());
                                let _ = pin_style;
                                let saved = ui.visuals().clone();
                                {
                                    let v = ui.visuals_mut();
                                    for w in [
                                        &mut v.widgets.inactive,
                                        &mut v.widgets.hovered,
                                        &mut v.widgets.active,
                                    ] {
                                        w.bg_fill = SURFACE_DEEP;
                                        w.bg_stroke = Stroke::new(0.5, HAIRLINE);
                                        w.fg_stroke = Stroke::new(1.0, TEXT_1);
                                        w.corner_radius = pill_radius(44.0);
                                    }
                                }
                                ui.add(
                                    egui::TextEdit::singleline(&mut pin)
                                        .hint_text("••••")
                                        .password(true)
                                        .char_limit(4)
                                        .font(egui::TextStyle::Monospace)
                                        .desired_width(150.0)
                                        .min_size(egui::vec2(150.0, 44.0)),
                                );
                                *ui.visuals_mut() = saved;
                            });

                            ui.add_space(16.0);
                            if connecting {
                                ui.vertical_centered(|ui| {
                                    ui.add(egui::Spinner::new().size(20.0));
                                    ui.add_space(6.0);
                                    ui.label(egui::RichText::new("Connecting…").size(T_BODY).color(TEXT_2));
                                });
                            } else {
                                pressed = widgets::primary_blue_button(ui, "Submit PIN", 44.0);
                            };

                            if let Some(err) = &error {
                                ui.add_space(8.0);
                                ui.label(egui::RichText::new(err).size(T_SECONDARY).color(RED));
                            }

                            // Nearby peers (guest-style rows inside the modal).
                            if !peers.is_empty() {
                                ui.add_space(16.0);
                                ui.label(egui::RichText::new("NEARBY PEERS").size(T_TINY).strong().color(TEXT_3));
                                ui.add_space(4.0);
                                for phone in peers.iter().take(6) {
                                    let row = egui::Rect::NOTHING;
                                    let _ = row;
                                    ui.add_space(2.0);
                                    let response = ui
                                        .allocate_ui(egui::vec2(ui.available_width(), 40.0), |ui| {
                                            ui.horizontal(|ui| {
                                                let (dot, _) = ui.allocate_exact_size(
                                                    egui::vec2(9.0, 9.0),
                                                    Sense::hover(),
                                                );
                                                ui.painter().circle_filled(
                                                    dot.center(),
                                                    4.5,
                                                    if phone.platform.to_lowercase().contains("windows") { Color32::from_rgb(56, 189, 248) } else { GREEN },
                                                );
                                                ui.label(
                                                    egui::RichText::new(&phone.name)
                                                        .size(T_BODY)
                                                        .strong()
                                                        .color(TEXT_1),
                                                );
                                                if phone.platform.to_lowercase().contains("windows") {
                                                    ui.label(
                                                        egui::RichText::new("PC")
                                                            .size(T_TINY)
                                                            .strong()
                                                            .color(Color32::from_rgb(56, 189, 248)),
                                                    );
                                                }
                                                ui.label(
                                                    egui::RichText::new(phone.endpoint())
                                                        .size(T_MICRO)
                                                        .color(TEXT_2),
                                                );
                                                if phone.camera_active {
                                                    ui.label(
                                                        egui::RichText::new("Live Camera")
                                                            .size(T_MICRO)
                                                            .strong()
                                                            .color(GREEN),
                                                    );
                                                }
                                            });
                                        })
                                        .response;
                                    let pin_for_camera = phone.camera_active;
                                    let endpoint = phone.endpoint();
                                    if response.hovered() {
                                        ui.painter().rect_filled(
                                            response.rect,
                                            pill_radius(40.0),
                                            Color32::from_rgba_unmultiplied(255, 255, 255, 9),
                                        );
                                    }
                                    if response.clicked() {
                                        if pin_for_camera {
                                            app.use_phone_camera(&phone);
                                        } else {
                                            app.use_discovered_phone(&phone);
                                        }
                                    }
                                    let _ = endpoint;
                                }
                            }
                        });
                    });
                        });
                    });
        });

    // Persist the edit buffers and submit.
    let submit = !connecting && (pressed || pin.chars().count() == 4);
    if let Ok(mut state) = app.shared.lock() {
        state.host_input = host;
        state.pin_input = pin;
        if submit {
            state.connect_error = None;
            state.connecting = true;
        }
    }
    if submit {
        app.connect_clicked();
    }
}

// ---------------------------------------------------------------------------
// Overlay sheets (host / settings) — guest modal-card language
// ---------------------------------------------------------------------------

pub enum Sheet {
    Host,
    Settings,
}

fn sheet_shell(app: &mut AirSliceApp, ui: &mut egui::Ui, sheet: Sheet) {
    // Host renders its own status header (icon + badge) inside the body — a
    // generic title above it appeared twice on the card.
    let title = match sheet {
        Sheet::Host => None,
        Sheet::Settings => Some("Settings"),
    };
    // Dim overlay + Esc/backdrop close.
    if ui.ctx().input(|i| i.key_pressed(egui::Key::Escape)) {
        app.close_view();
    }
    let screen = ui
        .ctx()
        .input(|i| i.raw.screen_rect.unwrap_or(egui::Rect::NOTHING));
    let dim = egui::Area::new(egui::Id::new("sheet-dim"))
        .order(egui::Order::Foreground)
        .fixed_pos(screen.min)
        .show(ui, |ui| {
            ui.set_max_size(screen.size());
            let response = ui.allocate_response(screen.size(), Sense::click());
            ui.painter()
                .rect_filled(screen, 0.0, Color32::from_rgba_unmultiplied(0, 0, 0, 150));
            if response.clicked() {
                app.close_view();
            }
        });
    let _ = dim;
    egui::Area::new(egui::Id::new(match sheet {
        Sheet::Host => "host-sheet",
        Sheet::Settings => "settings-sheet",
    }))
    .order(egui::Order::Foreground)
    .anchor(egui::Align2::CENTER_CENTER, [0.0, 0.0])
    .show(ui, |ui| {
        widgets::modal_frame().show(ui, |ui| {
            ui.set_min_width(560.0);
            ui.set_max_width(560.0);
            ui.vertical(|ui| {
                if let Some(title) = title {
                    ui.label(
                        egui::RichText::new(title)
                            .size(T_BRAND)
                            .strong()
                            .color(TEXT_1),
                    );
                    ui.add_space(12.0);
                }
                match sheet {
                    Sheet::Host => app.ui_host_body(ui),
                    Sheet::Settings => app.ui_settings_body(ui),
                }
            });
        });
    });
}

pub fn host_sheet(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    sheet_shell(app, ui, Sheet::Host);
}

pub fn settings_sheet(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    sheet_shell(app, ui, Sheet::Settings);
}

// ---------------------------------------------------------------------------
// Toasts + dock / batch bar (guest .info-toast / .batch-bar / dock)
// ---------------------------------------------------------------------------

pub fn toasts(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    // Info toast: top-center pill under the navbar (guest top: 76px).
    let info = app.shared.lock().ok().and_then(|s| {
        s.status_line
            .as_ref()
            .filter(|(_, t)| t.elapsed() < std::time::Duration::from_secs(4))
            .map(|(m, _)| m.clone())
    });
    if let Some(message) = info {
        egui::Area::new(egui::Id::new("info-toast"))
            .order(egui::Order::Foreground)
            .anchor(egui::Align2::CENTER_TOP, [0.0, 70.0])
            .show(ui, |ui| {
                widgets::glass_frame().show(ui, |ui| {
                    ui.label(egui::RichText::new(message).size(T_BODY).color(TEXT_1));
                });
            });
    }
    // Resume toast: bottom-center above the dock.
    if let Some((message, key, at)) = app.resume_toast.clone() {
        if at.elapsed() < std::time::Duration::from_secs(5) {
            egui::Area::new(egui::Id::new("resume-toast"))
                .order(egui::Order::Foreground)
                .anchor(egui::Align2::CENTER_BOTTOM, [0.0, -64.0])
                .show(ui, |ui| {
                    widgets::glass_frame().show(ui, |ui| {
                        ui.horizontal(|ui| {
                            ui.label(
                                egui::RichText::new(&message)
                                    .size(T_SECONDARY)
                                    .strong()
                                    .color(TEXT_1),
                            );
                            if widgets::ghost_button(ui, "Start Over", 24.0) {
                                app.start_over(key);
                            }
                        });
                    });
                });
        }
    }
}

/// Floating dock (guest .floating-dock) or batch bar when a selection is
/// active — never both, mirroring `body.selection-active`.
pub fn dock_or_batch_bar(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    let selection_count = app.selection_count();
    let anchor = egui::Align2::CENTER_BOTTOM;
    let y_offset = -18.0;
    if selection_count > 0 {
        // .batch-bar: "N selected" + Download ZIP + clear.
        let zip_paths = app.selected_paths();
        egui::Area::new(egui::Id::new("batch-bar"))
            .order(egui::Order::Foreground)
            .anchor(anchor, [0.0, y_offset])
            .show(ui, |ui| {
                widgets::glass_frame().show(ui, |ui| {
                    ui.horizontal(|ui| {
                        ui.style_mut().spacing.item_spacing = egui::vec2(10.0, 0.0);
                        ui.label(
                            egui::RichText::new(format!("{selection_count} selected"))
                                .size(T_BODY)
                                .strong()
                                .color(BLUE),
                        );
                        // .batch-size: total byte size of the selection in
                        // parentheses, secondary text (style.css 1148-1153).
                        ui.label(
                            egui::RichText::new(format!(
                                "({})",
                                AirSliceApp::format_bytes(app.selection_size_bytes())
                            ))
                            .size(T_SECONDARY)
                            .color(TEXT_2),
                        );
                        let zip = app.zip_url_for(&zip_paths);
                        if widgets::ghost_button(ui, "Download ZIP", 38.0) {
                            app.open_url(&zip);
                        }
                        let (rect, response) =
                            ui.allocate_exact_size(egui::vec2(36.0, 36.0), Sense::click());
                        let painter = ui.painter_at(rect);
                        painter.circle_filled(
                            rect.center(),
                            18.0,
                            Color32::from_rgba_unmultiplied(255, 255, 255, 26),
                        );
                        Icon::draw(Icon::Close, &painter, rect.center(), 15.0, TEXT_1);
                        if response.clicked() {
                            app.clear_selection();
                        }
                    });
                });
            });
    } else {
        // .floating-dock: primary + ghost pill.
        egui::Area::new(egui::Id::new("floating-dock"))
            .order(egui::Order::Foreground)
            .anchor(anchor, [0.0, y_offset])
            .show(ui, |ui| {
                widgets::glass_frame().show(ui, |ui| {
                    ui.horizontal(|ui| {
                        ui.style_mut().spacing.item_spacing = egui::vec2(8.0, 0.0);
                        // Primary blue pill.
                        let height = 44.0;
                        let (rect, response) =
                            ui.allocate_exact_size(egui::vec2(170.0, height), Sense::click());
                        let painter = ui.painter_at(rect);
                        painter.rect_filled(rect, pill_radius(height), BLUE);
                        painter.text(
                            rect.center(),
                            egui::Align2::CENTER_CENTER,
                            "Download Folder",
                            egui::FontId::proportional(12.5),
                            TEXT_1,
                        );
                        if response.clicked() {
                            app.download_current_folder();
                        }
                        // Ghost pill.
                        let (rect2, response2) =
                            ui.allocate_exact_size(egui::vec2(110.0, height), Sense::click());
                        let painter = ui.painter_at(rect2);
                        painter.rect_filled(
                            rect2,
                            pill_radius(height),
                            Color32::from_rgba_unmultiplied(255, 255, 255, 20),
                        );
                        painter.rect_stroke(
                            rect2,
                            pill_radius(height),
                            Stroke::new(0.5, Color32::from_rgba_unmultiplied(255, 255, 255, 46)),
                            egui::StrokeKind::Inside,
                        );
                        painter.text(
                            rect2.center(),
                            egui::Align2::CENTER_CENTER,
                            "Refresh",
                            egui::FontId::proportional(12.5),
                            TEXT_1,
                        );
                        if response2.clicked() {
                            app.refresh_current_folder();
                        }
                    });
                });
            });
    }
}
