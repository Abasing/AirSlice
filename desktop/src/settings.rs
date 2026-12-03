// Persisted app settings — a tiny JSON file under %APPDATA%/AirSlice.
// Scoped host folders, visibility, dock position, decoding and volume live
// here so the installer can seed the dock preference and upgrades keep
// their configuration.

use serde::{Deserialize, Serialize};
use std::path::PathBuf;

pub const DEFAULT_HOST_PORT: u16 = 8080;

#[derive(Clone, Debug, Serialize, Deserialize)]
#[serde(default)]
pub struct Settings {
    /// Where the docked pill sits: "top" island or "right" edge.
    pub dock: String,
    /// mpv hardware decoding (D3D11VA/NVDEC when available).
    pub hardware_decode: bool,
    /// Port for the "Share from This PC" host engine.
    pub host_port: u16,
    /// Start hosting automatically on launch.
    pub host_auto_start: bool,
    /// Public = broadcast discovery. Private = unlisted + passphrase.
    pub host_public: bool,
    /// Passphrase for private mode (empty when public).
    pub host_key: String,
    /// Scoped folders shared from This PC; empty list = nothing exposed.
    pub host_folders: Vec<String>,
    /// Last playback volume (0.0-1.0).
    pub volume: f32,
}

impl Default for Settings {
    fn default() -> Self {
        Self {
            dock: "top".to_string(),
            hardware_decode: true,
            host_port: DEFAULT_HOST_PORT,
            host_auto_start: false,
            host_public: true,
            host_key: String::new(),
            host_folders: Vec::new(),
            volume: 0.85,
        }
    }
}

impl Settings {
    pub fn dock_top(&self) -> bool {
        self.dock != "right"
    }

    pub fn load() -> Self {
        match std::fs::read_to_string(settings_path()) {
            Ok(text) => serde_json::from_str(&text).unwrap_or_default(),
            Err(_) => Self::default(),
        }
    }

    pub fn save(&self) {
        let path = settings_path();
        if let Some(parent) = path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        if let Ok(text) = serde_json::to_string_pretty(self) {
            // Atomic-ish write: temp file then rename over the target.
            let tmp = path.with_extension("json.tmp");
            if std::fs::write(&tmp, text).is_ok() {
                let _ = std::fs::rename(&tmp, &path);
            }
        }
    }

    /// Generates a short human-readable private share key ("neon-942" style).
    pub fn generate_key() -> String {
        const WORDS: [&str; 24] = [
            "amber", "neon", "cobalt", "ember", "jade", "onyx", "coral", "frost",
            "iris", "lunar", "maple", "nova", "opal", "pixel", "quartz", "reef",
            "solar", "terra", "ultra", "vivid", "willow", "xenon", "yonder", "zephyr",
        ];
        let seed = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or(0);
        let word = WORDS[(seed % WORDS.len() as u128) as usize];
        let number = (seed / WORDS.len() as u128) % 1000;
        format!("{word}-{number:03}")
    }
}

pub fn app_config_dir() -> PathBuf {
    #[cfg(target_os = "windows")]
    {
        let base = std::env::var("APPDATA").unwrap_or_else(|_| ".".to_string());
        PathBuf::from(base).join("AirSlice")
    }
    #[cfg(not(target_os = "windows"))]
    {
        let base = std::env::var("HOME").unwrap_or_else(|_| ".".to_string());
        PathBuf::from(base).join(".config").join("AirSlice")
    }
}

fn settings_path() -> PathBuf {
    app_config_dir().join("settings.json")
}
