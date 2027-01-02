// Media card thumbnails: fetches the phone's generated webp previews through
// the authenticated client, decodes them off-thread and publishes egui
// textures. A small LRU (80 entries) keeps RAM bounded; misses fall back to
// the painted gradient tiles in the UI.

use eframe::egui;
use std::collections::{HashMap, VecDeque};
use std::sync::mpsc::{channel, Receiver, Sender};
use std::sync::{Arc, Mutex};

const MAX_ENTRIES: usize = 80;

pub struct ThumbCache {
    textures: HashMap<String, egui::TextureHandle>,
    order: VecDeque<String>,
    inflight: Arc<Mutex<std::collections::HashSet<String>>>,
    requests: Sender<ThumbJob>,
    completed: Receiver<(String, egui::ColorImage)>,
    failed: Arc<Mutex<std::collections::HashSet<String>>>,
}

struct ThumbJob {
    url: String,
    cookie: Option<String>,
}

impl ThumbCache {
    pub fn new() -> Self {
        let (req_tx, req_rx) = channel::<ThumbJob>();
        let (done_tx, done_rx) = channel::<(String, egui::ColorImage)>();
        let inflight = Arc::new(Mutex::new(std::collections::HashSet::new()));
        let failed = Arc::new(Mutex::new(std::collections::HashSet::new()));

        // Single fetch/decode worker: LAN thumbnails trickle in fine one at a
        // time, and std's mpsc Receiver is not Clone, so a pool would need
        // extra plumbing for little gain.
        {
            let sender = done_tx.clone();
            let inflight_worker = Arc::clone(&inflight);
            let failed_worker = Arc::clone(&failed);
            std::thread::spawn(move || {
                for job in req_rx {
                    let image = fetch_and_decode(&job.url, job.cookie.as_deref());
                    let _ = inflight_worker.lock().map(|mut set| set.remove(&job.url));
                    match image {
                        Some(image) => {
                            let _ = sender.send((job.url, image));
                        }
                        None => {
                            // Remember failures so we do not hammer the phone.
                            let _ = failed_worker.lock().map(|mut set| set.insert(job.url));
                        }
                    }
                }
            });
        }

        Self {
            textures: HashMap::new(),
            order: VecDeque::new(),
            inflight,
            requests: req_tx,
            completed: done_rx,
            failed,
        }
    }

    /// Non-blocking: returns the texture when ready, requests it otherwise.
    pub fn get(
        &mut self,
        ctx: &egui::Context,
        url: &str,
        cookie: Option<&str>,
    ) -> Option<&egui::TextureHandle> {
        // Drain finished work first (cheap; the channel is never large).
        while let Ok((url, image)) = self.completed.try_recv() {
            let handle =
                ctx.load_texture(format!("thumb:{url}"), image, egui::TextureOptions::LINEAR);
            self.push(url, handle);
        }
        if self.textures.contains_key(url) {
            return self.textures.get(url);
        }
        // Skip known-bad URLs; retry them only after a cache reset.
        let is_failed = self
            .failed
            .lock()
            .map(|set| set.contains(url))
            .unwrap_or(false);
        let is_inflight = self
            .inflight
            .lock()
            .map(|set| set.contains(url))
            .unwrap_or(false);
        if !is_failed && !is_inflight {
            if let Ok(mut set) = self.inflight.lock() {
                set.insert(url.to_string());
            }
            let _ = self.requests.send(ThumbJob {
                url: url.to_string(),
                cookie: cookie.map(str::to_string),
            });
        }
        None
    }

    fn push(&mut self, url: String, handle: egui::TextureHandle) {
        if self.order.len() >= MAX_ENTRIES {
            if let Some(oldest) = self.order.pop_front() {
                self.textures.remove(&oldest);
            }
        }
        self.order.push_back(url.clone());
        self.textures.insert(url, handle);
    }

    pub fn len(&self) -> usize {
        self.textures.len()
    }

    /// Number of thumbnail downloads currently in flight.
    pub fn inflight_count(&self) -> usize {
        self.inflight.lock().map(|set| set.len()).unwrap_or(0)
    }
}

fn fetch_and_decode(url: &str, cookie: Option<&str>) -> Option<egui::ColorImage> {
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(std::time::Duration::from_secs(6))
        .build();
    let mut request = agent.get(url).timeout(std::time::Duration::from_secs(12));
    if let Some(cookie) = cookie {
        request = request.set("Cookie", cookie);
    }
    let response = request.call().ok()?;
    let mut bytes = Vec::new();
    response
        .into_reader()
        .take(16 * 1024 * 1024)
        .read_to_end(&mut bytes)
        .ok()?;
    let decoded = image::load_from_memory(&bytes).ok()?;
    let rgba = decoded.to_rgba8();
    // Downscale huge previews to keep the texture atlas cheap.
    let (width, height) = {
        let (w, h) = (rgba.width(), rgba.height());
        let scale = (256.0 / w.max(1) as f32).min(1.0);
        ((w as f32 * scale) as u32, (h as f32 * scale) as u32)
    };
    let resized = image::imageops::resize(
        &rgba,
        width.max(1),
        height.max(1),
        image::imageops::FilterType::Triangle,
    );
    Some(egui::ColorImage::from_rgba_unmultiplied(
        [resized.width() as usize, resized.height() as usize],
        resized.as_raw(),
    ))
}

use std::io::Read as _;
