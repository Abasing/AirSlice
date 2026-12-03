// "Share from This PC" — the two-way host engine.
//
// A zero-dependency HTTP/1.1 server (std TcpListener + threads) that exposes
// ONLY the scoped folders the user pinned, maps them onto a virtual root, and
// speaks the exact same wire protocol as the phone app: NDJSON /api/files,
// /api/search, Range-streaming /api/stream + /api/view + /api/download and
// on-the-fly ZIP. Any AirSlice client (the desktop app itself, or a phone
// browser) can browse this PC without knowing it is not a phone.
//
// Security model:
//   * 0 folders  -> the engine refuses to start.
//   * N folders  -> "/" lists just those pinned folders; every path is
//                   canonicalized and must resolve under one of them.
//   * Private    -> no discovery broadcast; every request must carry the
//                   passphrase (?key=... or the session cookie).

use std::collections::HashMap;
use std::io::{BufRead, BufReader, Read, Seek, Write};
use std::net::{TcpListener, TcpStream};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const MAX_HEADER_BYTES: usize = 16 * 1024;
const MAX_BODY_BYTES: usize = 128 * 1024;
const SEARCH_RESULT_CAP: usize = 400;
const SEARCH_DEPTH_CAP: usize = 8;
const CHUNK: usize = 256 * 1024;

// ---------------------------------------------------------------------------
// Public surface
// ---------------------------------------------------------------------------

#[derive(Clone, Debug)]
pub struct HostConfig {
    pub folders: Vec<String>,
    pub port: u16,
    pub public: bool,
    pub key: String,
}

#[derive(Default, Clone, Copy)]
pub struct HostStats {
    pub requests: u64,
    pub bytes_out: u64,
    pub started_at: Option<Instant>,
}

struct HostInner {
    stop: AtomicBool,
    config: Mutex<HostConfig>,
    stats: Mutex<HostStats>,
    port: Mutex<u16>,
    // RAM-only shared clipboard (symmetric with the phone's session store).
    clipboard: Mutex<Vec<ClipboardItem>>,
    clipboard_seq: AtomicU64,
}

pub struct ClipboardItem {
    pub id: u64,
    pub text: String,
    pub source: String,
    pub timestamp: u64,
}

#[derive(Clone)]
pub struct HostEngine {
    inner: Arc<HostInner>,
    join: Arc<Mutex<Option<JoinHandle<()>>>>,
}

impl HostEngine {
    /// Starts the engine; returns the bound port. Refuses when no folder is
    /// pinned (Gemini's "0 folders selected: server won't start").
    pub fn start(config: HostConfig) -> Result<(HostEngine, u16), String> {
        if config.folders.is_empty() {
            return Err("Pin at least one folder before hosting from This PC.".to_string());
        }
        // Canonicalize the roots up front; the guard compares canonical paths.
        let mut roots: Vec<PathBuf> = Vec::new();
        for folder in &config.folders {
            match std::fs::canonicalize(folder) {
                Ok(path) => roots.push(normalize_path(&path)),
                Err(err) => {
                    return Err(format!("Folder {} is not accessible: {err}", folder));
                }
            }
        }
        let listener = TcpListener::bind(("0.0.0.0", config.port))
            .map_err(|err| format!("Port {} is taken: {err}. Free it or pick another in Settings.", config.port))?;
        let port = listener
            .local_addr()
            .map(|addr| addr.port())
            .unwrap_or(config.port);

        let inner = Arc::new(HostInner {
            stop: AtomicBool::new(false),
            config: Mutex::new(HostConfig {
                folders: config.folders.clone(),
                port,
                public: config.public,
                key: config.key.clone(),
            }),
            stats: Mutex::new(HostStats {
                requests: 0,
                bytes_out: 0,
                started_at: Some(Instant::now()),
            }),
            port: Mutex::new(port),
            clipboard: Mutex::new(Vec::new()),
            clipboard_seq: AtomicU64::new(1),
        });

        // Keep the canonical roots alongside the listener thread via a
        // channel-free approach: recompute from config each request (cheap:
        // canonicalize only on first listing) — see resolve_roots().
        let join = Arc::new(Mutex::new(None::<JoinHandle<()>>));
        let thread_inner = Arc::clone(&inner);
        let thread_join = Arc::clone(&join);
        let handle = std::thread::spawn(move || {
            accept_loop(listener, thread_inner, roots);
        });
        *thread_join.lock().unwrap() = Some(handle);

        Ok((
            HostEngine {
                inner,
                join,
            },
            port,
        ))
    }

    pub fn stop(&self) {
        self.inner.stop.store(true, Ordering::SeqCst);
        // Drop the listener thread by connecting once to wake accept().
        let port = *self.inner.port.lock().unwrap();
        if let Ok(_wake) = std::net::TcpStream::connect(("127.0.0.1", port)) {
            // The wake connection is rejected by the loop's stop check.
        }
        if let Ok(mut guard) = self.join.lock() {
            if let Some(handle) = guard.take() {
                let _ = handle.join();
            }
        }
        if let Ok(mut stats) = self.inner.stats.lock() {
            stats.started_at = None;
        }
    }

    pub fn is_running(&self) -> bool {
        self.inner.stats.lock().map(|s| s.started_at.is_some()).unwrap_or(false)
    }

    pub fn port(&self) -> u16 {
        *self.inner.port.lock().unwrap()
    }

    pub fn stats(&self) -> HostStats {
        self.inner.stats.lock().map(|guard| *guard).unwrap_or_default()
    }

    /// LAN-facing endpoint for the host pill.
    pub fn endpoint(&self) -> Option<String> {
        if !self.is_running() {
            return None;
        }
        let ip = crate::discovery::local_lan_ip();
        Some(format!("http://{ip}:{}", self.port()))
    }
}

impl Drop for HostEngine {
    fn drop(&mut self) {
        self.stop();
    }
}

// ---------------------------------------------------------------------------
// Accept loop + request handling
// ---------------------------------------------------------------------------

fn accept_loop(listener: TcpListener, inner: Arc<HostInner>, roots: Vec<PathBuf>) {
    listener.set_nonblocking(true).ok();
    while !inner.stop.load(Ordering::SeqCst) {
        match listener.accept() {
            Ok((stream, _addr)) => {
                let thread_inner = Arc::clone(&inner);
                let thread_roots = roots.clone();
                std::thread::spawn(move || {
                    let _ = handle_connection(stream, thread_inner, thread_roots);
                });
            }
            Err(ref e) if would_block(e) => {
                std::thread::sleep(Duration::from_millis(60));
            }
            Err(_) => std::thread::sleep(Duration::from_millis(120)),
        }
    }
}

