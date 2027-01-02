// Reusable controls styled 1:1 after the Guest Web UI (style.css).
// Each control cites the CSS rule it reproduces.

use super::icons::Icon;
pub use super::tokens::pill_radius;
use super::tokens::*;
use eframe::egui::{self, Color32, Sense, Stroke};

/// `.filter-pill` (style.css 649-685): 28px min pill, active = white on black.
pub fn filter_pill(ui: &mut egui::Ui, label: &str, active: bool) -> bool {
    let text = egui::RichText::new(label).size(T_SECONDARY);
    let text = if active {
        text.strong().color(INK)
    } else {
        text.color(TEXT_2)
    };
    let fill = if active {
        WHITE
    } else {
        Color32::from_rgba_unmultiplied(28, 28, 30, 217)
    };
    let stroke = if active {
        Stroke::new(0.5, WHITE)
    } else {
        Stroke::new(0.5, HAIRLINE)
    };
    ui.add(
        egui::Button::new(text)
            .fill(fill)
            .stroke(stroke)
            .corner_radius(pill_radius(FILTER_MIN_H))
            .min_size(egui::vec2(0.0, FILTER_MIN_H)),
    )
    .clicked()
}

/// `.sort-segmented` (style.css 2034-2082): surface-1 shell, active = surface-3.
pub fn sort_segmented(ui: &mut egui::Ui, options: &[&str], selected: usize) -> Option<usize> {
    let mut picked = None;
    egui::Frame::default()
        .fill(SURFACE_1)
        .stroke(Stroke::new(0.5, HAIRLINE_STRONG))
        .corner_radius(pill_radius(FILTER_MIN_H))
        .inner_margin(egui::Margin::same(3))
        .show(ui, |ui| {
            ui.style_mut().spacing.item_spacing = egui::vec2(2.0, 0.0);
            for (index, option) in options.iter().enumerate() {
                let active = index == selected;
                let text = egui::RichText::new(*option).size(T_MICRO);
                let text = if active {
                    text.strong().color(TEXT_1)
                } else {
                    text.color(TEXT_2)
                };
                let fill = if active {
                    SURFACE_3
                } else {
                    Color32::TRANSPARENT
                };
                if ui
                    .add(
                        egui::Button::new(text)
                            .fill(fill)
                            .corner_radius(pill_radius(FILTER_MIN_H))
                            .min_size(egui::vec2(0.0, FILTER_MIN_H)),
                    )
                    .clicked()
                {
                    picked = Some(index);
                }
            }
        });
    picked
}

/// `.sort-dir` (style.css 2066-2082): 28px circle, blue arrow glyph.
pub fn sort_dir_button(ui: &mut egui::Ui, ascending: bool) -> bool {
    let size = FILTER_MIN_H;
    let (rect, response) = ui.allocate_exact_size(egui::vec2(size, size), Sense::click());
    if ui.is_rect_visible(rect) {
        let painter = ui.painter_at(rect);
        // .btn-sort-dir (style.css 611-626): a real button — dark pill fill +
        // hairline border, blue glyph; hover surface-2. The bare blue arrow
        // read as a decorative icon, not a control.
        painter.circle_filled(
            rect.center(),
            size / 2.0,
            if response.hovered() {
                SURFACE_2
            } else {
                Color32::from_rgba_unmultiplied(28, 28, 30, 217)
            },
        );
        painter.circle_stroke(rect.center(), size / 2.0, Stroke::new(0.5, HAIRLINE_STRONG));
        let icon = if ascending {
            Icon::ArrowUp
        } else {
            Icon::ArrowDown
        };
        Icon::draw(icon, &painter, rect.center(), 13.0, BLUE);
    }
    response.clicked()
}

/// `.btn-pairing` / `.btn-refresh` (style.css 261-278, 2101-2118): round
/// hairline-bordered icon button; `live` adds the green Live Camera state.
pub fn round_icon_button(ui: &mut egui::Ui, icon: Icon, live: bool) -> bool {
    let size = NAV_ICON_BUTTON;
    let (rect, response) = ui.allocate_exact_size(egui::vec2(size, size), Sense::click());
    if ui.is_rect_visible(rect) {
        let (bg, fg, border) = if live {
            (
                Color32::TRANSPARENT,
                GREEN,
                Stroke::new(0.5, Color32::from_rgba_unmultiplied(48, 209, 88, 128)),
            )
        } else if response.hovered() {
            (SURFACE_2, TEXT_1, Stroke::new(0.5, HAIRLINE_STRONG))
        } else {
            (SURFACE_1, TEXT_2, Stroke::new(0.5, HAIRLINE))
        };
        let painter = ui.painter_at(rect);
        painter.rect_filled(rect, pill_radius(size), bg);
        painter.rect_stroke(rect, pill_radius(size), border, egui::StrokeKind::Inside);
        Icon::draw(icon, &painter, rect.center(), 16.0, fg);
    }
    response.clicked()
}

