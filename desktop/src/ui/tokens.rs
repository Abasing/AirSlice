// Design tokens — a 1:1 port of the Guest Web UI's style.css custom
// properties (app/src/main/assets/web/style.css). Every value here is
// quoted from the web guest; nothing is invented for the desktop.
//
// The web UI achieves "frosted glass" with backdrop-filter; egui cannot
// blur, so glass surfaces use the same translucent fill plus the same
// hairline border and shadow, which preserves the layered look.

use eframe::egui::{self, Color32};

// style.css --bg-oled / --surface-* / --surface-deep
pub const BG_OLED: Color32 = Color32::from_rgb(0, 0, 0);
pub const SURFACE_1: Color32 = Color32::from_rgb(28, 28, 30); // #1C1C1E
pub const SURFACE_2: Color32 = Color32::from_rgb(44, 44, 46); // #2C2C2E
pub const SURFACE_3: Color32 = Color32::from_rgb(58, 58, 60); // #3A3A3C
pub const SURFACE_DEEP: Color32 = Color32::from_rgb(18, 18, 20); // #121214

// The navbar paints rgba(14,14,16,0.78) over the black canvas; egui has no
// backdrop blur, so the solidified blend (14,14,16) is used for chrome.
pub const NAVBAR_BG: Color32 = Color32::from_rgb(14, 14, 16);

// Glass pills (dock, batch bar, toasts) sit on rgba(34,34,38,0.78).
pub fn glass_pill_fill() -> Color32 {
    Color32::from_rgba_unmultiplied(34, 34, 38, 200)
}

pub const HAIRLINE: Color32 = Color32::from_rgb(23, 23, 23); // 9% white, premultiplied
pub const HAIRLINE_STRONG: Color32 = Color32::from_rgb(41, 41, 41); // 16% white, premultiplied
pub const CARD_HOVER: Color32 = Color32::from_rgb(35, 35, 38); // #232326

// iOS system accents (style.css --blue / --green / --amber / --red).
pub const BLUE: Color32 = Color32::from_rgb(10, 132, 255); // #0A84FF
pub const BLUE_DEEP: Color32 = Color32::from_rgb(0, 113, 227); // #0071E3
pub const GREEN: Color32 = Color32::from_rgb(48, 209, 88); // #30D158
pub const AMBER: Color32 = Color32::from_rgb(255, 159, 10); // #FF9F0A
pub const RED: Color32 = Color32::from_rgb(255, 69, 58); // #FF453A
pub const YELLOW: Color32 = Color32::from_rgb(255, 214, 10); // reconnecting #FFD60A
pub const OFFLINE_RED: Color32 = Color32::from_rgb(255, 139, 132); // #FF8B84
pub const WHITE: Color32 = Color32::from_rgb(255, 255, 255);
pub const INK: Color32 = Color32::from_rgb(0, 0, 0); // active pill text #000

// Text tiers (style.css --text-1/2/3 and contexts).
pub const TEXT_1: Color32 = WHITE;
pub const TEXT_2: Color32 = Color32::from_rgb(142, 142, 147); // #8E8E93
pub const TEXT_3: Color32 = Color32::from_rgb(99, 99, 102); // #636366
pub const CODEC_BLUE: Color32 = Color32::from_rgb(159, 199, 255); // #9FC7FF
pub const VIDEO_PURPLE: Color32 = Color32::from_rgb(191, 90, 242);

// Thumbnail stage gradients (style.css 2227-2231 / parent 2335-2337).
pub const THUMB_GRAD_TOP: Color32 = Color32::from_rgb(37, 37, 41); // #252529
pub const THUMB_GRAD_BOTTOM: Color32 = Color32::from_rgb(22, 22, 24); // #161618
pub const FOLDER_GRAD_TOP: Color32 = Color32::from_rgb(30, 30, 34); // #1E1E22
pub const FOLDER_GRAD_BOTTOM: Color32 = Color32::from_rgb(18, 18, 20); // #121214

// Radii (style.css): pills/inputs 999, cards 16, sheets 24, modals 28,
// card badge 7, ctx menu 14, lightbox 18.
pub const R_CARD: u8 = 16;
pub const R_SHEET: u8 = 24;
pub const R_MODAL: u8 = 28;
pub const R_BADGE: u8 = 7;
pub const R_MENU: u8 = 14;

pub const fn pill_radius(height: f32) -> egui::CornerRadius {
    egui::CornerRadius::same((height / 2.0) as u8)
}

