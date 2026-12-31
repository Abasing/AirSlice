// Design system shared by every view — tokens lifted from the Guest Web UI
// (app/src/main/assets/web/style.css), the project's visual reference:
// OLED black canvas, layered dark surfaces, hairline strokes, iOS system
// accents. egui 0.38 (CornerRadius, i8 Margin) throughout.

use eframe::egui;

// Surfaces (dark, OLED-first) — exact Guest Web UI values:
// #1C1C1E / #2C2C2E / #3A3A3C / #121214.
pub const BG_MICA: egui::Color32 = egui::Color32::from_rgb(14, 14, 16); // chrome + rail (Guest navbar)
pub const BG_CANVAS: egui::Color32 = egui::Color32::from_rgb(0, 0, 0); // main stage
pub const SURFACE_1: egui::Color32 = egui::Color32::from_rgb(28, 28, 30);
pub const SURFACE_2: egui::Color32 = egui::Color32::from_rgb(44, 44, 46);
pub const SURFACE_3: egui::Color32 = egui::Color32::from_rgb(58, 58, 60);
pub const SURFACE_DEEP: egui::Color32 = egui::Color32::from_rgb(18, 18, 20);
pub const SURFACE_HOVER: egui::Color32 = egui::Color32::from_rgb(35, 35, 38); // Guest card hover #232326
pub const SURFACE_PRESSED: egui::Color32 = egui::Color32::from_rgb(20, 20, 22);

// Hairlines (9% / 16% white, premultiplied RGB = alpha for egui blending).
pub const HAIRLINE: egui::Color32 = egui::Color32::from_rgba_premultiplied(23, 23, 23, 23);
pub const HAIRLINE_STRONG: egui::Color32 = egui::Color32::from_rgba_premultiplied(41, 41, 41, 41);

// Accents — exact Guest Web UI values.
pub const ACCENT: egui::Color32 = egui::Color32::from_rgb(10, 132, 255); // --blue #0A84FF
pub const ACCENT_DEEP: egui::Color32 = egui::Color32::from_rgb(0, 113, 227); // --blue-deep #0071E3
pub const SKY: egui::Color32 = egui::Color32::from_rgb(56, 189, 248);
pub const GREEN: egui::Color32 = egui::Color32::from_rgb(48, 209, 88); // --green #30D158
pub const AMBER: egui::Color32 = egui::Color32::from_rgb(255, 159, 10); // --amber #FF9F0A
pub const RED: egui::Color32 = egui::Color32::from_rgb(255, 69, 58); // --red #FF453A
pub const WHITE: egui::Color32 = egui::Color32::from_rgb(255, 255, 255);

// Text — exact Guest Web UI values (#FFFFFF / #8E8E93 / #636366).
pub const TEXT_MAIN: egui::Color32 = egui::Color32::from_rgb(255, 255, 255);
pub const TEXT_DIM: egui::Color32 = egui::Color32::from_rgb(142, 142, 147);
pub const TEXT_FAINT: egui::Color32 = egui::Color32::from_rgb(99, 99, 102);
pub const TEXT_ERROR: egui::Color32 = RED;

// Media kind colors (tile gradients / glyphs).
pub const KIND_VIDEO: egui::Color32 = ACCENT;
pub const KIND_IMAGE: egui::Color32 = GREEN;
pub const KIND_AUDIO: egui::Color32 = egui::Color32::from_rgb(191, 90, 242);
pub const KIND_SUB: egui::Color32 = egui::Color32::from_rgb(94, 92, 230);
pub const KIND_FOLDER: egui::Color32 = SKY;
pub const KIND_OTHER: egui::Color32 = egui::Color32::from_rgb(120, 120, 128);

pub const TITLE_BAR_H: f32 = 42.0;
pub const RAIL_W: f32 = 220.0;
pub const RAIL_W_COLLAPSED: f32 = 60.0;
pub const ROW_H: f32 = 34.0;

