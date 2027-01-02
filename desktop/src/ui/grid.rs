// The library view: breadcrumb card, media grid, batch bar and floating
// dock — a 1:1 port of the Guest Web UI's browsing surface (style.css
// 477-643 breadcrumbs, 691-702 grid, 888-1106 item cards, 1112-1129 batch
// bar, 2133-2199 dock).

use crate::api::FileItem;
use crate::app::AirSliceApp;
use crate::ui::icons::Icon;
use crate::ui::tokens::*;
use crate::ui::widgets;
use eframe::egui::{self, Color32, Sense, Stroke};

/// File kind for chip/glyph selection (guest ICON_SVGS categories).
pub fn file_kind(item: &FileItem) -> &'static str {
    if item.is_directory {
        return "folder";
    }
    let ext = item
        .name
        .rsplit('.')
        .next()
        .unwrap_or_default()
        .to_ascii_lowercase();
    match ext.as_str() {
        "mp4" | "mkv" | "avi" | "mov" | "webm" | "ts" | "m4v" => "video",
        "jpg" | "jpeg" | "png" | "gif" | "webp" | "bmp" | "heic" => "image",
        "mp3" | "flac" | "wav" | "ogg" | "m4a" | "opus" => "audio",
        "pdf" => "pdf",
        "zip" | "rar" | "7z" | "tar" | "gz" => "archive",
        _ => "file",
    }
}

