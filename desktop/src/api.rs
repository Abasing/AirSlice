// HTTP client for the AirSlice phone server.
//
// Contract (matches LocalServerEngine.kt):
//   POST /api/login   body "pin=NNNN"  -> 200 + Set-Cookie: airslice_session=<token>
//   GET  /api/server-info -> {connectionMode, deviceName, requirePin, ...}   (public)
//   GET  /api/storage     -> {formattedFree, formattedTotal, usedPercentage}
//   GET  /api/files[?path=]  -> NDJSON: {"header":true,...} | item lines | {"done":true,...}
//   GET  /api/search?q=&type=&path= -> NDJSON with dirPath on items
//   GET  /api/stream?path=  -> video stream with Range support
//   GET  /api/view?path=    -> raw bytes
//   GET  /api/download?path= -> attachment download
// All authenticated routes require the session cookie when PIN auth is enabled.

use serde::Deserialize;
use std::io::{BufReader, Read};
use std::sync::Mutex;
use std::time::Duration;

/// Concrete reader type callers iterate for NDJSON lines.
pub type NdjsonReader = BufReader<Box<dyn Read + Send + Sync>>;

#[derive(Clone, Debug, Deserialize, Default)]
#[serde(default)]
pub struct FileItem {
    pub name: String,
    pub path: String,
    #[serde(rename = "isDirectory")]
    pub is_directory: bool,
    #[serde(rename = "sizeBytes")]
    pub size_bytes: u64,
    #[serde(rename = "formattedSize")]
    pub formatted_size: String,
    #[serde(rename = "formattedDate")]
    pub formatted_date: String,
    #[serde(rename = "mimeType")]
    pub mime_type: String,
    #[serde(rename = "isMediaImage")]
    pub is_media_image: bool,
    #[serde(rename = "isMediaVideo")]
    pub is_media_video: bool,
    #[serde(rename = "dirPath")]
    pub dir_path: Option<String>,
}

#[derive(Clone, Debug, Default)]
pub struct FolderHeader {
    pub folder_name: String,
    pub current_path: String,
    pub parent_path: Option<String>,
    pub total_items: u64,
}

#[derive(Clone, Debug, Deserialize, Default)]
#[serde(default)]
pub struct ServerInfo {
    #[serde(rename = "connectionMode")]
    pub connection_mode: String,
    #[serde(rename = "deviceName")]
    pub device_name: String,
    #[serde(rename = "requirePin")]
    pub require_pin: bool,
    pub language: String,
}

#[derive(Clone, Debug, Deserialize, Default)]
#[serde(default)]
pub struct StorageInfo {
    #[serde(rename = "formattedFree")]
    pub formatted_free: String,
    #[serde(rename = "formattedTotal")]
    pub formatted_total: String,
    #[serde(rename = "usedPercentage")]
    pub used_percentage: f64,
}

pub enum NdjsonRecord {
    Header(FolderHeader),
    Item(FileItem),
    Done,
}

pub fn parse_ndjson_line(line: &str) -> Option<NdjsonRecord> {
    let value: serde_json::Value = serde_json::from_str(line.trim()).ok()?;
    if value.get("header").and_then(|h| h.as_bool()).unwrap_or(false) {
        let parent = value
            .get("parentPath")
            .and_then(|p| p.as_str())
            .map(|s| s.to_string());
        return Some(NdjsonRecord::Header(FolderHeader {
            folder_name: value
                .get("folderName")
                .and_then(|f| f.as_str())
                .unwrap_or("AirSlice")
                .to_string(),
            current_path: value
                .get("currentPath")
                .and_then(|c| c.as_str())
                .unwrap_or("")
                .to_string(),
            parent_path: parent,
            total_items: value
                .get("totalItems")
                .and_then(|t| t.as_u64())
                .unwrap_or(0),
        }));
    }
    if value.get("done").and_then(|d| d.as_bool()).unwrap_or(false) {
        return Some(NdjsonRecord::Done);
    }
    let item: FileItem = serde_json::from_value(value).ok()?;
    Some(NdjsonRecord::Item(item))
}

pub struct AirSliceClient {
    pub base_url: String,
    agent: ureq::Agent,
    cookie: Mutex<Option<String>>,
}

impl AirSliceClient {
    pub fn new(base_url: &str) -> Self {
        let agent = ureq::AgentBuilder::new()
            .timeout_connect(Duration::from_secs(6))
            .build();
        Self {
            base_url: base_url.trim_end_matches('/').to_string(),
            agent,
            cookie: Mutex::new(None),
        }
    }