/// `.search-kbd` chip (style.css 238-250): small "Ctrl K" hint.
pub fn kbd_chip(ui: &mut egui::Ui) {
    egui::Frame::default()
        .fill(Color32::from_rgba_unmultiplied(255, 255, 255, 15))
        .stroke(Stroke::new(
            0.5,
            Color32::from_rgba_unmultiplied(255, 255, 255, 26),
        ))
        .corner_radius(egui::CornerRadius::same(6))
        .inner_margin(egui::Margin::symmetric(6, 2))
        .show(ui, |ui| {
            ui.label(
                egui::RichText::new("Ctrl K")
                    .size(10.0)
                    .strong()
                    .color(TEXT_2),
            );
        });
}

/// What the user did inside the capsule this frame.
pub enum CapsuleEvent {
    None,
    Submit,
    Clear,
}

/// `.search-input` (style.css 404-436): capsule with a leading magnifier
/// glyph, trailing kbd chip, hairline border; focus = surface-2 + blue ring.
pub fn capsule_input(
    ui: &mut egui::Ui,
    text: &mut String,
    hint: &str,
    width: f32,
    id: Option<egui::Id>,
) -> CapsuleEvent {
    let height = SEARCH_MIN_H;
    let frame = egui::Frame::default()
        .fill(Color32::from_rgba_unmultiplied(28, 28, 30, 230))
        .stroke(Stroke::new(0.5, HAIRLINE))
        .corner_radius(pill_radius(height))
        .inner_margin(egui::Margin::symmetric(14, 5))
        .show(ui, |ui| {
            // The navbar row flows right-to-left; the capsule keeps the
            // guest's glyph | field | chip order via an inner left-to-right.
            ui.with_layout(egui::Layout::left_to_right(egui::Align::Center), |ui| {
                ui.style_mut().spacing.item_spacing = egui::vec2(10.0, 0.0);
                let (glyph_rect, _) =
                    ui.allocate_exact_size(egui::vec2(15.0, 15.0), egui::Sense::hover());
                Icon::draw(
                    Icon::Search,
                    ui.painter(),
                    glyph_rect.center(),
                    15.0,
                    TEXT_2,
                );
                let mut edit = egui::TextEdit::singleline(text)
                    .hint_text(hint)
                    .desired_width(width - 100.0)
                    .frame(egui::Frame::new())
                    .font(egui::TextStyle::Body);
                if let Some(id) = id {
                    edit = edit.id(id);
                }
                // Focus BEFORE the edit runs: a singleline TextEdit surrenders
                // keyboard focus in the same frame Enter is pressed, so a
                // focus check after `.show()` misses the submit frame
                // entirely and the search never fires.
                let had_focus = id
                    .map(|id| ui.memory(|m| m.focused() == Some(id)))
                    .unwrap_or(false);
                let edit_response = edit.show(ui).response;
                // Guest search affordance: while the box has text, the kbd
                // chip gives way to the clear (×) button (app.js 858-882).
                let mut cleared = false;
                if text.is_empty() {
                    kbd_chip(ui);
                } else {
                    let (x_rect, x_resp) = ui.allocate_exact_size(
                        egui::vec2(16.0, 16.0),
                        egui::Sense::click(),
                    );
                    let xp = x_rect.center();
                    let painter = ui.painter_at(x_rect);
                    painter.circle_filled(
                        xp,
                        8.0,
                        if x_resp.hovered() {
                            Color32::from_rgba_unmultiplied(255, 255, 255, 31)
                        } else {
                            Color32::from_rgba_unmultiplied(255, 255, 255, 15)
                        },
                    );
                    Icon::draw(Icon::Close, &painter, xp, 9.0, TEXT_2);
                    if x_resp.clicked() {
                        cleared = true;
                        text.clear();
                    }
                }
                (edit_response, had_focus, cleared)
            })
            .inner
        });
    let response = frame.response;
    let (edit_response, had_focus, cleared) = frame.inner;
    // Focus ring painted on top of the finished frame (the guest's blue focus border).
    let focused = id
        .map(|id| ui.memory(|m| m.focused() == Some(id)))
        .unwrap_or(false);
    if focused {
        let rect = response.rect;
        ui.painter_at(rect).rect_stroke(
            rect,
            pill_radius(height),
            Stroke::new(1.0, Color32::from_rgba_unmultiplied(10, 132, 255, 153)),
            egui::StrokeKind::Inside,
        );
    }
    if cleared {
        return CapsuleEvent::Clear;
    }
    // Submit on Enter while the field owns (or just owned) keyboard focus.
    if ui.input(|i| i.key_pressed(egui::Key::Enter)) && (had_focus || edit_response.lost_focus()) {
        CapsuleEvent::Submit
    } else {
        CapsuleEvent::None
    }
}