/// "Storage Home / Internal / …" crumbs (guest app.js 4013-4041).
fn breadcrumbs_card(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    let (current_path, parent, item_count, search_active, search_status, query, search_kind) = app
        .shared
        .lock()
        .map(|s| {
            (
                s.current_path.clone(),
                s.parent_path.clone(),
                if s.search_active {
                    s.search_results.len()
                } else {
                    s.items.len()
                },
                s.search_active,
                s.search_status.clone(),
                s.search_input.clone(),
                s.search_kind.clone(),
            )
        })
        .unwrap_or((None, None, 0, false, None, String::new(), None));

    ui.horizontal(|ui| {
        ui.style_mut().spacing.item_spacing = egui::vec2(10.0, 0.0);
        // .btn-nav-back: enabled when a parent exists (or a search to leave).
        if widgets::back_button(ui, "Back") {
            if search_active {
                // Leaving a streamed search resets the filter pills to All,
                // like the guest's exitToFolder (app.js 3661-3670).
                app.filter = 0;
                app.clear_search_state();
                app.load_folder(None);
            } else if parent.is_some() {
                app.load_folder(parent.clone());
            }
        }
        // .breadcrumbs-list: segments joined with "/" separators.
        ui.with_layout(egui::Layout::left_to_right(egui::Align::Center), |ui| {
            ui.style_mut().spacing.item_spacing = egui::vec2(6.0, 0.0);
            if search_active {
                // Kind searches label by pill name, text searches by query
                // (guest searchSuffixLabel, app.js 3552).
                let kind_label = search_kind
                    .as_deref()
                    .map(|k| match k {
                        "video" => "Videos",
                        "photo" => "Photos",
                        "audio" => "Audio",
                        _ => "Media",
                    })
                    .map(|s| s.to_string());
                let label = if let Some(kind) = &kind_label {
                    if search_status.is_some() {
                        format!("Searching {kind}")
                    } else {
                        kind.clone()
                    }
                } else if search_status.is_some() {
                    format!("Searching \"{query}\"")
                } else {
                    format!("Search results for \"{query}\"")
                };
                ui.label(
                    egui::RichText::new(label)
                        .size(T_BODY)
                        .strong()
                        .color(TEXT_1),
                );
            } else {
                let crumb = |ui: &mut egui::Ui, label: &str, active: bool| {
                    let text = egui::RichText::new(label).size(T_BODY);
                    let text = if active {
                        text.strong().color(TEXT_1)
                    } else {
                        text.color(TEXT_2)
                    };
                    let response = ui.add(egui::Label::new(text).sense(Sense::click()));
                    if response.clicked() {
                        app.load_folder(None);
                    }
                };
                crumb(ui, "Storage Home", current_path.is_none());
                if let Some(path) = &current_path {
                    let mut segments: Vec<(String, String)> = Vec::new();
                    let mut acc = String::new();
                    for part in path.trim_start_matches('/').split('/') {
                        if part.is_empty() {
                            continue;
                        }
                        acc = format!("{acc}/{part}");
                        let display = if acc == "/storage/emulated/0" {
                            "Internal".to_string()
                        } else {
                            part.to_string()
                        };
                        segments.push((display, acc.clone()));
                    }
                    for (label, target) in segments.iter().take(6) {
                        ui.label(egui::RichText::new("/").size(T_BODY).color(TEXT_3));
                        let text = egui::RichText::new(label).size(T_BODY);
                        let text = if Some(target.clone()) == current_path {
                            text.strong().color(TEXT_1)
                        } else {
                            text.color(TEXT_2)
                        };
                        let response = ui.add(egui::Label::new(text).sense(Sense::click()));
                        if response.clicked() {
                            app.load_folder(Some(target.clone()));
                        }
                    }
                }
            }
        });

        // Right group: live status, refresh, Select All, item count.
        ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
            ui.style_mut().spacing.item_spacing = egui::vec2(10.0, 0.0);
            widgets::count_badge(ui, &format!("{item_count} items"));
            if let Some(status) = &search_status {
                ui.label(
                    egui::RichText::new(status)
                        .size(T_SECONDARY)
                        .strong()
                        .color(BLUE),
                );
            }
            // Select All ghost pill (guest .btn-select-toggle).
            let selectable = app
                .shared
                .lock()
                .ok()
                .map(|s| {
                    let items = if s.search_active {
                        s.search_results.clone()
                    } else {
                        s.items.clone()
                    };
                    items.iter().any(|i| !i.is_directory)
                })
                .unwrap_or(false);
            if selectable {
                let all_selected = app.selection_count() > 0;
                if widgets::ghost_button(
                    ui,
                    if all_selected {
                        "Deselect All"
                    } else {
                        "Select All"
                    },
                    38.0,
                ) {
                    app.select_all_selectable();
                }
            }
            let refresh_target = if search_active {
                None
            } else {
                current_path.clone()
            };
            let size = 38.0;
            let (rect, response) = ui.allocate_exact_size(egui::vec2(size, size), Sense::click());
            if ui.is_rect_visible(rect) {
                let painter = ui.painter_at(rect);
                painter.circle_filled(
                    rect.center(),
                    size / 2.0,
                    if response.hovered() {
                        SURFACE_2
                    } else {
                        SURFACE_1
                    },
                );
                painter.circle_stroke(rect.center(), size / 2.0, Stroke::new(0.5, HAIRLINE));
                Icon::draw(
                    Icon::Refresh,
                    &painter,
                    rect.center(),
                    16.0,
                    if response.hovered() { TEXT_1 } else { TEXT_2 },
                );
            }
            if response.clicked() {
                app.load_folder(refresh_target);
            }
        });
    });
    ui.add_space(14.0);
}