    fn take_cookie(res: &ureq::Response) -> Option<String> {
        for header in res.all("Set-Cookie") {
            if let Some(rest) = header.strip_prefix("airslice_session=") {
                let token = rest.split(';').next().unwrap_or("").trim();
                if !token.is_empty() {
                    return Some(format!("airslice_session={token}"));
                }
            }
        }
        None
    }

    fn apply_cookie(&self, req: ureq::Request) -> ureq::Request {
        if let Ok(guard) = self.cookie.lock() {
            if let Some(cookie) = guard.as_deref() {
                return req.set("Cookie", cookie);
            }
        }
        req
    }

    /// Session cookie for authenticated auxiliary requests (thumbnails).
    pub fn session_cookie(&self) -> Option<String> {
        self.cookie.lock().ok().and_then(|guard| guard.clone())
    }

    /// Public endpoint; also used to validate the host string before login.
    pub fn server_info(&self) -> Result<ServerInfo, String> {
        let res = self
            .agent
            .get(&format!("{}/api/server-info", self.base_url))
            .timeout(Duration::from_secs(15))
            .call()
            .map_err(ureq_error_text)?;
        res.into_json()
            .map_err(|e| format!("Bad server response: {e}"))
    }

    /// Exchanges the PIN for a session cookie. No-op when PIN auth is off.
    pub fn login(&self, pin: &str) -> Result<(), String> {
        let res = self
            .agent
            .post(&format!("{}/api/login", self.base_url))
            .set("Content-Type", "application/x-www-form-urlencoded")
            .timeout(Duration::from_secs(15))
            .send_string(&format!("pin={}", urlencoding_escape(pin)))
            .map_err(|err| match err {
                ureq::Error::Status(401, _) => {
                    "Wrong PIN. Check the 4-digit code shown in the phone app.".to_string()
                }
                other => ureq_error_text(other),
            })?;
        if let Some(cookie) = Self::take_cookie(&res) {
            if let Ok(mut guard) = self.cookie.lock() {
                *guard = Some(cookie);
            }
        }
        Ok(())
    }

    pub fn storage(&self) -> Result<StorageInfo, String> {
        let req = self.apply_cookie(
            self.agent
                .get(&format!("{}/api/storage", self.base_url))
                .timeout(Duration::from_secs(15)),
        );
        let res = req.call().map_err(ureq_error_text)?;
        res.into_json()
            .map_err(|e| format!("Bad storage response: {e}"))
    }

    fn get_reader(&self, url: &str) -> Result<NdjsonReader, String> {
        let req = self.apply_cookie(self.agent.get(url));
        let res = req.call().map_err(ureq_error_text)?;
        Ok(BufReader::new(res.into_reader()))
    }

    /// Full folder listing; caller drains the NDJSON reader line by line.
    pub fn files_reader(&self, path: Option<&str>) -> Result<NdjsonReader, String> {
        let url = match path {
            Some(p) if !p.is_empty() => format!(
                "{}/api/files?path={}",
                self.base_url,
                urlencoding_escape(p)
            ),
            _ => format!("{}/api/files", self.base_url),
        };
        self.get_reader(&url)
    }

    /// Recursive progressive search; caller drains matches as they stream.
    pub fn search_reader(
        &self,
        query: Option<&str>,
        media_type: Option<&str>,
        from_path: Option<&str>,
    ) -> Result<NdjsonReader, String> {
        let mut url = format!("{}/api/search?", self.base_url);
        if let Some(q) = query {
            if !q.trim().is_empty() {
                url.push_str(&format!("q={}&", urlencoding_escape(q.trim())));
            }
        }
        if let Some(t) = media_type {
            if !t.trim().is_empty() {
                url.push_str(&format!("type={}&", urlencoding_escape(t.trim())));
            }
        }
        if let Some(p) = from_path {
            if !p.is_empty() {
                url.push_str(&format!("path={}&", urlencoding_escape(p)));
            }
        }
        if url.ends_with('?') || url.ends_with('&') {
            url.pop();
        }
        self.get_reader(&url)
    }

    /// URL mpv should play: the stream endpoint keeps Range + track selection.
    pub fn media_url(&self, path: &str, is_video: bool) -> String {
        let endpoint = if is_video { "stream" } else { "view" };
        format!(
            "{}/api/{}?path={}",
            self.base_url,
            endpoint,
            urlencoding_escape(path)
        )
    }