fn would_block(err: &std::io::Error) -> bool {
    matches!(
        err.kind(),
        std::io::ErrorKind::WouldBlock | std::io::ErrorKind::TimedOut
    )
}

struct Request {
    method: String,
    path: String,
    query: HashMap<String, String>,
    cookie: Option<String>,
    range: Option<String>,
    body: Vec<u8>,
}

fn read_request(stream: &mut TcpStream) -> Option<Request> {
    stream
        .set_read_timeout(Some(Duration::from_secs(10)))
        .ok()?;
    let mut reader = BufReader::new(stream.try_clone().ok()?);
    let mut request_line = String::new();
    reader.read_line(&mut request_line).ok()?;
    let mut parts = request_line.trim().split_whitespace();
    let method = parts.next()?.to_ascii_uppercase();
    let target = parts.next()?.to_string();

    let mut content_length = 0usize;
    let mut cookie = None;
    let mut range = None;
    let mut header_bytes = request_line.len();
    loop {
        let mut line = String::new();
        reader.read_line(&mut line).ok()?;
        header_bytes += line.len();
        if header_bytes > MAX_HEADER_BYTES {
            return None;
        }
        let trimmed = line.trim_end();
        if trimmed.is_empty() {
            break;
        }
        if let Some((name, value)) = trimmed.split_once(':') {
            let name = name.trim().to_ascii_lowercase();
            let value = value.trim().to_string();
            if name == "content-length" {
                content_length = value.parse().unwrap_or(0);
            } else if name == "cookie" {
                cookie = Some(value);
            } else if name == "range" {
                range = Some(value);
            }
        }
    }
    if content_length > MAX_BODY_BYTES {
        return None;
    }
    let mut body = vec![0u8; content_length];
    if content_length > 0 {
        reader.read_exact(&mut body).ok()?;
    }

    let (path, raw_query) = match target.split_once('?') {
        Some((p, q)) => (p.to_string(), q.to_string()),
        None => (target, String::new()),
    };
    let mut query = HashMap::new();
    for pair in raw_query.split('&') {
        if pair.is_empty() {
            continue;
        }
        let (k, v) = pair.split_once('=').unwrap_or((pair, ""));
        query.insert(percent_decode(k), percent_decode(v));
    }

    Some(Request {
        method,
        path: path.trim_end_matches('/').to_string(),
        query,
        cookie,
        range,
        body,
    })
}

fn handle_connection(
    mut stream: TcpStream,
    inner: Arc<HostInner>,
    roots: Vec<PathBuf>,
) -> Result<(), String> {
    let Some(request) = read_request(&mut stream) else {
        return Ok(());
    };
    if inner.stop.load(Ordering::SeqCst) {
        return Ok(());
    }
    if let Ok(mut stats) = inner.stats.lock() {
        stats.requests += 1;
    }

    let config = inner
        .config
        .lock()
        .map(|c| c.clone())
        .map_err(|_| "config lock".to_string())?;

    // Passphrase gate for private mode: key param or session cookie.
    if !config.public && !authorized(&request, &config.key) {
        return simple_response(
            &mut stream,
            401,
            "Unauthorized",
            "application/json; charset=utf-8",
            b"{\"success\":false,\"error\":\"Wrong or missing passphrase\"}".to_vec(),
            true,
        );
    }

    let out_bytes;
    let outcome = match (request.method.as_str(), request.path.as_str()) {
        (_, "/api/server-info") => {
            let host_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "This PC".into());
            let body = format!(
                "{{\"connectionMode\":\"PC_HOST\",\"deviceName\":\"{host_name} (PC)\",\"requirePin\":{},\"language\":\"en\"}}",
                !config.public
            );
            out_bytes = body.into_bytes();
            simple_response(
                &mut stream,
                200,
                "OK",
                "application/json; charset=utf-8",
                out_bytes,
                false,
            )
        }
        ("POST", "/api/login") => {
            let provided = request
                .query
                .get("pin")
                .cloned()
                .or_else(|| parse_form_pin(&request.body));
            if config.public || provided.as_deref() == Some(config.key.as_str()) {
                let response = format!(
                    "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nSet-Cookie: airslice_session={}; Path=/\r\nConnection: close\r\n\r\nok",
                    config.key
                );
                let _ = stream.write_all(response.as_bytes());
                Ok(())
            } else {
                simple_response(
                    &mut stream,
                    401,
                    "Unauthorized",
                    "application/json; charset=utf-8",
                    b"{\"success\":false,\"error\":\"Wrong passphrase\"}".to_vec(),
                    true,
                )
            }
        }
        (_, "/api/files") => serve_ndjson(&mut stream, &inner, &roots, NdjsonKind::Files, &request),
        (_, "/api/search") => serve_ndjson(&mut stream, &inner, &roots, NdjsonKind::Search, &request),
        (_, "/api/thumbnail") => simple_response(
            &mut stream,
            404,
            "Not Found",
            "application/json; charset=utf-8",
            b"{\"success\":false,\"error\":\"No thumbnail service on PC hosts\"}".to_vec(),
            true,
        ),
        ("GET", "/api/clipboard/status") => {
            let body = "{\"mode\":\"TWO_WAY\",\"latestId\":1}".to_string();
            simple_response(
                &mut stream,
                200,
                "OK",
                "application/json; charset=utf-8",
                body.into_bytes(),
                false,
            )
        }
        ("GET", "/api/clipboard") => {
            let body = clipboard_json(&inner);
            simple_response(
                &mut stream,
                200,
                "OK",
                "application/json; charset=utf-8",
                body.into_bytes(),
                false,
            )
        }
        ("POST", "/api/clipboard") => {
            let text = serde_json::from_slice::<serde_json::Value>(&request.body)
                .ok()
                .and_then(|value| value.get("text").and_then(|t| t.as_str()).map(str::to_string));
            match text {
                Some(text) if !text.trim().is_empty() && text.len() <= 64 * 1024 => {
                    let id = inner.clipboard_seq.fetch_add(1, Ordering::SeqCst);
                    if let Ok(mut items) = inner.clipboard.lock() {
                        items.push(ClipboardItem {
                            id,
                            text,
                            source: "PC".into(),
                            timestamp: SystemTime::now()
                                .duration_since(UNIX_EPOCH)
                                .map(|d| d.as_millis() as u64)
                                .unwrap_or(0),
                        });
                        if items.len() > 100 {
                            items.remove(0);
                        }
                    }
                    simple_response(
                        &mut stream,
                        201,
                        "Created",
                        "application/json; charset=utf-8",
                        b"{\"success\":true}".to_vec(),
                        false,
                    )
                }
                _ => simple_response(
                    &mut stream,
                    400,
                    "Bad Request",
                    "application/json; charset=utf-8",
                    b"{\"success\":false,\"error\":\"Missing text\"}".to_vec(),
                    true,
                ),
            }
        }
        ("DELETE", "/api/clipboard") => {
            if let Ok(mut items) = inner.clipboard.lock() {
                items.clear();
            }
            simple_response(
                &mut stream,
                200,
                "OK",
                "application/json; charset=utf-8",
                b"{\"success\":true}".to_vec(),
                false,
            )
        }
        (_, p) if p.is_empty() || p == "/" || p == "/index.html" => {
            let html = index_html(&config);
            simple_response(
                &mut stream,
                200,
                "OK",
                "text/html; charset=utf-8",
                html.into_bytes(),
                false,
            )
        }
        (_, p) if is_stream_path(p) => serve_file(&mut stream, &roots, &request),
        (_, p) if is_zip_path(p) => serve_zip(&mut stream, &roots, &request),
        _ => simple_response(
            &mut stream,
            404,
            "Not Found",
            "application/json; charset=utf-8",
            b"{\"success\":false,\"error\":\"Unknown route\"}".to_vec(),
            true,
        ),
    };
    outcome
}