/// One media card (guest .item-card, style.css 888-1106 + 2227-2333).
fn media_card(
    app: &mut AirSliceApp,
    ui: &mut egui::Ui,
    item: &FileItem,
    cell_width: f32,
    search_active: bool,
) {
    let kind = file_kind(item);
    let tile_h = (cell_width * 10.0 / 16.0).clamp(96.0, 240.0);
    let card_h = tile_h + CARD_FOOTER_H;
    let (card_rect, response) =
        ui.allocate_exact_size(egui::vec2(cell_width, card_h), Sense::click());
    if !ui.is_rect_visible(card_rect) {
        return;
    }

    let selected = app.is_selected(&item.path);
    // Pointer containment, not response.hovered(): the checkbox and the
    // per-file download circle are interactive children INSIDE the card, and
    // egui gives hover to the topmost interactive widget. Registering them
    // from response.hovered() therefore flickered: child steals hover ->
    // parent unregisters the child -> parent regains hover -> ... and roughly
    // half of the checkbox clicks fell through to the card (opening the file
    // instead of selecting it). Rect containment is registry-independent, so
    // every hover affordance below is frame-stable.
    let hovered = ui.rect_contains_pointer(card_rect);
    let selection_active = app.selection_count() > 0;
    let wants_checkbox = selected || hovered || selection_active;

    // Card surface: hairline border, hover lift to #232326, selected = blue.
    let painter = ui.painter_at(card_rect);
    let (border, fill) = if selected {
        (
            Stroke::new(1.0, BLUE),
            Color32::from_rgba_unmultiplied(10, 132, 255, 31),
        )
    } else if hovered {
        (
            Stroke::new(0.5, Color32::from_rgba_unmultiplied(255, 255, 255, 51)),
            CARD_HOVER,
        )
    } else {
        (Stroke::new(0.5, HAIRLINE), SURFACE_1)
    };
    painter.rect_filled(card_rect, egui::CornerRadius::same(R_CARD), fill);
    painter.rect_stroke(
        card_rect,
        egui::CornerRadius::same(R_CARD),
        border,
        egui::StrokeKind::Inside,
    );

    // ---- Thumbnail stage (16:10, flush to card edges) -----------------------
    let tile = egui::Rect::from_min_size(card_rect.min, egui::vec2(cell_width, tile_h));
    let stage = egui::Rect::from_min_max(
        tile.min,
        egui::pos2(
            tile.max.x,
            tile.max.y.min(card_rect.bottom() - CARD_FOOTER_H),
        ),
    );
    let stage_painter = ui.painter_at(stage);

    if kind == "folder" {
        paint_vertical_gradient(&stage_painter, stage, FOLDER_GRAD_TOP, FOLDER_GRAD_BOTTOM);
        // The signature filled blue folder with a soft glow (drop-shadow).
        let center = stage.center();
        for (r, a) in [(34.0, 36), (28.0, 56), (22.0, 76)] {
            stage_painter.circle_filled(
                center,
                r,
                Color32::from_rgba_unmultiplied(10, 132, 255, a / 3),
            );
        }
        Icon::draw(Icon::Folder, &stage_painter, center, 54.0, BLUE);
    } else if item.is_media_image || item.is_media_video {
        // Real thumbnail via ThumbCache; gradient while it loads.
        paint_vertical_gradient(&stage_painter, stage, THUMB_GRAD_TOP, THUMB_GRAD_BOTTOM);
        if let Some(texture) = app.thumbnail_for(item) {
            stage_painter.image(
                texture.id(),
                stage,
                egui::Rect::from_min_max(egui::pos2(0.0, 0.0), egui::pos2(1.0, 1.0)),
                Color32::WHITE,
            );
            // Cinematic bottom gradient over real thumbs (style.css 938-944).
            let strip = egui::Rect::from_min_max(
                egui::pos2(stage.left(), stage.bottom() - stage.height() * 0.25),
                egui::pos2(stage.right(), stage.bottom()),
            );
            for i in 0..12 {
                let t = i as f32 / 12.0;
                let a = ((1.0 - t) * 0.72 * 255.0) as u8;
                let y0 = strip.bottom() - strip.height() * t;
                let y1 = y0 + strip.height() / 12.0 + 0.5;
                stage_painter.rect_filled(
                    egui::Rect::from_min_max(
                        egui::pos2(strip.left(), y0),
                        egui::pos2(strip.right(), y1),
                    ),
                    0.0,
                    Color32::from_rgba_unmultiplied(0, 0, 0, a),
                );
            }
        }
    } else {
        paint_vertical_gradient(&stage_painter, stage, THUMB_GRAD_TOP, THUMB_GRAD_BOTTOM);
        let (chip_bg, chip_border) = kind_tint(kind);
        let chip = egui::Rect::from_center_size(stage.center(), egui::vec2(64.0, 64.0));
        stage_painter.rect_filled(chip, egui::CornerRadius::same(19), chip_bg);
        stage_painter.rect_stroke(
            chip,
            egui::CornerRadius::same(19),
            Stroke::new(0.5, chip_border),
            egui::StrokeKind::Inside,
        );
        let glyph = match kind {
            "video" => Icon::Video,
            "image" => Icon::Image,
            "audio" => Icon::Audio,
            _ => Icon::File,
        };
        Icon::draw(
            glyph,
            &stage_painter,
            stage.center(),
            30.0,
            Color32::from_rgba_unmultiplied(255, 255, 255, 235),
        );
    }

    // Play overlay for videos — the guest renders .thumb-play unconditionally
    // (style.css 2254: no hover rule; it is part of the card's identity).
    if item.is_media_video {
        let overlay = egui::Rect::from_center_size(stage.center(), egui::vec2(38.0, 38.0));
        stage_painter.circle_filled(
            overlay.center(),
            19.0,
            Color32::from_rgba_unmultiplied(0, 0, 0, 140),
        );
        stage_painter.circle_stroke(
            overlay.center(),
            19.0,
            Stroke::new(0.5, Color32::from_rgba_unmultiplied(255, 255, 255, 64)),
        );
        Icon::draw(Icon::Play, &stage_painter, overlay.center(), 16.0, WHITE);
    }

    // Extension badge (guest .card-badge): top-right, 9px, uppercase.
    let ext = ext_label(&item.name, item.is_directory);
    if !ext.is_empty() {
        let badge_w = 46.0;
        let badge = egui::Rect::from_min_size(
            egui::pos2(tile.right() - badge_w - 8.0, tile.top() + 9.0),
            egui::vec2(badge_w, 18.0),
        );
        stage_painter.rect_filled(
            badge,
            egui::CornerRadius::same(R_BADGE),
            Color32::from_rgba_unmultiplied(0, 0, 0, 158),
        );
        stage_painter.rect_stroke(
            badge,
            egui::CornerRadius::same(R_BADGE),
            Stroke::new(0.5, Color32::from_rgba_unmultiplied(255, 255, 255, 36)),
            egui::StrokeKind::Inside,
        );
        stage_painter.text(
            badge.center(),
            egui::Align2::CENTER_CENTER,
            &ext,
            egui::FontId::proportional(9.0),
            Color32::from_rgba_unmultiplied(255, 255, 255, 235),
        );
    }

    // Resume hairline (desktop continuation feature; 2.5px blue bar).
    if item.is_media_video {
        if let Some(fraction) = app.resume_hairline_for(item) {
            let y = tile.bottom() - 3.0;
            stage_painter.rect_filled(
                egui::Rect::from_min_max(
                    egui::pos2(tile.left(), y),
                    egui::pos2(tile.left() + tile.width() * fraction, y + 2.5),
                ),
                2.0,
                BLUE,
            );
        }
    }

    // ---- Footer: title + sub | checkbox + download --------------------------
    let footer = egui::Rect::from_min_max(
        egui::pos2(card_rect.left(), card_rect.bottom() - CARD_FOOTER_H),
        card_rect.max,
    );
    if wants_checkbox {
        painter.rect_filled(footer, egui::CornerRadius::same(12), CARD_HOVER);
    }

    let title = &item.name;
    // Guest subtitle rule (app.js 3927/3939-3945): the blue .item-location
    // line renders in SEARCH RESULTS only; folder views show "size • date"
    // (and "Modified …" variants while sorting by modified).
    let show_location = search_active && !item.is_directory;
    let location = if show_location {
        item.dir_path.clone()
    } else {
        None
    };
    let when = item.formatted_date.trim().to_string();
    let sub = if item.is_directory {
        if app.sort_mode == 1 {
            format!("Modified {when}")
        } else {
            "Folder".to_string()
        }
    } else if app.sort_mode == 1 {
        format!("{} • Modified {}", item.formatted_size, when)
    } else {
        format!("{} • {}", item.formatted_size, when)
    };
    let sub_color = TEXT_2;

    let text_left = footer.left() + 12.0;
    let text_right = footer.right() - 12.0 - if wants_checkbox { CHECKBOX + 6.0 } else { 0.0 };
    let painter = ui.painter_at(footer);
    // Single-line title, clipped to the footer width (guest ellipsis rule).
    let title_rect = egui::Rect::from_min_max(
        egui::pos2(text_left, footer.top() + 7.0),
        egui::pos2(text_right, footer.top() + 22.0),
    );
    painter.with_clip_rect(title_rect).text(
        egui::pos2(text_left, footer.top() + 7.0),
        egui::Align2::LEFT_TOP,
        title,
        egui::FontId::proportional(13.0),
        TEXT_1,
    );
    if let Some(location) = &location {
        // .item-location: blue, 10.5px, its own clipped line under the title;
        // the subtitle drops to a third line (guest stacks title/location/sub).
        let location_rect = egui::Rect::from_min_max(
            egui::pos2(text_left, footer.top() + 21.5),
            egui::pos2(text_right, footer.top() + 32.0),
        );
        painter.with_clip_rect(location_rect).text(
            egui::pos2(text_left, footer.top() + 21.5),
            egui::Align2::LEFT_TOP,
            location.trim_start_matches('/'),
            egui::FontId::proportional(10.5),
            Color32::from_rgba_unmultiplied(10, 132, 255, 217),
        );
        painter.text(
            egui::pos2(text_left, footer.top() + 32.5),
            egui::Align2::LEFT_TOP,
            &sub,
            egui::FontId::proportional(10.5),
            sub_color,
        );
    } else {
        painter.text(
            egui::pos2(text_left, footer.top() + 26.0),
            egui::Align2::LEFT_TOP,
            &sub,
            egui::FontId::proportional(11.0),
            sub_color,
        );
    }

    // Per-file download circle on hover (guest .btn-card-download).
    if hovered && !item.is_directory {
        let dl_rect = egui::Rect::from_center_size(
            egui::pos2(
                footer.right()
                    - 12.0
                    - CHECKBOX
                    - 8.0
                    - if wants_checkbox { 0.0 } else { -CHECKBOX - 8.0 },
                footer.center().y,
            ),
            egui::vec2(24.0, 24.0),
        );
        let dl_response = ui.interact(
            dl_rect,
            egui::Id::new(("dl", item.path.as_str())),
            Sense::click(),
        );
        let dl_painter = ui.painter_at(dl_rect);
        dl_painter.circle_filled(dl_rect.center(), 12.0, SURFACE_2);
        dl_painter.circle_stroke(dl_rect.center(), 12.0, Stroke::new(0.5, HAIRLINE));
        Icon::draw(
            Icon::Download,
            &dl_painter,
            dl_rect.center(),
            13.0,
            if dl_response.hovered() {
                TEXT_1
            } else {
                TEXT_2
            },
        );
        if dl_response.clicked() {
            app.download_file(item);
            return;
        }
    }

    if wants_checkbox && !item.is_directory {
        let cb_rect = egui::Rect::from_center_size(
            egui::pos2(footer.right() - 12.0 - CHECKBOX / 2.0, footer.center().y),
            egui::vec2(CHECKBOX, CHECKBOX),
        );
        let cb_response = ui.interact(
            cb_rect,
            egui::Id::new(("cb", item.path.as_str())),
            Sense::click(),
        );
        let cb_painter = ui.painter_at(cb_rect);
        let (bg, border) = if selected {
            (BLUE, Stroke::new(1.5, BLUE))
        } else {
            (
                Color32::from_rgba_unmultiplied(0, 0, 0, 115),
                Stroke::new(1.5, Color32::from_rgba_unmultiplied(255, 255, 255, 102)),
            )
        };
        cb_painter.circle_filled(cb_rect.center(), CHECKBOX / 2.0, bg);
        cb_painter.circle_stroke(cb_rect.center(), CHECKBOX / 2.0, border);
        if selected {
            Icon::draw(Icon::Check, &cb_painter, cb_rect.center(), 13.0, WHITE);
        }
        if cb_response.clicked() {
            app.toggle_selection(&item.path);
            return;
        }
    }

    // Guest context menu (app.js CTX_TEXTS): Open/Play, copy, download, ZIP.
    response.context_menu(|ui| {
        ui.set_min_width(232.0);
        let open_label = if item.is_media_video { "Play" } else { "Open" };
        if ui.button(open_label).clicked() {
            ui.close();
            app.open_or_play(item);
        }
        if !item.is_directory {
            if ui.button("Copy direct link").clicked() {
                ui.close();
                if let Some(link) = app.direct_link_for(item) {
                    app.copy_text(ui, link);
                }
            }
        }
        if ui.button("Copy path").clicked() {
            ui.close();
            app.copy_text(ui, item.path.clone());
        }
        if !item.is_directory && ui.button("Download").clicked() {
            ui.close();
            app.download_file(item);
        }
        if ui.button("Download as ZIP").clicked() {
            ui.close();
            app.zip_download_for(&item.path);
        }
        ui.separator();
        if ui.button("Select all").clicked() {
            ui.close();
            app.select_all_selectable();
        }
        if ui.button("Clear selection").clicked() {
            ui.close();
            app.clear_selection();
        }
    });

    // Actions on click: navigate folders, play/open files.
    if response.clicked() {
        app.open_or_play(item);
    }
}