    pub fn download_url(&self, path: &str) -> String {
        format!(
            "{}/api/download?path={}",
            self.base_url,
            urlencoding_escape(path)
        )
    }

    /// Phone-generated webp thumbnail for photo/video cards.
    pub fn thumbnail_url(&self, path: &str) -> String {
        format!(
            "{}/api/thumbnail?path={}",
            self.base_url,
            urlencoding_escape(path)
        )
    }

    /// On-the-fly ZIP of one or more remote items (phone protocol accepts
    /// repeated paths; this client passes them space-separated).
    pub fn zip_url(&self, paths: &[String]) -> String {
        let joined = paths
            .iter()
            .map(|path| urlencoding_escape(path))
            .collect::<Vec<_>>()
            .join(",");
        format!("{}/download-zip?paths={}", self.base_url, joined)
    }

    /// GET /api/clipboard/status -> {mode, latestId}.
    pub fn clipboard_status(&self) -> Result<serde_json::Value, String> {
        let req = self.apply_cookie(
            self.agent
                .get(&format!("{}/api/clipboard/status", self.base_url))
                .timeout(Duration::from_secs(10)),
        );
        let res = req.call().map_err(ureq_error_text)?;
        res.into_json().map_err(|e| format!("Bad clipboard status: {e}"))
    }

    /// GET /api/clipboard -> {items:[{id,text,source,timestamp}]}
    pub fn clipboard_items(&self) -> Result<Vec<ClipboardEntry>, String> {
        let req = self.apply_cookie(
            self.agent
                .get(&format!("{}/api/clipboard", self.base_url))
                .timeout(Duration::from_secs(10)),
        );
        let res = req.call().map_err(ureq_error_text)?;
        let value: serde_json::Value = res
            .into_json()
            .map_err(|e| format!("Bad clipboard response: {e}"))?;
        Ok(value
            .get("items")
            .and_then(|items| items.as_array())
            .map(|items| {
                items
                    .iter()
                    .filter_map(|item| {
                        Some(ClipboardEntry {
                            id: item.get("id")?.as_u64()?,
                            text: item
                                .get("text")
                                .and_then(|t| t.as_str())
                                .unwrap_or("")
                                .to_string(),
                            source: item
                                .get("source")
                                .and_then(|s| s.as_str())
                                .unwrap_or("PHONE")
                                .to_string(),
                            timestamp: item.get("timestamp").and_then(|t| t.as_u64()).unwrap_or(0),
                        })
                    })
                    .collect()
            })
            .unwrap_or_default())
    }

    /// POST /api/clipboard {"text": ...} — pushes text to the phone session.
    pub fn clipboard_push(&self, text: &str) -> Result<(), String> {
        let req = self.apply_cookie(
            self.agent
                .post(&format!("{}/api/clipboard", self.base_url))
                .set("Content-Type", "application/json")
                .timeout(Duration::from_secs(10)),
        );
        let body = serde_json::json!({ "text": text }).to_string();
        req.send_string(&body)
            .map(|_| ())
            .map_err(ureq_error_text)
    }

    /// DELETE /api/clipboard — clears the phone's shared session history.
    pub fn clipboard_clear(&self) -> Result<(), String> {
        let req = self.apply_cookie(
            self.agent
                .delete(&format!("{}/api/clipboard", self.base_url))
                .timeout(Duration::from_secs(10)),
        );
        req.call().map(|_| ()).map_err(ureq_error_text)
    }
}

#[derive(Clone, Debug)]
pub struct ClipboardEntry {
    pub id: u64,
    pub text: String,
    pub source: String,
    pub timestamp: u64,
}

/// Public wrapper so other modules can build authenticated URLs.
pub fn escape_url_component(value: &str) -> String {
    urlencoding_escape(value)
}

fn ureq_error_text(err: ureq::Error) -> String {
    match err {
        ureq::Error::Status(401, _) => "PIN required or session expired.".to_string(),
        ureq::Error::Status(code, _) => format!("Server returned HTTP {code}."),
        ureq::Error::Transport(t) => format!("Connection problem: {}.", t),
    }
}

/// Minimal form/URL escaping (space, &, =, ?, #, % and non-ASCII bytes).
fn urlencoding_escape(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    for byte in value.bytes() {
        let safe = byte.is_ascii_alphanumeric()
            || matches!(byte, b'-' | b'_' | b'.' | b'~' | b'/' | b':');
        if safe {
            out.push(byte as char);
        } else {
            out.push_str(&format!("%{byte:02X}"));
        }
    }
    out
}