/// `.btn-primary-ios` (style.css 284-314): blue 44px pill.
pub fn primary_blue_button(ui: &mut egui::Ui, label: &str, height: f32) -> bool {
    let width = ui.available_width();
    let text = egui::RichText::new(label)
        .size(T_BODY)
        .strong()
        .color(WHITE);
    ui.add(
        egui::Button::new(text)
            .fill(BLUE)
            .corner_radius(pill_radius(height))
            .min_size(egui::vec2(width, height)),
    )
    .clicked()
}

/// `.btn-secondary` (style.css 348-363): full-width surface-2 pill.
pub fn secondary_button(ui: &mut egui::Ui, label: &str, height: f32) -> bool {
    let width = ui.available_width();
    let text = egui::RichText::new(label)
        .size(T_BODY)
        .strong()
        .color(TEXT_1);
    ui.add(
        egui::Button::new(text)
            .fill(SURFACE_2)
            .stroke(Stroke::new(0.5, HAIRLINE_STRONG))
            .corner_radius(pill_radius(height))
            .min_size(egui::vec2(width, height)),
    )
    .clicked()
}

/// `.btn-ghost` (style.css 316-346): transparent pill with hairline border.
pub fn ghost_button(ui: &mut egui::Ui, label: &str, height: f32) -> bool {
    let text = egui::RichText::new(label).size(T_BODY).color(TEXT_1);
    ui.add(
        egui::Button::new(text)
            .fill(Color32::from_rgba_unmultiplied(28, 28, 30, 217))
            .stroke(Stroke::new(0.5, HAIRLINE))
            .corner_radius(pill_radius(height))
            .min_size(egui::vec2(0.0, height)),
    )
    .clicked()
}

/// `.btn-nav-back` (style.css 496-517): 36px "Back" pill with chevron.
pub fn back_button(ui: &mut egui::Ui, label: &str) -> bool {
    let height = NAV_ICON_BUTTON;
    let (rect, response) = ui.allocate_exact_size(egui::vec2(80.0, height), Sense::click());
    if ui.is_rect_visible(rect) {
        let bg = if response.hovered() {
            SURFACE_2
        } else {
            Color32::from_rgba_unmultiplied(28, 28, 30, 217)
        };
        let fg = if response.hovered() { TEXT_1 } else { TEXT_1 };
        let painter = ui.painter_at(rect);
        painter.rect_filled(rect, pill_radius(height), bg);
        painter.rect_stroke(
            rect,
            pill_radius(height),
            Stroke::new(0.5, HAIRLINE),
            egui::StrokeKind::Inside,
        );
        Icon::draw(
            Icon::ChevronLeft,
            &painter,
            egui::pos2(rect.left() + 16.0, rect.center().y),
            14.0,
            fg,
        );
        painter.text(
            egui::pos2(rect.left() + 30.0, rect.center().y),
            egui::Align2::LEFT_CENTER,
            label,
            egui::FontId::proportional(12.5),
            fg,
        );
    }
    response.clicked()
}

/// `.item-badge` (style.css 631-643): "N items" counter pill.
pub fn count_badge(ui: &mut egui::Ui, text: &str) {
    let pad = egui::Margin::symmetric(10, 4);
    egui::Frame::default()
        .fill(Color32::from_rgba_unmultiplied(255, 255, 255, 20))
        .stroke(Stroke::new(0.5, HAIRLINE))
        .corner_radius(pill_radius(22.0))
        .inner_margin(pad)
        .show(ui, |ui| {
            ui.label(
                egui::RichText::new(text)
                    .size(T_MICRO)
                    .strong()
                    .color(TEXT_2),
            );
        });
}

/// `.card-checkbox` (style.css 2364-2372): 24px circle; checked = blue.
pub fn circle_checkbox(ui: &mut egui::Ui, checked: bool) -> bool {
    let (rect, response) = ui.allocate_exact_size(egui::vec2(CHECKBOX, CHECKBOX), Sense::click());
    if ui.is_rect_visible(rect) {
        let painter = ui.painter_at(rect);
        let (bg, border) = if checked {
            (BLUE, Stroke::new(1.5, BLUE))
        } else {
            (
                Color32::from_rgba_unmultiplied(0, 0, 0, 115),
                Stroke::new(1.5, Color32::from_rgba_unmultiplied(255, 255, 255, 102)),
            )
        };
        painter.circle_filled(rect.center(), CHECKBOX / 2.0, bg);
        painter.circle_stroke(rect.center(), CHECKBOX / 2.0, border);
        if checked {
            Icon::draw(Icon::Check, &painter, rect.center(), 13.0, WHITE);
        }
    }
    response.clicked()
}