fn is_stream_path(path: &str) -> bool {
    matches!(path, "/f" | "/api/stream" | "/api/view" | "/api/download")
}

fn is_zip_path(path: &str) -> bool {
    matches!(path, "/zip" | "/download-zip" | "/api/zip")
}

fn authorized(request: &Request, key: &str) -> bool {
    if request.query.get("key").map(String::as_str) == Some(key) {
        return true;
    }
    if let Some(cookie) = &request.cookie {
        return cookie.contains(&format!("airslice_session={key}"));
    }
    false
}

fn parse_form_pin(body: &[u8]) -> Option<String> {
    let text = String::from_utf8_lossy(body);
    for pair in text.trim().split('&') {
        if let Some((k, v)) = pair.split_once('=') {
            if k == "pin" {
                return Some(percent_decode(v));
            }
        }
    }
    None
}

// ---------------------------------------------------------------------------
// NDJSON listing / search (phone protocol)
// ---------------------------------------------------------------------------

enum NdjsonKind {
    Files,
    Search,
}

fn serve_ndjson(
    stream: &mut TcpStream,
    inner: &Arc<HostInner>,
    roots: &[PathBuf],
    kind: NdjsonKind,
    request: &Request,
) -> Result<(), String> {
    let config = inner.config.lock().map_err(|_| "config lock")?.clone();
    let raw_path = request.query.get("path").cloned().unwrap_or_default();
    let host_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "This PC".into());

    let header;
    let body;
    let count;

    match kind {
        NdjsonKind::Search => {
            // Search runs across every pinned root when no path is given —
            // an empty path here means the whole virtual share, never a
            // plain root listing.
            let needle = request
                .query
                .get("q")
                .map(|q| q.to_lowercase())
                .unwrap_or_default();
            let type_filter = request.query.get("type").cloned();
            let targets: Vec<PathBuf> = if raw_path.is_empty() {
                config
                    .folders
                    .iter()
                    .filter_map(|folder| std::fs::canonicalize(folder).ok())
                    .map(|path| normalize_path(&path))
                    .collect()
            } else {
                match resolve_scoped(roots, &raw_path) {
                    Some(path) => vec![path],
                    None => {
                        let err = "{\"success\":false,\"error\":\"Requested path is outside the shared folders\"}".to_string();
                        return simple_response(
                            stream,
                            403,
                            "Forbidden",
                            "application/json; charset=utf-8",
                            err.into_bytes(),
                            true,
                        );
                    }
                }
            };
            let mut matches = Vec::new();
            for target in &targets {
                walk_search(target, &needle, type_filter.as_deref(), 0, &mut matches);
            }
            count = matches.len();
            header = format!(
                "{{\"header\":true,\"folderName\":\"Search\",\"currentPath\":\"/\",\"parentPath\":null,\"totalItems\":{count}}}"
            );
            body = matches.join("\n");
        }
        NdjsonKind::Files => {
            if raw_path.is_empty() {
                // Virtual root: exactly the pinned folders, nothing else.
                let mut roots_meta = Vec::new();
                for folder in &config.folders {
                    if let Ok(canonical) = std::fs::canonicalize(folder) {
                        let canonical = normalize_path(&canonical);
                        let item_count = dir_item_count(&canonical);
                        roots_meta.push(item_json(&file_item_for_dir(&canonical, item_count)));
                    }
                }
                count = roots_meta.len();
                header = format!(
                    "{{\"header\":true,\"folderName\":\"{host_name}\",\"currentPath\":\"/\",\"parentPath\":null,\"totalItems\":{count}}}"
                );
                body = roots_meta.join("\n");
            } else {
                let target = match resolve_scoped(roots, &raw_path) {
                    Some(path) => path,
                    None => {
                        let err = "{\"success\":false,\"error\":\"Requested path is outside the shared folders\"}".to_string();
                        return simple_response(
                            stream,
                            403,
                            "Forbidden",
                            "application/json; charset=utf-8",
                            err.into_bytes(),
                            true,
                        );
                    }
                };
                if !target.is_dir() {
                    return simple_response(
                        stream,
                        404,
                        "Not Found",
                        "application/json; charset=utf-8",
                        b"{\"success\":false,\"error\":\"Not a folder\"}".to_vec(),
                        true,
                    );
                }
                let normalized = normalize_path(&target);
                let parent_display = display_path(&normalized);
                let parent_virtual = match normalized.parent() {
                    Some(parent) if roots.iter().any(|root| {
                        let parent_norm = normalize_path(parent);
                        let root_norm = normalize_path(root);
                        parent_norm.starts_with(&root_norm) || parent_norm == root_norm
                    }) => {
                        format!("/{}", display_path(&normalize_path(parent)))
                    }
                    _ => String::new(),
                };
                let folder_name = target
                    .file_name()
                    .map(|n| n.to_string_lossy().to_string())
                    .unwrap_or_else(|| host_name.clone());

                let mut items = Vec::new();
                if let Ok(entries) = std::fs::read_dir(&target) {
                    for entry in entries.flatten() {
                        items.push(item_json(&file_item_from_entry(&entry)));
                    }
                }
                items.sort();
                count = items.len();
                let parent_field = if parent_virtual.is_empty() {
                    "null".to_string()
                } else {
                    format!("\"{parent_virtual}\"")
                };
                header = format!(
                    "{{\"header\":true,\"folderName\":\"{folder_name}\",\"currentPath\":\"{parent_display}\",\"parentPath\":{parent_field},\"totalItems\":{count}}}"
                );
                body = items.join("\n");
            }
        }
    }

    let payload = if body.is_empty() {
        format!("{header}\n{{\"done\":true,\"totalItems\":{count}}}\n")
    } else {
        format!("{header}\n{body}\n{{\"done\":true,\"totalItems\":{count}}}\n")
    };
    if let Ok(mut stats) = inner.stats.lock() {
        stats.bytes_out += payload.len() as u64;
    }
    stream_response(
        stream,
        200,
        "OK",
        "application/x-ndjson",
        payload.as_bytes(),
    )
}