// Type scale (style.css). Sizes only — egui has no letter-spacing.
pub const T_BRAND: f32 = 18.0; // clamp(17, 2.4vw, 19)
pub const T_BODY: f32 = 13.0;
pub const T_SECONDARY: f32 = 12.0;
pub const T_MICRO: f32 = 11.0;
pub const T_TINY: f32 = 10.0;
pub const T_BADGE: f32 = 9.0;

// Layout constants derived from the guest stylesheet.
pub const NAV_ICON_BUTTON: f32 = 36.0;
pub const SEARCH_MIN_H: f32 = 40.0;
pub const FILTER_MIN_H: f32 = 28.0;
pub const GRID_MIN_CARD: f32 = 260.0;
pub const GRID_GAP: f32 = 14.0;
pub const CARD_FOOTER_H: f32 = 44.0;
pub const CHECKBOX: f32 = 24.0;

/// Guest card kind tints (style.css 990-994): chip background, border.
pub fn kind_tint(kind: &str) -> (Color32, Color32) {
    match kind {
        "video" => (
            Color32::from_rgba_unmultiplied(191, 90, 242, 41),
            Color32::from_rgba_unmultiplied(191, 90, 242, 71),
        ),
        "image" => (
            Color32::from_rgba_unmultiplied(48, 209, 88, 36),
            Color32::from_rgba_unmultiplied(48, 209, 88, 66),
        ),
        "audio" => (
            Color32::from_rgba_unmultiplied(10, 132, 255, 41),
            Color32::from_rgba_unmultiplied(10, 132, 255, 77),
        ),
        "pdf" => (
            Color32::from_rgba_unmultiplied(255, 69, 58, 38),
            Color32::from_rgba_unmultiplied(255, 69, 58, 71),
        ),
        "archive" => (
            Color32::from_rgba_unmultiplied(255, 159, 10, 36),
            Color32::from_rgba_unmultiplied(255, 159, 10, 66),
        ),
        _ => (
            Color32::from_rgba_unmultiplied(255, 255, 255, 18),
            Color32::from_rgba_unmultiplied(255, 255, 255, 31),
        ),
    }
}

/// Two-stop vertical gradient painted in bands (egui has no gradient fills).
pub fn paint_vertical_gradient(
    painter: &egui::Painter,
    rect: egui::Rect,
    top: Color32,
    bottom: Color32,
) {
    let bands = 24;
    let band_h = rect.height() / bands as f32;
    for i in 0..bands {
        let t = i as f32 / (bands - 1) as f32;
        let color = Color32::from_rgba_unmultiplied(
            top.r() + ((bottom.r() as f32 - top.r() as f32) * t) as u8,
            top.g() + ((bottom.g() as f32 - top.g() as f32) * t) as u8,
            top.b() + ((bottom.b() as f32 - top.b() as f32) * t) as u8,
            255,
        );
        painter.rect_filled(
            egui::Rect::from_min_size(
                egui::pos2(rect.left(), rect.top() + i as f32 * band_h),
                egui::vec2(rect.width(), band_h + 0.5),
            ),
            0.0,
            color,
        );
    }
}

/// Connection badge state, mirroring the guest .connection-badge variants.
pub enum ConnState {
    Connected,
    Reconnecting,
    Offline,
}

impl ConnState {
    pub fn new(has_host: bool) -> Self {
        if has_host {
            Self::Connected
        } else {
            Self::Offline
        }
    }

    pub fn colors(&self) -> (Color32, Color32, Color32) {
        match self {
            // bg / border / text — style.css 189-225
            Self::Connected => (
                Color32::from_rgba_unmultiplied(48, 209, 88, 36),
                Color32::from_rgba_unmultiplied(48, 209, 88, 82),
                GREEN,
            ),
            Self::Reconnecting => (
                Color32::from_rgba_unmultiplied(255, 214, 10, 41),
                Color32::from_rgba_unmultiplied(255, 214, 10, 87),
                YELLOW,
            ),
            Self::Offline => (
                Color32::from_rgba_unmultiplied(255, 69, 58, 36),
                Color32::from_rgba_unmultiplied(255, 69, 58, 82),
                OFFLINE_RED,
            ),
        }
    }
}

pub fn kind_color(kind: &str) -> Color32 {
    match kind {
        "video" => VIDEO_PURPLE,
        "image" => GREEN,
        "audio" => BLUE,
        "pdf" => RED,
        "archive" => AMBER,
        "folder" => BLUE,
        _ => TEXT_2,
    }
}

/// Uppercase extension label for the card badge (guest: max 5 chars).
pub fn ext_label(name: &str, is_directory: bool) -> String {
    if is_directory {
        return String::new();
    }
    name.rsplit('.')
        .next()
        .unwrap_or_default()
        .to_uppercase()
        .chars()
        .take(5)
        .collect()
}