/// Glass pill surface (`.floating-dock` / `.batch-bar` / `.info-toast`,
/// style.css 2133-2199, 1112-1129, 1768-1802): translucent fill + hairline
/// + deep shadow (the blur itself cannot be reproduced in egui).
pub fn glass_frame() -> egui::Frame {
    egui::Frame::default()
        .fill(glass_pill_fill())
        .stroke(Stroke::new(
            0.5,
            Color32::from_rgba_unmultiplied(255, 255, 255, 46),
        ))
        .corner_radius(pill_radius(48.0))
        .inner_margin(egui::Margin::symmetric(14, 6))
        .shadow(egui::Shadow {
            offset: [0, 20],
            blur: 48,
            spread: 0,
            color: Color32::from_rgba_unmultiplied(0, 0, 0, 200),
        })
}

/// Modal card shell (`.modal-card`, style.css 1186-1191): 28px radius,
/// dark fill, heavy shadow.
pub fn modal_frame() -> egui::Frame {
    egui::Frame::default()
        .fill(Color32::from_rgba_unmultiplied(24, 24, 27, 242))
        .stroke(Stroke::new(0.5, HAIRLINE_STRONG))
        .corner_radius(egui::CornerRadius::same(R_MODAL))
        .inner_margin(egui::Margin::same(24))
        .shadow(egui::Shadow {
            offset: [0, 32],
            blur: 80,
            spread: 0,
            color: Color32::from_rgba_unmultiplied(0, 0, 0, 224),
        })
}

/// `.conn-dot` pulsing dot (guest `connPulse` animation, alpha oscillates).
pub fn status_dot(ui: &egui::Ui, painter: &egui::Painter, center: egui::Pos2, color: Color32) {
    let t = ((ui.input(|i| i.time) % 2.4) / 2.4) as f32;
    let alpha = ((1.0 - 0.65 * (t * std::f32::consts::PI).sin()) * 255.0) as u8;
    painter.circle_filled(
        center,
        3.0,
        Color32::from_rgba_unmultiplied(color.r(), color.g(), color.b(), alpha),
    );
}

/// `.toggle-switch` port (guest uses native checkboxes on dark cards; the
/// desktop keeps the iOS switch, restyled to the system colors).
pub fn toggle_switch(ui: &mut egui::Ui, on: &mut bool) -> egui::Response {
    let (rect, mut response) = ui.allocate_exact_size(egui::vec2(44.0, 24.0), Sense::click());
    if response.clicked() {
        *on = !*on;
        response.mark_changed();
    }
    if ui.is_rect_visible(rect) {
        let painter = ui.painter_at(rect);
        painter.rect_filled(
            rect,
            egui::CornerRadius::same(12),
            if *on { BLUE } else { SURFACE_3 },
        );
        let cx = if *on {
            rect.right() - 13.0
        } else {
            rect.left() + 13.0
        };
        painter.circle_filled(
            egui::pos2(cx, rect.center().y),
            9.0,
            if *on { WHITE } else { TEXT_2 },
        );
    }
    response
}

/// `.storage-inline` (style.css 1986-2018): 108×3 mini bar, blue fill.
pub fn mini_storage_bar(ui: &egui::Ui, rect: egui::Rect, used_fraction: f32) {
    let painter = ui.painter_at(rect);
    painter.rect_filled(
        rect,
        pill_radius(3.0),
        Color32::from_rgba_unmultiplied(255, 255, 255, 36),
    );
    let w = rect.width() * used_fraction.clamp(0.0, 1.0);
    painter.rect_filled(
        egui::Rect::from_min_size(rect.min, egui::vec2(w, rect.height())),
        pill_radius(3.0),
        BLUE,
    );
}

/// Progress ring (desktop dock pill mini-player).
pub fn paint_ring(
    p: &egui::Painter,
    center: egui::Pos2,
    radius: f32,
    fraction: f32,
    color: Color32,
) {
    let track = Stroke::new(2.4_f32, Color32::from_rgba_unmultiplied(255, 255, 255, 40));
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
        p.add(egui::Shape::line(points, Stroke::new(2.4_f32, color)));
    }
}