fn walk_search(dir: &Path, needle: &str, type_filter: Option<&str>, depth: usize, out: &mut Vec<String>) {
    if depth > SEARCH_DEPTH_CAP || out.len() >= SEARCH_RESULT_CAP {
        return;
    }
    let entries = match std::fs::read_dir(dir) {
        Ok(entries) => entries,
        Err(_) => return,
    };
    for entry in entries.flatten() {
        if out.len() >= SEARCH_RESULT_CAP {
            return;
        }
        let path = entry.path();
        let is_dir = path.is_dir();
        let item = file_item_from_entry(&entry);
        let matches_text = needle.is_empty() || item.name.to_lowercase().contains(needle);
        let matches_type = match type_filter {
            None => true,
            Some("video") => item.is_media_video,
            Some("photo") | Some("image") => item.is_media_image,
            Some("audio") => item.mime_type.starts_with("audio/"),
            Some(_) => true,
        };
        if matches_text && matches_type && (!needle.is_empty() || type_filter.is_some()) {
            out.push(item_json(&item));
        }
        if is_dir {
            walk_search(&path, needle, type_filter, depth + 1, out);
        }
    }
}

// ---------------------------------------------------------------------------
// Range streaming + ZIP
// ---------------------------------------------------------------------------

fn serve_file(stream: &mut TcpStream, roots: &[PathBuf], request: &Request) -> Result<(), String> {
    let raw_path = request.query.get("path").cloned().unwrap_or_default();
    let Some(target) = resolve_scoped(roots, &raw_path) else {
        return simple_response(
            stream,
            403,
            "Forbidden",
            "application/json; charset=utf-8",
            b"{\"success\":false,\"error\":\"Requested path is outside the shared folders\"}".to_vec(),
            true,
        );
    };
    if target.is_dir() {
        return simple_response(
            stream,
            400,
            "Bad Request",
            "application/json; charset=utf-8",
            b"{\"success\":false,\"error\":\"Path is a folder; use the ZIP endpoint\"}".to_vec(),
            true,
        );
    }
    let file = std::fs::File::open(&target).map_err(|e| format!("open: {e}"))?;
    let total = file.metadata().map(|m| m.len()).unwrap_or(0);
    let mut reader = std::io::BufReader::with_capacity(CHUNK, file);

    let mime = mime_for(&target);
    let inline = request.path != "/api/download" && !request.query.contains_key("download");
    let disposition = if inline { "inline" } else { "attachment" };
    let name = target
        .file_name()
        .map(|n| n.to_string_lossy().replace('"', ""))
        .unwrap_or_else(|| "file".into());

    let mut start: u64 = 0;
    let mut end_inclusive: u64 = total.saturating_sub(1);
    let mut is_partial = false;
    if let Some(spec) = &request.range {
        if let Some(spec) = spec.strip_prefix("bytes=") {
            let mut parts = spec.splitn(2, '-');
            let first = parts.next().unwrap_or("").trim();
            let second = parts.next().unwrap_or("").trim();
            if !first.is_empty() {
                start = first.parse().unwrap_or(0);
                if !second.is_empty() {
                    end_inclusive = second.parse().unwrap_or(total.saturating_sub(1));
                } else {
                    end_inclusive = total.saturating_sub(1);
                }
            } else {
                // Suffix form: bytes=-N (last N bytes).
                let suffix: u64 = second.parse().unwrap_or(0);
                start = total.saturating_sub(suffix);
            }
            if start < total {
                end_inclusive = end_inclusive.min(total.saturating_sub(1));
                is_partial = true;
            }
        }
    }

    if start >= total {
        return simple_response(
            stream,
            416,
            "Range Not Satisfiable",
            "application/json; charset=utf-8",
            b"{\"success\":false,\"error\":\"Range beyond end of file\"}".to_vec(),
            true,
        );
    }

    let status = if is_partial { "206 Partial Content" } else { "200 OK" };
    let length = end_inclusive - start + 1;
    let head = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {mime}\r\nContent-Length: {length}\r\nAccept-Ranges: bytes\r\nContent-Disposition: {disposition}; filename=\"{name}\"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
    );
    stream.write_all(head.as_bytes()).map_err(|e| format!("write: {e}"))?;
    reader
        .seek(std::io::SeekFrom::Start(start))
        .map_err(|e| format!("seek: {e}"))?;
    let mut remaining = length;
    let mut buffer = vec![0u8; CHUNK];
    while remaining > 0 {
        let want = remaining.min(CHUNK as u64) as usize;
        let read = reader.read(&mut buffer[..want]).map_err(|e| format!("read: {e}"))?;
        if read == 0 {
            break;
        }
        stream.write_all(&buffer[..read]).map_err(|e| format!("send: {e}"))?;
        remaining -= read as u64;
    }
    Ok(())
}