pub fn configure_theme(ctx: &egui::Context) {
    // Prefer the OS text stack (Segoe UI Variable falls back to Segoe UI on
    // Windows); keeps the app native instead of bundled-Latin fonts.
    let fonts = build_fonts();
    ctx.set_fonts(fonts);

    let mut style = egui::Style::clone(&ctx.style_of(egui::Theme::Dark));
    style.visuals = egui::Visuals::dark();
    style.visuals.panel_fill = BG_MICA;
    style.visuals.window_fill = SURFACE_1;
    style.visuals.extreme_bg_color = BG_CANVAS;
    style.visuals.faint_bg_color = SURFACE_2;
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
        widget.corner_radius = egui::CornerRadius::same(9);
    }
    style.spacing.item_spacing = egui::vec2(8.0, 8.0);
    style.spacing.button_padding = egui::vec2(14.0, 6.0);
    ctx.set_style_of(egui::Theme::Dark, style);
}

// Segoe UI when running on Windows (file read is non-const, so this lives in
// a function); bundled defaults everywhere else.
fn build_fonts() -> egui::FontDefinitions {
    // Windows-only mutation below (font injection); cargo fix on other hosts
    // must not strip the `mut`.
    #[cfg_attr(not(windows), allow(unused_mut))]
    let mut fonts = egui::FontDefinitions::default();
    #[cfg(windows)]
    {
        let font_dir = r"C:\Windows\Fonts";
        for (name, file, bold) in [
            ("segoe_ui", "segoeui.ttf", false),
            ("segoe_ui_bold", "segoeuib.ttf", true),
        ] {
            if let Ok(bytes) = std::fs::read(format!(r"{font_dir}\{file}")) {
                fonts
                    .font_data
                    .insert(name.to_string(), std::sync::Arc::new(egui::FontData::from_owned(bytes)));
                if let Some(list) = fonts.families.get_mut(&egui::FontFamily::Proportional) {
                    if bold {
                        list.insert(0, name.to_string());
                    } else {
                        list.push(name.to_string());
                    }
                }
            }
        }
    }
    fonts
}

// ---- Reusable pieces -------------------------------------------------------

/// Rounded card surface matching the prototype's `card-surface` / `fluent-card`.
pub fn card<R>(ui: &mut egui::Ui, add: impl FnOnce(&mut egui::Ui) -> R) -> R {
    egui::Frame::default()
        .fill(SURFACE_1)
        .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
        .corner_radius(egui::CornerRadius::same((16.0) as u8))
        .inner_margin(egui::Margin::same(16))
        .show(ui, add).inner
}

pub fn dim_label(ui: &mut egui::Ui, text: impl Into<String>, size: f32) {
    ui.label(egui::RichText::new(text.into()).size(size).color(TEXT_DIM));
}

/// Uppercase micro-section label ("SCOPED SHARED FOLDERS").
pub fn section_label(ui: &mut egui::Ui, text: &str) {
    ui.label(
        egui::RichText::new(text.to_ascii_uppercase())
            .size(10.5)
            .strong()
            .color(TEXT_FAINT),
    );
}

/// Painted pill button with an optional colored status dot.
pub fn pill_button(
    ui: &mut egui::Ui,
    label: &str,
    dot: Option<egui::Color32>,
    fill: egui::Color32,
    stroke: egui::Color32,
    text_color: egui::Color32,
) -> egui::Response {
    ui.horizontal(|ui| {
        if let Some(dot) = dot {
            let (rect, _) =
                ui.allocate_exact_size(egui::vec2(8.0, 8.0), egui::Sense::hover());
            ui.painter().circle_filled(rect.center(), 3.5, dot);
        }
        let text = egui::RichText::new(label).size(11.5).strong().color(text_color);
        let button = egui::Button::new(text)
            .fill(fill)
            .stroke(egui::Stroke::new(1.0_f32, stroke))
            .corner_radius(egui::CornerRadius::same((20.0) as u8))
            .min_size(egui::vec2(0.0, 22.0));
        ui.add(button)
    })
    .inner
}

/// Fluent-style painted toggle switch (44x24, blue when on).
pub fn toggle_switch(ui: &mut egui::Ui, on: &mut bool) -> egui::Response {
    let (rect, mut response) = ui.allocate_exact_size(egui::vec2(44.0, 24.0), egui::Sense::click());
    let track = if *on { ACCENT } else { SURFACE_3 };
    let border = if response.hovered() { HAIRLINE_STRONG } else { HAIRLINE };
    ui.painter().rect_filled(rect, 12.0, track);
    ui.painter().rect_stroke(rect, 12.0, egui::Stroke::new(1.0_f32, border), egui::StrokeKind::Middle);
    let thumb_x = if *on { rect.right() - 13.0 } else { rect.left() + 13.0 };
    ui.painter().circle_filled(
        egui::pos2(thumb_x, rect.center().y),
        9.0,
        if *on { WHITE } else { TEXT_DIM },
    );
    if response.clicked() {
        *on = !*on;
        response.mark_changed();
    }
    if response.hovered() {
        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
    }
    response
}