/// The whole browsing surface: breadcrumb card, status rows, grid.
pub fn library(app: &mut AirSliceApp, ui: &mut egui::Ui) {
    egui::CentralPanel::default()
        .frame(
            egui::Frame::default()
                .fill(BG_OLED)
                .inner_margin(egui::Margin {
                    left: 24,
                    right: 24,
                    top: 12,
                    bottom: 90, // clears the floating dock
                }),
        )
        .show(ui, |ui| {
            egui::ScrollArea::vertical()
                .auto_shrink(false)
                .show(ui, |ui| {
                    breadcrumbs_card(app, ui);
                    app.render_resume_pill(ui);
                    let snapshot = app.browse_snapshot();
                    let search_active = snapshot.search_active;
                    match snapshot.state {
                        BrowseState::Error(err) => {
                            problem_card(app, ui, &err);
                        }
                        BrowseState::Loading => {
                            loading_row(ui, "Scanning folder content…");
                        }
                        BrowseState::Searching { status } => {
                            if let Some(status) = &status {
                                loading_row(ui, status);
                            }
                            render_grid(app, ui, &snapshot.items, search_active);
                        }
                        BrowseState::Empty { message } => {
                            empty_row(ui, &message);
                        }
                        BrowseState::Ready => render_grid(app, ui, &snapshot.items, search_active),
                    }
                });
        });

    crate::ui::screens::dock_or_batch_bar(app, ui);
}