fn serve_zip(stream: &mut TcpStream, roots: &[PathBuf], request: &Request) -> Result<(), String> {
    let mut targets: Vec<PathBuf> = Vec::new();
    if let Some(paths) = request.query.get("paths") {
        for one in paths.split('\u{1}') {
            if let Some(resolved) = resolve_scoped(roots, one) {
                targets.push(resolved);
            }
        }
    }
    if targets.is_empty() {
        if let Some(one) = request.query.get("path") {
            if let Some(resolved) = resolve_scoped(roots, one) {
                targets.push(resolved);
            }
        }
    }
    if targets.is_empty() {
        return simple_response(
            stream,
            404,
            "Not Found",
            "application/json; charset=utf-8",
            b"{\"success\":false,\"error\":\"No valid files for ZIP\"}".to_vec(),
            true,
        );
    }

    let temp_path = std::env::temp_dir().join(format!(
        "airslice_zip_{}.tmp",
        SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map(|d| d.as_millis())
            .unwrap_or(0)
    ));
    let result = (|| -> Result<u64, String> {
        let temp = std::fs::File::create(&temp_path).map_err(|e| format!("temp: {e}"))?;
        let mut writer = zip::ZipWriter::new(temp);
        let options = zip::write::SimpleFileOptions::default();
        for target in &targets {
            add_to_zip(&mut writer, target, options)?;
        }
        let finished = writer
            .finish()
            .map_err(|e| format!("zip finish: {e}"))?;
        let size = finished
            .metadata()
            .map(|m| m.len())
            .map_err(|e| format!("stat: {e}"))?;
        Ok(size)
    })();

    let size = match result {
        Ok(size) => size,
        Err(err) => {
            let _ = std::fs::remove_file(&temp_path);
            return Err(err);
        }
    };

    let mut file = std::fs::File::open(&temp_path).map_err(|e| format!("reopen: {e}"))?;
    let head = format!(
        "HTTP/1.1 200 OK\r\nContent-Type: application/zip\r\nContent-Length: {size}\r\nContent-Disposition: attachment; filename=\"AirSlice_Share.zip\"\r\nConnection: close\r\n\r\n"
    );
    stream.write_all(head.as_bytes()).map_err(|e| format!("write: {e}"))?;
    let mut buffer = vec![0u8; CHUNK];
    loop {
        let read = file.read(&mut buffer).map_err(|e| format!("zip read: {e}"))?;
        if read == 0 {
            break;
        }
        stream.write_all(&buffer[..read]).map_err(|e| format!("zip send: {e}"))?;
    }
    let _ = std::fs::remove_file(&temp_path);
    Ok(())
}

fn add_to_zip(
    writer: &mut zip::ZipWriter<std::fs::File>,
    path: &Path,
    options: zip::write::SimpleFileOptions,
) -> Result<(), String> {
    if path.is_dir() {
        let entries = std::fs::read_dir(path).map_err(|e| format!("readdir: {e}"))?;
        for entry in entries.flatten() {
            add_to_zip(writer, &entry.path(), options)?;
        }
        Ok(())
    } else {
        let name = path
            .file_name()
            .map(|n| n.to_string_lossy().to_string())
            .unwrap_or_else(|| "file".into());
        writer
            .start_file(name, options)
            .map_err(|e| format!("zip entry: {e}"))?;
        let mut file = std::fs::File::open(path).map_err(|e| format!("open: {e}"))?;
        std::io::copy(&mut file, writer).map_err(|e| format!("zip copy: {e}"))?;
        Ok(())
    }
}

// ---------------------------------------------------------------------------
// Scoped path resolution (the security core)
// ---------------------------------------------------------------------------

/// Resolves a virtual path ("/D:/Media/Movies" or "D:/Media/Movies") to a real
/// path, guaranteeing the canonical result stays under one of the roots.
fn resolve_scoped(roots: &[PathBuf], raw: &str) -> Option<PathBuf> {
    let mut cleaned = raw.trim().to_string();
    while cleaned.starts_with('/') {
        cleaned.remove(0);
    }
    if cleaned.contains("..") {
        return None;
    }
    let cleaned = cleaned.replace('\\', "/");
    if cleaned.is_empty() {
        return None;
    }
    // Clients send paths both with and without the virtual-root slash.
    let variants = [cleaned.clone(), format!("/{cleaned}")];
    for root in roots {
        let root_str = display_path(root).trim_end_matches('/').to_string();
        for variant in &variants {
            if variant == &root_str || variant.starts_with(&format!("{root_str}/")) {
                let candidate =
                    PathBuf::from(variant.replace('/', std::path::MAIN_SEPARATOR_STR));
                let canonical = std::fs::canonicalize(&candidate).ok()?;
                let canonical = normalize_path(&canonical);
                let root_canonical = normalize_path(root);
                if canonical == root_canonical || canonical.starts_with(&root_canonical) {
                    return Some(canonical);
                }
            }
        }
    }
    None
}

fn normalize_path(path: &Path) -> PathBuf {
    let text = path.to_string_lossy().replace('\\', "/");
    let text = text.strip_prefix("//?/UNC/").map(|rest| format!("//{rest}")).unwrap_or(text);
    let text = text.strip_prefix("//?/").unwrap_or(&text).to_string();
    PathBuf::from(text)
}

fn display_path(path: &Path) -> String {
    let text = path.to_string_lossy().replace('\\', "/");
    let text = text.strip_prefix("//?/").unwrap_or(&text).to_string();
    if !text.starts_with('/') {
        format!("/{text}")
    } else {
        text
    }
}

// ---------------------------------------------------------------------------
// File items (phone-protocol JSON)
// ---------------------------------------------------------------------------

fn file_item_for_dir(dir: &Path, item_count: usize) -> FileEntry {
    let name = dir
        .file_name()
        .map(|n| n.to_string_lossy().to_string())
        .unwrap_or_else(|| "Share".into());
    FileEntry {
        name,
        path: display_path(dir),
        is_directory: true,
        size_bytes: 0,
        formatted_size: format!("{item_count} items"),
        formatted_date: String::new(),
        mime_type: "inode/directory".into(),
        is_media_image: false,
        is_media_video: false,
        dir_path: None,
    }
}

#[derive(Clone)]
struct FileEntry {
    name: String,
    path: String,
    is_directory: bool,
    size_bytes: u64,
    formatted_size: String,
    formatted_date: String,
    mime_type: String,
    is_media_image: bool,
    is_media_video: bool,
    dir_path: Option<String>,
}