/// Segmented control (e.g. Name|Size, Top|Right). Returns Some(index) on click.
pub fn segmented(ui: &mut egui::Ui, options: &[&str], selected: usize) -> Option<usize> {
    let mut picked = None;
    ui.horizontal(|ui| {
        let frame = egui::Frame::default()
            .fill(SURFACE_2)
            .stroke(egui::Stroke::new(1.0_f32, HAIRLINE))
            .corner_radius(egui::CornerRadius::same((999.0) as u8))
            .inner_margin(egui::Margin::symmetric(2, 2));
        frame.show(ui, |ui| {
            for (index, option) in options.iter().enumerate() {
                let active = index == selected;
                let text = egui::RichText::new(*option).size(11.5);
                let text = if active {
                    text.strong().color(TEXT_MAIN)
                } else {
                    text.color(TEXT_DIM)
                };
                let fill = if active { ACCENT } else { egui::Color32::TRANSPARENT };
                if ui
                    .add(
                        egui::Button::new(text)
                            .fill(fill)
                            .corner_radius(egui::CornerRadius::same((999.0) as u8))
                            .min_size(egui::vec2(0.0, 22.0)),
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

/// White primary CTA, exactly like the prototype's `btn-primary-white`.
pub fn primary_white_button(ui: &mut egui::Ui, label: &str, height: f32) -> bool {
    let width = ui.available_width();
    let (rect, response) =
        ui.allocate_exact_size(egui::vec2(width, height), egui::Sense::click());
    let fill = if response.hovered() {
        egui::Color32::WHITE
    } else if response.is_pointer_button_down_on() {
        egui::Color32::from_rgb(224, 224, 226)
    } else {
        WHITE
    };
    ui.painter().rect_filled(rect, 12.0, fill);
    ui.painter().rect_stroke(rect, 12.0, egui::Stroke::new(1.0_f32, HAIRLINE_STRONG), egui::StrokeKind::Middle);
    ui.painter().text(
        rect.center(),
        egui::Align2::CENTER_CENTER,
        label,
        egui::FontId::proportional(13.5),
        egui::Color32::from_rgb(9, 9, 11),
    );
    if response.hovered() {
        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
    }
    response.clicked()
}

/// Small circular icon button painted with vectors. Returns true on click.
pub fn icon_button(ui: &mut egui::Ui, glyph: IconGlyph, size: f32) -> bool {
    let (rect, response) = ui.allocate_exact_size(egui::vec2(size, size), egui::Sense::click());
    let hover_fill = egui::Color32::from_rgba_unmultiplied(255, 255, 255, 18);
    if response.hovered() {
        ui.painter().rect_filled(rect, 8.0, hover_fill);
        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
    }
    draw_glyph(ui.painter(), rect.center(), glyph, TEXT_MAIN);
    response.clicked()
}

/// Blue primary CTA — the Guest Web UI's `btn-primary-ios`: accent-blue pill,
/// 13px/600 white label, hover steps to `--blue-deep`.
pub fn primary_accent_button(ui: &mut egui::Ui, label: &str, height: f32) -> bool {
    let width = ui.available_width();
    let (rect, response) =
        ui.allocate_exact_size(egui::vec2(width, height), egui::Sense::click());
    let fill = if response.is_pointer_button_down_on() {
        ACCENT_DEEP
    } else if response.hovered() {
        ACCENT_DEEP
    } else {
        ACCENT
    };
    ui.painter().rect_filled(rect, height / 2.0, fill);
    ui.painter().text(
        rect.center(),
        egui::Align2::CENTER_CENTER,
        label,
        egui::FontId::proportional(13.0),
        WHITE,
    );
    if response.hovered() {
        ui.ctx().set_cursor_icon(egui::CursorIcon::PointingHand);
    }
    response.clicked()
}

#[derive(Clone, Copy)]
pub enum IconGlyph {
    Play,
    Pause,
    Folder,
    Image,
    Audio,
    Gear,
    Monitor,
    Phone,
    Stream,
    Lock,
    Globe,
    Search,
    Up,
    Plus,
    Close,
    Minus,
    Maximize,
    Check,
    Rail,
    Refresh,
    Download,
    Film,
}

/// Vector glyph painter — no font-coverage risk, everything is strokes.
pub fn draw_glyph(
    p: &egui::Painter,
    center: egui::Pos2,
    glyph: IconGlyph,
    color: egui::Color32,
) {
    let s = egui::Stroke::new(1.7_f32, color);
    let l = |x1: f32, y1: f32, x2: f32, y2: f32| {
        p.line_segment(
            [
                egui::pos2(center.x + x1, center.y + y1),
                egui::pos2(center.x + x2, center.y + y2),
            ],
            s,
        );
    };
    let c = |r: f32, filled: bool| {
        if filled {
            p.circle_filled(center, r, color);
        } else {
            p.circle_stroke(center, r, s);
        }
    };
    match glyph {
        IconGlyph::Play => {
            // Small filled triangle.
            let a = egui::pos2(center.x - 3.5, center.y - 5.0);
            let b = egui::pos2(center.x - 3.5, center.y + 5.0);
            let d = egui::pos2(center.x + 5.5, center.y);
            p.add(egui::Shape::convex_polygon(
                vec![a, b, d],
                color,
                egui::Stroke::NONE,
            ));
        }
        IconGlyph::Pause => {
            p.rect_filled(
                egui::Rect::from_center_size(
                    egui::pos2(center.x - 3.0, center.y),
                    egui::vec2(3.2, 10.0),
                ),
                1.5,
                color,
            );
            p.rect_filled(
                egui::Rect::from_center_size(
                    egui::pos2(center.x + 3.0, center.y),
                    egui::vec2(3.2, 10.0),
                ),
                1.5,
                color,
            );
        }
        IconGlyph::Folder => {
            // Guest .icon-folder: one big filled blue glyph (no chip).
            let body = egui::Rect::from_min_size(
                egui::pos2(center.x - 27.0, center.y - 9.0),
                egui::vec2(54.0, 36.0),
            );
            // Tab: a wedge up to the top-left of the body.
            let tab = [
                egui::pos2(center.x - 27.0, center.y - 9.0),
                egui::pos2(center.x - 14.0, center.y - 9.0),
                egui::pos2(center.x - 9.0, center.y - 18.0),
                egui::pos2(center.x - 27.0, center.y - 18.0),
            ];
            let mut tab_mesh = egui::Mesh::default();
            tab_mesh.colored_vertex(tab[0], color);
            tab_mesh.colored_vertex(tab[1], color);
            tab_mesh.colored_vertex(tab[2], color);
            tab_mesh.colored_vertex(tab[3], color);
            tab_mesh.add_triangle(0, 1, 2);
            tab_mesh.add_triangle(0, 2, 3);
            p.add(tab_mesh);
            p.rect_filled(body, 6.0, color);
            // A hairline notch so the tab reads against the body.
            p.line_segment(
                [egui::pos2(center.x - 26.0, center.y - 8.5), egui::pos2(center.x + 26.0, center.y - 8.5)],
                egui::Stroke::new(1.0, egui::Color32::from_rgba_unmultiplied(0, 0, 0, 60)),
            );
        }
        IconGlyph::Image => {
            p.rect_stroke(
                egui::Rect::from_center_size(center, egui::vec2(14.0, 11.0)),
                2.5,
                s,
            egui::StrokeKind::Middle,
            );
            c(1.8, false);
            l(-6.0, 5.0, -1.0, 0.5);
            l(-1.0, 0.5, 2.0, 3.0);
            l(2.0, 3.0, 7.0, -2.5);
        }
        IconGlyph::Audio => {
            p.rect_filled(
                egui::Rect::from_center_size(egui::pos2(center.x - 5.0, center.y - 1.0), egui::vec2(3.0, 7.0)),
                1.0,
                color,
            );
            p.rect_filled(
                egui::Rect::from_center_size(egui::pos2(center.x, center.y - 2.0), egui::vec2(3.0, 9.0)),
                1.0,
                color,
            );
            p.rect_filled(
                egui::Rect::from_center_size(egui::pos2(center.x + 5.0, center.y - 3.5), egui::vec2(3.0, 12.0)),
                1.0,
                color,
            );
        }
        IconGlyph::Gear => {
            c(4.2, false);
            for angle in [0.0_f32, 45.0, 90.0, 135.0] {
                let (sin, cos) = angle.to_radians().sin_cos();
                l(cos * 5.6, sin * 5.6, cos * 7.4, sin * 7.4);
            }
        }
        IconGlyph::Monitor => {
            p.rect_stroke(
                egui::Rect::from_center_size(egui::pos2(center.x, center.y - 1.5), egui::vec2(15.0, 10.0)),
                2.0,
                s,
            egui::StrokeKind::Middle,
            );
            l(-2.5, 3.5, -2.5, 6.5);
            l(2.5, 3.5, 2.5, 6.5);
            l(-4.0, 6.5, 4.0, 6.5);
        }
        IconGlyph::Phone => {
            p.rect_stroke(
                egui::Rect::from_center_size(center, egui::vec2(9.0, 15.0)),
                2.2,
                s,
            egui::StrokeKind::Middle,
            );
            l(-1.2, 5.0, 1.2, 5.0);
        }
        IconGlyph::Stream => {
            let a = egui::pos2(center.x - 5.0, center.y - 6.0);
            let b = egui::pos2(center.x - 5.0, center.y + 6.0);
            let d = egui::pos2(center.x + 6.5, center.y);
            p.add(egui::Shape::convex_polygon(
                vec![a, b, d],
                color,
                egui::Stroke::NONE,
            ));
        }
        IconGlyph::Lock => {
            p.rect_stroke(
                egui::Rect::from_center_size(egui::pos2(center.x, center.y + 1.5), egui::vec2(11.0, 9.0)),
                2.0,
                s,
            egui::StrokeKind::Middle,
            );
            // Shackle: two vertical stubs and a top bar.
            l(-3.5, -2.0, -3.5, -4.5);
            l(3.5, -2.0, 3.5, -4.5);
            l(-3.5, -4.5, 3.5, -4.5);
        }
        IconGlyph::Globe => {
            c(7.0, false);
            p.line_segment(
                [egui::pos2(center.x - 7.0, center.y), egui::pos2(center.x + 7.0, center.y)],
                s,
            );
            p.add(egui::Shape::line(
                vec![
                    egui::pos2(center.x - 3.0, center.y - 6.5),
                    egui::pos2(center.x - 4.5, center.y),
                    egui::pos2(center.x - 3.0, center.y + 6.5),
                ],
                s,
            ));
            p.add(egui::Shape::line(
                vec![
                    egui::pos2(center.x + 3.0, center.y - 6.5),
                    egui::pos2(center.x + 4.5, center.y),
                    egui::pos2(center.x + 3.0, center.y + 6.5),
                ],
                s,
            ));
        }
        IconGlyph::Search => {
            c(4.5, false);
            l(3.2, 3.2, 7.0, 7.0);
        }
        IconGlyph::Up => {
            p.add(egui::Shape::line(
                vec![
                    egui::pos2(center.x + 3.5, center.y - 2.0),
                    egui::pos2(center.x, center.y + 3.0),
                    egui::pos2(center.x - 3.5, center.y - 2.0),
                ],
                s,
            ));
        }
        IconGlyph::Plus => {
            l(-4.5, 0.0, 4.5, 0.0);
            l(0.0, -4.5, 0.0, 4.5);
        }
        IconGlyph::Close => {
            l(-4.0, -4.0, 4.0, 4.0);
            l(4.0, -4.0, -4.0, 4.0);
        }
        IconGlyph::Minus => l(-4.5, 0.0, 4.5, 0.0),
        IconGlyph::Maximize => {
            p.rect_stroke(
                egui::Rect::from_center_size(center, egui::vec2(9.0, 9.0)),
                1.5,
                s,
            egui::StrokeKind::Middle,
            );
        }
        IconGlyph::Check => {
            p.add(egui::Shape::line(
                vec![
                    egui::pos2(center.x - 5.0, center.y + 0.5),
                    egui::pos2(center.x - 1.0, center.y + 4.5),
                    egui::pos2(center.x + 5.5, center.y - 4.0),
                ],
                egui::Stroke::new(2.2_f32, color),
            ));
        }
        IconGlyph::Rail => {
            l(-7.0, -5.5, 7.0, -5.5);
            l(-7.0, 0.0, 7.0, 0.0);
            l(-7.0, 5.5, 7.0, 5.5);
        }
        IconGlyph::Refresh => {
            p.add(egui::Shape::line(
                vec![
                    egui::pos2(center.x + 5.5, center.y - 4.0),
                    egui::pos2(center.x + 5.5, center.y + 0.5),
                    egui::pos2(center.x + 1.0, center.y + 0.5),
                ],
                s,
            ));
            p.circle_stroke(center, 6.0, egui::Stroke::new(1.7_f32, color.gamma_multiply(0.55)));
        }
        IconGlyph::Download => {
            l(-4.5, -6.0, -4.5, 3.0);
            l(4.5, -6.0, 4.5, 3.0);
            p.add(egui::Shape::line(
                vec![
                    egui::pos2(center.x - 3.0, center.y + 0.5),
                    egui::pos2(center.x, center.y + 4.0),
                    egui::pos2(center.x + 3.0, center.y + 0.5),
                ],
                s,
            ));
            l(-4.5, 6.0, 4.5, 6.0);
        }
        IconGlyph::Film => {
            p.rect_stroke(
                egui::Rect::from_center_size(center, egui::vec2(14.0, 11.0)),
                2.0,
                s,
            egui::StrokeKind::Middle,
            );
            l(-4.5, -5.5, -4.5, 5.5);
            l(4.5, -5.5, 4.5, 5.5);
        }
    }
}

/// Soft two-stop gradient tile used behind media cards without thumbnails.
pub fn paint_gradient_tile(
    p: &egui::Painter,
    rect: egui::Rect,
    tint: egui::Color32,
) {
    // Guest .thumb-wrapper: linear-gradient(180deg, #26262A, #151517) — a
    // neutral dark stage; the kind tint colors only the glyph.
    let _ = tint;
    let a = egui::Color32::from_rgb(0x26, 0x26, 0x2A);
    let b = egui::Color32::from_rgb(0x15, 0x15, 0x17);
    // egui has no rect gradients on Shape; fake it with layered translucent
    // bands from tint to dark.
    let bands = 6;
    let band_h = rect.height() / bands as f32;
    for i in 0..bands {
        let t = i as f32 / (bands - 1) as f32;
        let color = egui::Color32::from_rgba_unmultiplied(
            (a.r() as f32 * (1.0 - t) + b.r() as f32 * t) as u8,
            (a.g() as f32 * (1.0 - t) + b.g() as f32 * t) as u8,
            (a.b() as f32 * (1.0 - t) + b.b() as f32 * t) as u8,
            255,
        );
        p.rect_filled(
            egui::Rect::from_min_size(
                egui::pos2(rect.left(), rect.top() + band_h * i as f32),
                egui::vec2(rect.width(), band_h + 1.0),
            ),
            0.0,
            color,
        );
    }
}

/// Ring progress (mini spinner alternative for the docked pill).
pub fn paint_ring(p: &egui::Painter, center: egui::Pos2, radius: f32, fraction: f32, color: egui::Color32) {
    let track = egui::Stroke::new(2.4_f32, egui::Color32::from_rgba_unmultiplied(255, 255, 255, 40));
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
        p.add(egui::Shape::line(
            points,
            egui::Stroke::new(2.4_f32, color),
        ));
    }
}

/// Monospace-ish number font (Segoe UI covers tabular digits well enough).
pub fn mono(text: &str) -> egui::RichText {
    egui::RichText::new(text.to_string()).size(11.5).color(TEXT_DIM)
}

/// App icon painted from the vector brand mark (circle + waves).
pub fn brand_mark(ui: &mut egui::Ui, size: f32, color: egui::Color32) {
    let (rect, _) = ui.allocate_exact_size(egui::vec2(size, size), egui::Sense::hover());
    let p = ui.painter();
    let center = rect.center();
    let r = size * 0.5;
    p.circle_filled(center, r, color.gamma_multiply(0.18));
    p.circle_filled(center, size * 0.09, color);
    let s = egui::Stroke::new(size * 0.075, color);
    for (radius, alpha) in [(r * 0.55, 1.0_f32), (r * 0.85, 0.45)] {
        let mut points = Vec::new();
        for i in 0..=24 {
            let t = i as f32 / 24.0;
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