pub enum BrowseState {
    Ready,
    Loading,
    Empty { message: String },
    Error(String),
    Searching { status: Option<String> },
}

pub struct BrowseSnapshot {
    pub state: BrowseState,
    pub items: Vec<FileItem>,
    /// Guest rule: the blue per-card location line renders in search results
    /// only (app.js 3927) — folder views show "size • date" instead.
    pub search_active: bool,
}

fn render_grid(app: &mut AirSliceApp, ui: &mut egui::Ui, items: &[FileItem], search_active: bool) {
    if items.is_empty() {
        return;
    }
    let available = ui.available_width();
    let mut columns = ((available + GRID_GAP) / (GRID_MIN_CARD + GRID_GAP)).floor() as usize;
    columns = columns.max(1);
    let cell_w = (available - (columns - 1) as f32 * GRID_GAP) / columns as f32;
    ui.style_mut().spacing.item_spacing = egui::vec2(GRID_GAP, GRID_GAP);
    egui::Grid::new("media_grid")
        .min_col_width(cell_w)
        .max_col_width(cell_w)
        .num_columns(columns)
        .spacing(egui::vec2(GRID_GAP, GRID_GAP))
        .show(ui, |ui| {
            for item in items {
                media_card(app, ui, item, cell_w, search_active);
            }
        });
}