fn json_escape(value: &str) -> String {
    let mut out = String::with_capacity(value.len() + 8);
    for c in value.chars() {
        match c {
            '"' => out.push_str("\\\""),
            '\\' => out.push_str("\\\\"),
            '\n' => out.push_str("\\n"),
            '\r' => out.push_str("\\r"),
            '\t' => out.push_str("\\t"),
            c if (c as u32) < 0x20 => out.push(' '),
            c => out.push(c),
        }
    }
    out
}

fn item_json(item: &FileEntry) -> String {
    let dir_path_field = match &item.dir_path {
        Some(dir) => format!("\"{}\"", json_escape(dir)),
        None => "null".to_string(),
    };
    format!(
        "{{\"name\":\"{}\",\"path\":\"{}\",\"isDirectory\":{},\"sizeBytes\":{},\"formattedSize\":\"{}\",\"formattedDate\":\"{}\",\"mimeType\":\"{}\",\"isMediaImage\":{},\"isMediaVideo\":{},\"dirPath\":{}}}",
        json_escape(&item.name),
        json_escape(&item.path),
        item.is_directory,
        item.size_bytes,
        json_escape(&item.formatted_size),
        json_escape(&item.formatted_date),
        json_escape(&item.mime_type),
        item.is_media_image,
        item.is_media_video,
        dir_path_field
    )
}

fn file_item_from_entry(entry: &std::fs::DirEntry) -> FileEntry {
    let path = entry.path();
    let metadata = entry.metadata().ok();
    let is_directory = metadata.as_ref().map(|m| m.is_dir()).unwrap_or(false);
    let name = entry.file_name().to_string_lossy().to_string();
    let mime = if is_directory {
        "inode/directory".to_string()
    } else {
        mime_for(&path)
    };
    let ext = path
        .extension()
        .map(|e| e.to_string_lossy().to_ascii_lowercase())
        .unwrap_or_default();
    let is_media_video = matches!(
        ext.as_str(),
        "mp4" | "mkv" | "webm" | "mov" | "avi" | "mpg" | "mpeg" | "3gp" | "ts" | "m4v" | "hevc"
    );
    let is_media_image = matches!(
        ext.as_str(),
        "jpg" | "jpeg" | "png" | "webp" | "gif" | "bmp" | "heic" | "heif" | "dng" | "tiff"
    );
    FileEntry {
        name: name.clone(),
        path: display_path(&normalize_path(&path)),
        is_directory,
        size_bytes: metadata.as_ref().map(|m| m.len()).unwrap_or(0),
        formatted_size: if is_directory {
            String::new()
        } else {
            format_size(metadata.as_ref().map(|m| m.len()).unwrap_or(0))
        },
        formatted_date: metadata
            .as_ref()
            .and_then(|m| m.modified().ok())
            .map(system_time_to_string)
            .unwrap_or_default(),
        mime_type: mime,
        is_media_image,
        is_media_video,
        dir_path: None,
    }
}

fn dir_item_count(dir: &Path) -> usize {
    std::fs::read_dir(dir)
        .map(|entries| entries.flatten().count())
        .unwrap_or(0)
}

fn format_size(bytes: u64) -> String {
    const KB: f64 = 1024.0;
    const MB: f64 = KB * KB;
    const GB: f64 = MB * KB;
    const TB: f64 = GB * KB;
    let value = bytes as f64;
    if value >= TB {
        format!("{:.1} TB", value / TB)
    } else if value >= GB {
        format!("{:.1} GB", value / GB)
    } else if value >= MB {
        format!("{:.1} MB", value / MB)
    } else if value >= KB {
        format!("{:.0} KB", value / KB)
    } else {
        format!("{bytes} B")
    }
}

fn system_time_to_string(time: SystemTime) -> String {
    let seconds = time
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as i64)
        .unwrap_or(0);
    let days = seconds.div_euclid(86_400);
    let rem = seconds.rem_euclid(86_400);
    let (y, m, d) = civil_from_days(days);
    format!("{y:04}-{m:02}-{d:02} {:02}:{:02}", rem / 3600, (rem % 3600) / 60)
}

/// Howard Hinnant's civil-from-days algorithm (no chrono dependency).
fn civil_from_days(days: i64) -> (i64, u32, u32) {
    let z = days + 719_468;
    let era = z.div_euclid(146_097);
    let doe = z.rem_euclid(146_097);
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
    let m = if mp < 10 { mp + 3 } else { mp - 9 } as u32;
    (if m <= 2 { y + 1 } else { y }, m, d)
}

fn mime_for(path: &Path) -> String {
    let ext = path
        .extension()
        .map(|e| e.to_string_lossy().to_ascii_lowercase())
        .unwrap_or_default();
    match ext.as_str() {
        "mp4" | "m4v" => "video/mp4",
        "mkv" => "video/x-matroska",
        "webm" => "video/webm",
        "mov" => "video/quicktime",
        "avi" => "video/x-msvideo",
        "ts" => "video/mp2t",
        "jpg" | "jpeg" => "image/jpeg",
        "png" => "image/png",
        "webp" => "image/webp",
        "gif" => "image/gif",
        "bmp" => "image/bmp",
        "heic" | "heif" => "image/heic",
        "dng" => "image/x-adobe-dng",
        "mp3" => "audio/mpeg",
        "flac" => "audio/flac",
        "wav" => "audio/wav",
        "ogg" => "audio/ogg",
        "opus" => "audio/opus",
        "m4a" => "audio/mp4",
        "srt" => "application/x-subrip",
        "vtt" => "text/vtt",
        "txt" | "md" | "log" => "text/plain; charset=utf-8",
        "pdf" => "application/pdf",
        "zip" => "application/zip",
        "apk" => "application/vnd.android.package-archive",
        _ => "application/octet-stream",
    }
    .to_string()
}

// ---------------------------------------------------------------------------
// Small HTTP helpers
// ---------------------------------------------------------------------------

fn stream_response(
    stream: &mut TcpStream,
    code: u16,
    reason: &str,
    content_type: &str,
    body: &[u8],
) -> Result<(), String> {
    // Connection: close + no Content-Length signals read-to-EOF streaming for
    // the NDJSON line protocol; every major HTTP client handles this.
    let head = format!(
        "HTTP/1.1 {code} {reason}\r\nContent-Type: {content_type}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
    );
    stream.write_all(head.as_bytes()).map_err(|e| format!("write: {e}"))?;
    stream.write_all(body).map_err(|e| format!("send: {e}"))?;
    stream.flush().ok();
    Ok(())
}

