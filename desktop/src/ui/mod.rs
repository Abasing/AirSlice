// Desktop UI — a 1:1 egui port of the Guest Web UI (app/src/main/assets/web).
//
// tokens.rs   — every color/radius/type value quoted from style.css
// icons.rs    — Feather-style vector glyphs (the guest's inline SVG set)
// widgets.rs  — pills, capsules, toggles, glass surfaces, checkboxes
// chrome.rs   — native frame recolored seamless (DWM) + guest navbar
// grid.rs     — breadcrumbs, media cards, batch bar, floating dock
// screens.rs  — pairing modal, host/settings sheets, toasts
//
// app.rs keeps all state and background work; these modules only draw.

pub mod chrome;
pub mod grid;
pub mod icons;
pub mod screens;
pub mod tokens;
pub mod widgets;

pub use tokens::*;

use eframe::egui;

/// App-wide egui styling: dark visuals with the guest tokens.
pub fn configure_app_theme(ctx: &egui::Context) {
    let mut fonts = egui::FontDefinitions::default();
    let load = |fonts: &mut egui::FontDefinitions, path: &str, name: &str| {
        if let Ok(data) = std::fs::read(path) {
            fonts
                .font_data
                .insert(name.to_string(), egui::FontData::from_owned(data).into());
        }
    };
    // Windows ships the guest's closest match to the -apple-system stack.
    load(&mut fonts, "C:\\Windows\\Fonts\\segoeui.ttf", "segoe_ui");
    load(
        &mut fonts,
        "C:\\Windows\\Fonts\\segoeuib.ttf",
        "segoe_ui_bold",
    );
    if fonts.font_data.contains_key("segoe_ui") {
        for family in [egui::FontFamily::Proportional] {
            fonts
                .families
                .entry(family)
                .or_default()
                .insert(0, "segoe_ui".to_string());
        }
        if fonts.font_data.contains_key("segoe_ui_bold") {
            fonts
                .families
                .entry(egui::FontFamily::Proportional)
                .or_default()
                .push("segoe_ui_bold".to_string());
        }
    }
    // Monospace (PIN, diagnostics) — Consolas is the guest's SF Mono stand-in.
    load(&mut fonts, "C:\\Windows\\Fonts\\consola.ttf", "consolas");
    if fonts.font_data.contains_key("consolas") {
        fonts
            .families
            .entry(egui::FontFamily::Monospace)
            .or_default()
            .insert(0, "consolas".to_string());
    }
    ctx.set_fonts(fonts);

    ctx.all_styles_mut(|style| {
        let v = &mut style.visuals;
        v.dark_mode = true;
        v.panel_fill = NAVBAR_BG;
        v.window_fill = SURFACE_1;
        v.extreme_bg_color = BG_OLED;
        v.faint_bg_color = SURFACE_2;
        v.selection.bg_fill = BLUE.gamma_multiply(0.35);
        v.selection.stroke = egui::Stroke::new(1.0, BLUE);
        for state in [
            &mut v.widgets.inactive,
            &mut v.widgets.hovered,
            &mut v.widgets.active,
            &mut v.widgets.open,
        ] {
            state.corner_radius = egui::CornerRadius::same(9);
        }
        v.widgets.inactive.bg_stroke = egui::Stroke::new(0.5, HAIRLINE);
        v.widgets.hovered.bg_stroke = egui::Stroke::new(0.5, HAIRLINE_STRONG);
        v.window_stroke = egui::Stroke::new(0.5, HAIRLINE);
        style.spacing.item_spacing = egui::vec2(8.0, 8.0);
        style.spacing.button_padding = egui::vec2(14.0, 6.0);
    });
}
