// Vector icon set — geometry ported from the guest web UI's inline
// Feather-style SVGs (24×24 viewBox, stroke currentColor, round caps).
// Everything is painted with egui primitives in a 24-unit box scaled to the
// requested size, so there is no font-coverage risk.

use eframe::egui::{self, Color32, Pos2, Rect, Stroke, StrokeKind, Vec2};

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum Icon {
    Play,
    Pause,
    Folder,
    Image,
    Audio,
    Video,
    Film,
    File,
    Gear,
    Monitor,
    Search,
    Refresh,
    Download,
    Upload,
    Close,
    Minus,
    Maximize,
    Check,
    ChevronLeft,
    ChevronDown,
    ArrowUp,
    ArrowDown,
    Zap,
    Lock,
    Phone,
    Pin,
}

impl Icon {
    /// Stroke glyphs render best at ~1.8/24 units, matching stroke-width 1.7.
    pub fn draw(icon: Icon, p: &egui::Painter, center: Pos2, size: f32, color: Color32) {
        let _ = icon;
        let k = size / 24.0; // unit box scale
        let off = |x: f32, y: f32| Pos2::new(center.x + x * k, center.y + y * k);
        let s = Stroke::new(2.0 * k, color);
        let l = |p: &egui::Painter, a: Pos2, b: Pos2, s: Stroke| p.line_segment([a, b], s);
        match icon {
            // Guest thumb-play: filled triangle M8 5.14v14l11-7-11-7z
            Icon::Play => {
                p.add(egui::Shape::convex_polygon(
                    vec![off(-3.5, -6.5), off(-3.5, 6.5), off(7.0, 0.0)],
                    color,
                    Stroke::NONE,
                ));
            }
            Icon::Pause => {
                p.rect_filled(
                    Rect::from_center_size(off(-3.4, 0.0), Vec2::new(3.0 * k, 11.0 * k)),
                    1.0 * k,
                    color,
                );
                p.rect_filled(
                    Rect::from_center_size(off(3.4, 0.0), Vec2::new(3.0 * k, 11.0 * k)),
                    1.0 * k,
                    color,
                );
            }
            // Guest .icon-folder: one filled blue glyph, no chip — the
            // Material folder silhouette from ICON_SVGS.folder (app.js 4179),
            // mapped into the 18x16 glyph box with chamfered corners.
            Icon::Folder => {
                let pts = [
                    off(-2.4, -8.0), // tab flat ends; slant drops to the body
                    off(-7.2, -8.0), // tab top-left
                    off(-8.4, -7.2),
                    off(-9.0, -6.0),
                    off(-9.0, 6.0),
                    off(-8.4, 7.2),
                    off(-7.2, 8.0),
                    off(7.2, 8.0),
                    off(8.4, 7.2),
                    off(9.0, 6.0),
                    off(9.0, -4.8),
                    off(8.4, -6.0),
                    off(0.0, -6.0), // body top edge meets the tab slant
                ];
                p.add(egui::Shape::convex_polygon(
                    pts.to_vec(),
                    color,
                    Stroke::NONE,
                ));
            }
            // Feather image.
            Icon::Image => {
                p.rect_stroke(
                    Rect::from_min_max(off(-9.0, -9.0), off(9.0, 9.0)),
                    2.0 * k,
                    s,
                    StrokeKind::Middle,
                );
                p.circle_stroke(off(-4.0, -4.0), 1.6 * k, s);
                l(p, off(9.0, 3.0), off(3.0, -2.0), s);
                l(p, off(3.0, -2.0), off(-9.0, 9.0), s);
            }
            // Music bars (audio).
            Icon::Audio => {
                for (dx, h) in [(-7.0, 6.0), (-2.3, 12.0), (2.3, 9.0), (7.0, 5.0)] {
                    p.rect_filled(
                        Rect::from_center_size(off(dx, 0.0), Vec2::new(2.6 * k, h * k)),
                        1.0 * k,
                        color,
                    );
                }
            }
            // Feather video: body rect + filled lens wedge.
            Icon::Video => {
                p.rect_stroke(
                    Rect::from_min_max(off(-10.0, -7.0), off(4.0, 7.0)),
                    2.0 * k,
                    s,
                    StrokeKind::Middle,
                );
                p.add(egui::Shape::convex_polygon(
                    vec![
                        off(6.0, -3.0),
                        off(11.0, -6.5),
                        off(11.0, 6.5),
                        off(6.0, 3.0),
                    ],
                    color,
                    Stroke::NONE,
                ));
            }
            // Feather film.
            Icon::Film => {
                p.rect_stroke(
                    Rect::from_min_max(off(-9.0, -9.0), off(9.0, 9.0)),
                    2.0 * k,
                    s,
                    StrokeKind::Middle,
                );
                l(p, off(-4.0, -9.0), off(-4.0, 9.0), s);
                l(p, off(4.0, -9.0), off(4.0, 9.0), s);
                l(p, off(-9.0, 0.0), off(9.0, 0.0), s);
            }
            // Feather file.
            Icon::File => {
                p.add(egui::Shape::convex_polygon(
                    vec![
                        off(-7.0, -10.0),
                        off(3.0, -10.0),
                        off(7.0, -6.0),
                        off(7.0, 10.0),
                        off(-7.0, 10.0),
                    ],
                    Color32::TRANSPARENT,
                    s,
                ));
                l(p, off(3.0, -10.0), off(3.0, -6.0), s);
                l(p, off(3.0, -6.0), off(7.0, -6.0), s);
            }
            // Feather settings approximated: hub circle + 8 spokes.
            Icon::Gear => {
                p.circle_stroke(center, 3.4 * k, s);
                for i in 0..8 {
                    let a = (i as f32) * std::f32::consts::FRAC_PI_4;
                    let (dx, dy) = (a.cos(), a.sin());
                    l(p, off(dx * 6.0, dy * 6.0), off(dx * 10.0, dy * 10.0), s);
                }
            }
            // Feather monitor.
            Icon::Monitor => {
                p.rect_stroke(
                    Rect::from_min_max(off(-10.0, -8.0), off(10.0, 6.0)),
                    2.0 * k,
                    s,
                    StrokeKind::Middle,
                );
                l(p, off(0.0, 6.0), off(0.0, 10.0), s);
                l(p, off(-5.0, 10.0), off(5.0, 10.0), s);
            }
            // Feather search.
            Icon::Search => {
                p.circle_stroke(off(-2.0, -2.0), 7.0 * k, s);
                l(p, off(3.0, 3.0), off(9.0, 9.0), s);
            }
            // Feather refresh-cw approximated: open circle + arrowhead.
            Icon::Refresh => {
                p.circle_stroke(center, 8.0 * k, s);
                l(p, off(6.0, -6.0), off(9.5, -3.0), s);
                l(p, off(6.0, -6.0), off(2.0, -7.5), s);
            }
            // Feather download: shaft + arrowhead + tray.
            Icon::Download => {
                l(p, off(0.0, -9.0), off(0.0, 5.0), s);
                l(p, off(-5.0, 0.0), off(0.0, 5.0), s);
                l(p, off(5.0, 0.0), off(0.0, 5.0), s);
                l(p, off(-9.0, 9.0), off(9.0, 9.0), s);
            }
            // Feather upload: shaft + arrowhead + tray.
            Icon::Upload => {
                l(p, off(0.0, 6.0), off(0.0, -8.0), s);
                l(p, off(-5.0, -3.0), off(0.0, -8.0), s);
                l(p, off(5.0, -3.0), off(0.0, -8.0), s);
                l(p, off(-9.0, 9.0), off(9.0, 9.0), s);
            }
            Icon::Close => {
                l(p, off(-6.0, -6.0), off(6.0, 6.0), s);
                l(p, off(6.0, -6.0), off(-6.0, 6.0), s);
            }
            Icon::Minus => {
                l(p, off(-6.0, 0.0), off(6.0, 0.0), s);
            }
            // Windows-style maximize: four corner brackets.
            Icon::Maximize => {
                l(p, off(-6.0, -8.0), off(-8.0, -8.0), s);
                l(p, off(-8.0, -8.0), off(-8.0, -6.0), s);
                l(p, off(6.0, -8.0), off(8.0, -8.0), s);
                l(p, off(8.0, -8.0), off(8.0, -6.0), s);
                l(p, off(6.0, 8.0), off(8.0, 8.0), s);
                l(p, off(8.0, 8.0), off(8.0, 6.0), s);
                l(p, off(-6.0, 8.0), off(-8.0, 8.0), s);
                l(p, off(-8.0, 8.0), off(-8.0, 6.0), s);
            }
            // Feather check.
            Icon::Check => {
                l(p, off(-7.0, 0.5), off(-2.0, 5.5), s);
                l(p, off(-2.0, 5.5), off(7.0, -5.5), s);
            }
            Icon::ChevronLeft => {
                l(p, off(2.5, -6.5), off(-2.5, 0.0), s);
                l(p, off(-2.5, 0.0), off(2.5, 6.5), s);
            }
            Icon::ChevronDown => {
                l(p, off(-6.0, -2.5), off(0.0, 2.5), s);
                l(p, off(0.0, 2.5), off(6.0, -2.5), s);
            }
            Icon::ArrowUp => {
                l(p, off(0.0, 8.0), off(0.0, -8.0), s);
                l(p, off(-5.0, -3.0), off(0.0, -8.0), s);
                l(p, off(5.0, -3.0), off(0.0, -8.0), s);
            }
            Icon::ArrowDown => {
                l(p, off(0.0, -8.0), off(0.0, 8.0), s);
                l(p, off(-5.0, 3.0), off(0.0, 8.0), s);
                l(p, off(5.0, 3.0), off(0.0, 8.0), s);
            }
            // Guest zap (Hotspot turbo badge).
            Icon::Zap => {
                p.add(egui::Shape::convex_polygon(
                    vec![
                        off(2.0, -10.0),
                        off(-6.0, 1.0),
                        off(-1.0, 1.0),
                        off(-2.0, 10.0),
                        off(6.0, -1.0),
                        off(1.0, -1.0),
                    ],
                    color,
                    Stroke::NONE,
                ));
            }
            // Feather lock.
            Icon::Lock => {
                p.rect_stroke(
                    Rect::from_min_max(off(-7.0, -2.0), off(7.0, 9.0)),
                    2.0 * k,
                    s,
                    StrokeKind::Middle,
                );
                p.circle_stroke(off(0.0, -3.0), 5.0 * k, s);
            }
            // Feather smartphone.
            Icon::Phone => {
                p.rect_stroke(
                    Rect::from_min_max(off(-6.0, -10.0), off(6.0, 10.0)),
                    2.0 * k,
                    s,
                    StrokeKind::Middle,
                );
                l(p, off(-2.0, 6.5), off(2.0, 6.5), s);
            }
            // Map pin (discovered peers).
            Icon::Pin => {
                p.add(egui::Shape::convex_polygon(
                    vec![off(0.0, 9.0), off(-6.0, -2.0), off(6.0, -2.0)],
                    color,
                    Stroke::NONE,
                ));
                p.circle_stroke(off(0.0, -3.5), 6.5 * k, s);
            }
        }
    }
}