fn simple_response(
    stream: &mut TcpStream,
    code: u16,
    reason: &str,
    content_type: &str,
    body: Vec<u8>,
    close: bool,
) -> Result<(), String> {
    let connection = if close { "close" } else { "keep-alive" };
    let head = format!(
        "HTTP/1.1 {code} {reason}\r\nContent-Type: {content_type}\r\nContent-Length: {}\r\nCache-Control: no-store\r\nConnection: {connection}\r\n\r\n",
        body.len()
    );
    stream.write_all(head.as_bytes()).map_err(|e| format!("write: {e}"))?;
    stream.write_all(&body).map_err(|e| format!("send: {e}"))?;
    stream.flush().ok();
    Ok(())
}

fn percent_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        match bytes[i] {
            b'%' if i + 2 < bytes.len() => {
                let hi = (bytes[i + 1] as char).to_digit(16);
                let lo = (bytes[i + 2] as char).to_digit(16);
                if let (Some(hi), Some(lo)) = (hi, lo) {
                    out.push((hi * 16 + lo) as u8);
                    i += 3;
                } else {
                    out.push(bytes[i]);
                    i += 1;
                }
            }
            b'+' => {
                out.push(b' ');
                i += 1;
            }
            byte => {
                out.push(byte);
                i += 1;
            }
        }
    }
    String::from_utf8_lossy(&out).to_string()
}

fn clipboard_json(inner: &Arc<HostInner>) -> String {
    let items = inner.clipboard.lock().map(|items| {
        let parts: Vec<String> = items
            .iter()
            .map(|item| {
                format!(
                    "{{\"id\":{},\"text\":\"{}\",\"source\":\"{}\",\"timestamp\":{}}}",
                    item.id,
                    json_escape(&item.text),
                    item.source,
                    item.timestamp
                )
            })
            .collect();
        format!("{{\"items\":[{}]}}", parts.join(","))
    });
    items.unwrap_or_else(|_| "{\"items\":[]}".to_string())
}

// ---------------------------------------------------------------------------
// The self-contained browser page (phone opens http://pc-ip:port)
// ---------------------------------------------------------------------------