fn loading_row(ui: &mut egui::Ui, message: &str) {
    ui.add_space(48.0);
    ui.vertical_centered(|ui| {
        ui.horizontal(|ui| {
            ui.style_mut().spacing.item_spacing = egui::vec2(8.0, 0.0);
            let (rect, _) = ui.allocate_exact_size(egui::vec2(8.0, 8.0), Sense::hover());
            widgets::status_dot(ui, ui.painter(), rect.center(), BLUE);
            ui.label(egui::RichText::new(message).size(T_BODY).color(TEXT_2));
        });
    });
    ui.add_space(48.0);
}

fn empty_row(ui: &mut egui::Ui, message: &str) {
    ui.add_space(64.0);
    ui.vertical_centered(|ui| {
        ui.label(egui::RichText::new(message).size(T_BODY).color(TEXT_2));
    });
}

/// `.perm-warning-card` (style.css 754-785): amber problem card with the
/// warning icon platter, title, body and Retry.
fn problem_card(app: &mut AirSliceApp, ui: &mut egui::Ui, message: &str) {
    let retry_target = app.shared.lock().ok().and_then(|s| s.current_path.clone());
    ui.add_space(16.0);
    egui::Frame::default()
        .fill(Color32::from_rgba_unmultiplied(255, 159, 10, 26))
        .stroke(Stroke::new(
            1.0,
            Color32::from_rgba_unmultiplied(255, 159, 10, 71),
        ))
        .corner_radius(egui::CornerRadius::same(R_CARD))
        .inner_margin(egui::Margin::symmetric(18, 16))
        .show(ui, |ui| {
            ui.set_max_width(560.0);
            ui.horizontal(|ui| {
                ui.style_mut().spacing.item_spacing = egui::vec2(14.0, 0.0);
                // .perm-warning-icon: 34px rounded platter, amber 16% fill.
                let (platter, _) =
                    ui.allocate_exact_size(egui::vec2(34.0, 34.0), Sense::hover());
                let painter = ui.painter_at(platter);
                painter.rect_filled(
                    platter,
                    egui::CornerRadius::same(10),
                    Color32::from_rgba_unmultiplied(255, 159, 10, 41),
                );
                // Magnifier with an exclamation (guest's warning SVG).
                let c = platter.center();
                painter.circle_stroke(
                    egui::pos2(c.x - 2.0, c.y - 2.0),
                    5.5,
                    Stroke::new(1.6, AMBER),
                );
                painter.line_segment(
                    [
                        egui::pos2(c.x + 1.5, c.y + 1.5),
                        egui::pos2(c.x + 7.5, c.y + 7.5),
                    ],
                    Stroke::new(1.6, AMBER),
                );
                painter.line_segment(
                    [
                        egui::pos2(c.x - 2.0, c.y - 4.5),
                        egui::pos2(c.x - 2.0, c.y - 0.5),
                    ],
                    Stroke::new(1.6, AMBER),
                );
                painter.circle_filled(egui::pos2(c.x - 2.0, c.y + 1.5), 0.9, AMBER);
                ui.vertical(|ui| {
                    ui.set_max_width(560.0 - 34.0 - 14.0 - 36.0);
                    ui.label(
                        egui::RichText::new("Couldn't load this folder")
                            .size(13.5)
                            .strong()
                            .color(TEXT_1),
                    );
                    ui.add_space(4.0);
                    ui.label(egui::RichText::new(message).size(T_SECONDARY).color(TEXT_2));
                });
            });
            ui.add_space(8.0);
            if widgets::ghost_button(ui, "Retry", 32.0) {
                app.load_folder(retry_target);
            }
        });
}
