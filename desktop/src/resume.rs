// Zero-bloat playback resume cache — a single capped JSON file
// (playback_state.json, 200 entries, LRU-evicted) keyed by
// (deviceId + relativePath). It powers the 2px progress hairlines on media
// cards, the Continue Watching pill and the auto-resume toast.

use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use std::path::PathBuf;

const MAX_ENTRIES: usize = 200;

#[derive(Clone, Debug, Serialize, Deserialize, PartialEq)]
pub struct PlaybackEntry {
    pub title: String,
    /// Last position in seconds.
    pub position_sec: f64,
    /// Duration in seconds (0 when unknown).
    pub duration_sec: f64,
    /// Unix epoch seconds of the last write (used for LRU eviction).
    pub updated_at: u64,
}

#[derive(Serialize, Deserialize, Default)]
struct PlaybackFile {
    entries: Vec<PlaybackRecord>,
}

#[derive(Serialize, Deserialize)]
struct PlaybackRecord {
    key: String,
    #[serde(flatten)]
    entry: PlaybackEntry,
}

pub struct ResumeStore {
    map: HashMap<String, PlaybackEntry>,
    path: PathBuf,
}

fn now_epoch() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

fn fmt_clock(seconds: f64) -> String {
    let total = seconds.max(0.0) as u64;
    let h = total / 3600;
    let m = (total % 3600) / 60;
    let s = total % 60;
    if h > 0 {
        format!("{h:02}:{m:02}:{s:02}")
    } else {
        format!("{m:02}:{s:02}")
    }
}

impl ResumeStore {
    pub fn load() -> Self {
        let path = Self::default_path();
        let map = std::fs::read_to_string(&path)
            .ok()
            .and_then(|text| serde_json::from_str::<PlaybackFile>(&text).ok())
            .map(|file| {
                file.entries
                    .into_iter()
                    .map(|record| (record.key, record.entry))
                    .collect::<HashMap<_, _>>()
            })
            .unwrap_or_default();
        Self { map, path }
    }

    fn default_path() -> PathBuf {
        super::settings::app_config_dir().join("playback_state.json")
    }

    fn save(&self) {
        if let Some(parent) = self.path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        let mut entries: Vec<PlaybackRecord> = self
            .map
            .iter()
            .map(|(key, entry)| PlaybackRecord {
                key: key.clone(),
                entry: entry.clone(),
            })
            .collect();
        entries.sort_by_key(|record| record.entry.updated_at);
        while entries.len() > MAX_ENTRIES {
            entries.remove(0);
        }
        if let Ok(text) = serde_json::to_string(&PlaybackFile { entries }) {
            let tmp = self.path.with_extension("json.tmp");
            if std::fs::write(&tmp, text).is_ok() {
                let _ = std::fs::rename(&tmp, &self.path);
            }
        }
    }

    pub fn get(&self, host: &str, path: &str) -> Option<&PlaybackEntry> {
        self.map.get(&Self::key(host, path))
    }

    /// Fraction watched (0..1) for the hairline; None when not worth showing.
    pub fn hairline(&self, host: &str, path: &str) -> Option<f32> {
        let entry = self.get(host, path)?;
        if entry.duration_sec <= 0.0 || entry.position_sec < 5.0 {
            return None;
        }
        let fraction = (entry.position_sec / entry.duration_sec).clamp(0.0, 1.0) as f32;
        if fraction >= 0.995 {
            return None; // finished — nothing to resume
        }
        Some(fraction)
    }

    /// Saved timestamp formatted like the prototype ("01:14:22").
    pub fn saved_clock(&self, host: &str, path: &str) -> Option<String> {
        self.get(host, path)
            .filter(|entry| entry.position_sec >= 5.0)
            .map(|entry| fmt_clock(entry.position_sec))
    }

    /// Records the current position (throttled by the caller every ~5s).
    pub fn record(
        &mut self,
        host: &str,
        path: &str,
        title: &str,
        position_sec: f64,
        duration_sec: f64,
    ) {
        if position_sec < 1.0 {
            return;
        }
        self.map.insert(
            Self::key(host, path),
            PlaybackEntry {
                title: title.to_string(),
                position_sec,
                duration_sec,
                updated_at: now_epoch(),
            },
        );
        self.save();
    }

    /// Playback finished (or user chose Start Over) — drop the pointer.
    pub fn clear(&mut self, host: &str, path: &str) {
        if self.map.remove(&Self::key(host, path)).is_some() {
            self.save();
        }
    }

    /// The globally last played item, for the Continue Watching pill.
    pub fn last_played(&self) -> Option<(String, PlaybackEntry)> {
        self.map
            .iter()
            .max_by_key(|(_, entry)| entry.updated_at)
            .map(|(key, entry)| (key.clone(), entry.clone()))
    }

    /// Key format: "host|path".
    pub fn key(host: &str, path: &str) -> String {
        format!("{host}|{path}")
    }

    pub fn split_key(key: &str) -> (String, String) {
        match key.split_once('|') {
            Some((host, path)) => (host.to_string(), path.to_string()),
            None => (String::new(), key.to_string()),
        }
    }

    pub fn fmt_clock(seconds: f64) -> String {
        fmt_clock(seconds)
    }
}