fn index_html(config: &HostConfig) -> String {
    let host_name = std::env::var("COMPUTERNAME").unwrap_or_else(|_| "This PC".into());
    let needs_key = if config.public { "" } else { "1" };
    format!(
        r#"<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>AirSlice · {host_name}</title>
<style>
:root {{ --bg:#0b0b0d; --surface:#161618; --surface2:#1c1c1e; --line:rgba(255,255,255,.08); --text:#f8fafc; --dim:#8e8e93; --blue:#0a84ff; --green:#30d158; }}
* {{ box-sizing:border-box; -webkit-tap-highlight-color:transparent; }}
body {{ margin:0; background:var(--bg); color:var(--text); font:14px/1.45 -apple-system,'Segoe UI',system-ui,sans-serif; min-height:100dvh; }}
header {{ position:sticky; top:0; z-index:10; background:rgba(11,11,13,.9); backdrop-filter:blur(18px); border-bottom:1px solid var(--line); padding:12px 16px; display:flex; align-items:center; gap:10px; }}
.mark {{ width:26px; height:26px; border-radius:8px; background:var(--blue); display:flex; align-items:center; justify-content:center; font-weight:700; }}
h1 {{ font-size:16px; margin:0; }}
.sub {{ color:var(--dim); font-size:12px; }}
main {{ max-width:1080px; margin:0 auto; padding:16px; }}
.crumbs {{ display:flex; align-items:center; gap:6px; flex-wrap:wrap; margin:4px 0 12px; font-size:13px; color:var(--dim); }}
.crumbs a {{ color:var(--text); text-decoration:none; opacity:.9; }}
.search {{ width:100%; padding:10px 14px; border-radius:12px; border:1px solid var(--line); background:var(--surface2); color:var(--text); outline:none; margin-bottom:14px; }}
.grid {{ display:grid; grid-template-columns:repeat(auto-fill,minmax(150px,1fr)); gap:12px; }}
.tile {{ background:var(--surface); border:1px solid var(--line); border-radius:16px; padding:14px; display:flex; flex-direction:column; gap:8px; min-height:110px; cursor:pointer; }}
.tile:hover {{ background:var(--surface2); }}
.tile .glyph {{ width:34px; height:34px; border-radius:10px; display:flex; align-items:center; justify-content:center; font-weight:700; font-size:13px; }}
.tile .name {{ font-weight:600; font-size:13px; overflow:hidden; text-overflow:ellipsis; display:-webkit-box; -webkit-line-clamp:2; -webkit-box-orient:vertical; }}
.tile .meta {{ color:var(--dim); font-size:11px; }}
.row {{ display:flex; align-items:center; gap:12px; background:var(--surface); border:1px solid var(--line); border-radius:14px; padding:12px 14px; margin-bottom:8px; }}
.row:hover {{ background:var(--surface2); }}
.row .name {{ flex:1; min-width:0; overflow:hidden; text-overflow:ellipsis; white-space:nowrap; font-weight:600; font-size:13.5px; }}
.row .meta {{ color:var(--dim); font-size:11.5px; white-space:nowrap; }}
.btn {{ border:1px solid var(--line); background:var(--surface2); color:var(--text); border-radius:999px; padding:7px 14px; font-size:12px; font-weight:600; text-decoration:none; cursor:pointer; }}
.btn.primary {{ background:#fafafa; color:#09090b; border-color:transparent; }}
.key-box {{ max-width:380px; margin:16vh auto; background:var(--surface); border:1px solid var(--line); border-radius:20px; padding:24px; }}
.key-box input {{ width:100%; margin-top:12px; padding:11px 14px; border-radius:12px; border:1px solid var(--line); background:var(--surface2); color:var(--text); outline:none; }}
.key-box .btn {{ width:100%; margin-top:12px; text-align:center; display:block; }}
.empty {{ text-align:center; color:var(--dim); padding:60px 0; }}
.tag {{ position:absolute; top:8px; right:8px; font-size:10px; font-weight:700; color:var(--green); background:rgba(48,209,88,.15); border-radius:999px; padding:2px 8px; }}
footer {{ text-align:center; color:var(--dim); font-size:11.5px; padding:24px 0 40px; }}
</style>
</head>
<body>
<div id="gate" class="key-box" style="display:none">
  <h1 style="font-size:18px;margin:0">Private share</h1>
  <p class="sub">This AirSlice PC is unlisted. Enter the passphrase shown in the desktop app.</p>
  <input id="keyInput" type="password" placeholder="Passphrase (e.g. neon-942)">
  <button class="btn primary" onclick="saveKey()">Connect privately</button>
</div>
<div id="app" style="display:none">
<header>
  <div class="mark">A</div>
  <div style="flex:1;min-width:0">
    <h1>AirSlice · {host_name}</h1>
    <div class="sub">Scoped share · only pinned folders are exposed</div>
  </div>
  <a class="btn" id="keyChip" style="display:none" onclick="clearKey()">Private</a>
</header>
<main>
  <div class="crumbs" id="crumbs"></div>
  <input class="search" id="search" placeholder="Search this share… (live, recursive)" onkeydown="if(event.key==='Enter')runSearch()">
  <div id="content"></div>
</main>
<footer>AirSlice for Windows · local LAN share · nothing leaves this network</footer>
</div>
<script>
const NEEDS_KEY = {needs_key} === "1";
let path = "";
function qs() {{ return NEEDS_KEY ? "&key=" + encodeURIComponent(localStorage.getItem("airslice_key") || "") : ""; }}
function saveKey() {{
  localStorage.setItem("airslice_key", document.getElementById("keyInput").value.trim());
  boot();
}}
function clearKey() {{
  localStorage.removeItem("airslice_key");
  location.reload();
}}
function boot() {{
  if (NEEDS_KEY && !localStorage.getItem("airslice_key")) {{
    document.getElementById("gate").style.display = "block";
    document.getElementById("app").style.display = "none";
    return;
  }}
  document.getElementById("gate").style.display = "none";
  document.getElementById("app").style.display = "block";
  if (NEEDS_KEY) document.getElementById("keyChip").style.display = "inline-block";
  load(path);
}}
async function load(p) {{
  const res = await fetch("/api/files?path=" + encodeURIComponent(p) + qs());
  if (res.status === 401) {{
    localStorage.removeItem("airslice_key");
    return boot();
  }}
  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  const items = [];
  let header = null;
  while (true) {{
    const {{done, value}} = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, {{stream:true}});
    let index;
    while ((index = buffer.indexOf("\n")) >= 0) {{
      const line = buffer.slice(0, index).trim();
      buffer = buffer.slice(index + 1);
      if (!line) continue;
      try {{
        const json = JSON.parse(line);
        if (json.header) header = json;
        else if (json.done) {{}}
        else items.push(json);
      }} catch (e) {{}}
    }}
  }}
  path = p;
  render(header, items);
}}
function render(header, items) {{
  const crumbs = document.getElementById("crumbs");
  const content = document.getElementById("content");
  const current = header && header.currentPath ? header.currentPath : "/";
  const parts = current.split("/").filter(Boolean);
  let acc = "";
  let html = '<a onclick="load(\'\')" href="javascript:void(0)">' + (header ? header.folderName : "Home") + '</a>';
  for (const part of parts) {{
    acc += "/" + part;
    html += ' <span>/</span> <a onclick="load(\'' + acc + '\')" href="javascript:void(0)">' + decodeURIComponent(part.split("/").pop()) + '</a>';
  }}
  crumbs.innerHTML = html;
  if (!items.length) {{
    content.innerHTML = '<div class="empty">This folder is empty.</div>';
    return;
  }}
  const folders = items.filter(i => i.isDirectory);
  const files = items.filter(i => !i.isDirectory);
  let out = "";
  if (folders.length) {{
    out += '<div class="grid">';
    for (const folder of folders) {{
      out += '<div class="tile" onclick="load(\'' + folder.path + '\')">'
        + '<div class="glyph" style="background:rgba(56,189,248,.18);color:#38bdf8">D</div>'
        + '<div class="name">' + esc(folder.name) + '</div>'
        + '<div class="meta">' + (folder.formattedSize || "Folder") + '</div>'
        + '<div style="display:flex;gap:6px"><a class="btn" href="/zip?path=' + encodeURIComponent(folder.path) + qs().slice(1) + '" onclick="event.stopPropagation()">ZIP</a></div>'
        + '</div>';
    }}
    out += '</div>';
  }}
  if (files.length) {{
    out += '<div style="height:14px"></div>';
    for (const file of files) {{
      const verb = file.isMediaVideo ? "Stream" : "Open";
      out += '<div class="row">'
        + '<div class="name">' + esc(file.name) + '</div>'
        + '<div class="meta">' + esc(file.formattedSize || "") + '</div>'
        + '<a class="btn" href="/f?path=' + encodeURIComponent(file.path) + qs().slice(1) + '" target="_blank">' + verb + '</a>'
        + '<a class="btn" href="/f?path=' + encodeURIComponent(file.path) + '&download=1' + qs().slice(1) + '">Save</a>'
        + '</div>';
    }}
  }}
  content.innerHTML = out;
}}
async function runSearch() {{
  const q = document.getElementById("search").value.trim();
  if (!q) return load(path);
  const res = await fetch("/api/search?q=" + encodeURIComponent(q) + "&path=" + encodeURIComponent(path) + qs());
  const reader = res.body.getReader();
  const decoder = new TextDecoder();
  let buffer = "";
  const items = [];
  let header = null;
  while (true) {{
    const {{done, value}} = await reader.read();
    if (done) break;
    buffer += decoder.decode(value, {{stream:true}});
    let index;
    while ((index = buffer.indexOf("\n")) >= 0) {{
      const line = buffer.slice(0, index).trim();
      buffer = buffer.slice(index + 1);
      if (!line) continue;
      try {{
        const json = JSON.parse(line);
        if (json.header) header = json;
        else if (!json.done) items.push(json);
      }} catch (e) {{}}
    }}
  }}
  for (const item of items) item.name = item.dirPath ? item.dirPath + "/" + item.name : item.name;
  render(header, items);
}}
function esc(text) {{
  const div = document.createElement("div");
  div.textContent = text;
  return div.innerHTML;
}}
boot();
</script>
</body>
</html>
"#,
        host_name = host_name,
        needs_key = needs_key,
    )
}
