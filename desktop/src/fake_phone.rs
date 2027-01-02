// In-process fake phone for `--fake-phone` runs: a faithful stand-in for the
// Android AirSlice server so the desktop app can be driven end to end —
// pairing, browsing, and a real Live Camera H.264 stream — without hardware.
//
// Used by the CI screenshot workflow and by anyone who wants to develop or
// demo the desktop client without a phone on the network. It implements the
// same contracts as LocalServerEngine (HTTP, NDJSON listings, cookies) and
// LiveCameraManager/LiveCameraSession (grant → TCP → welcome → start →
// stream-start → Annex-B H.264), including the camera control messages.

use crate::camera::{
    encode_h264, encode_json, FrameReader, H264Sample, FRAME_JSON, H264_CONFIG, H264_DELTA,
    H264_KEYFRAME,
};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use std::time::Duration;

pub struct FakePhone {
    pub base_url: String,
    pub pin: String,
    shutdown: Arc<AtomicBool>,
}

impl Drop for FakePhone {
    fn drop(&mut self) {
        self.shutdown.store(true, Ordering::SeqCst);
    }
}

/// Color cycling for the encoded test stream — the viewer screenshot shows
/// obvious motion and lets a human confirm frames are decoding.
const STREAM_W: usize = 480;
const STREAM_H: usize = 270;

fn folder_listing(path: &str) -> Vec<serde_json::Value> {
    if path.is_empty() || path == "/" {
        [
            "Camera",
            "Movies",
            "Music",
            "Screenshots",
            "Download",
            "Documents",
        ]
        .iter()
        .map(|label| {
            serde_json::json!({
                "name": label,
                "path": format!("/{label}"),
                "isDirectory": true,
                "sizeBytes": 0,
                "formattedSize": "",
                "formattedDate": "2026-12-31 09:14",
                "mimeType": "directory",
                "isMediaImage": false,
                "isMediaVideo": false,
                "dirPath": format!("/{label}"),
            })
        })
        .chain(std::iter::once(serde_json::json!({
            "name": "Internal",
            "path": "/Internal",
            "isDirectory": true,
            "sizeBytes": 0,
            "formattedSize": "",
            "formattedDate": "2026-12-31 09:14",
            "mimeType": "directory",
            "isMediaImage": false,
            "isMediaVideo": false,
            "dirPath": "/Internal",
        })))
        .collect::<Vec<_>>()
    } else {
        let base = path.trim_end_matches('/');
        (0..8)
            .map(|i| {
                let is_vid = i % 3 == 2;
                let name = if is_vid {
                    format!("Video_{:02}.mp4", i + 1)
                } else {
                    format!("Photo_{:02}.jpg", i + 1)
                };
                serde_json::json!({
                    "name": name,
                    "path": format!("{base}/{name}"),
                    "isDirectory": false,
                    "sizeBytes": (if is_vid { 24 } else { 4 }) * 1024 * 1024 + i * 1337,
                    "formattedSize": format!("{} MB", if is_vid { 24 } else { 4 }),
                    "formattedDate": format!("2026-12-30 1{}:{}{}", i, i, i % 9),
                    "mimeType": if is_vid { "video/mp4" } else { "image/jpeg" },
                    "isMediaImage": !is_vid,
                    "isMediaVideo": is_vid,
                    "dirPath": base,
                })
            })
            .collect()
    }
}

fn ndjson_listing(path: &str) -> String {
    let items = folder_listing(path);
    let header = serde_json::json!({
        "header": true,
        "folderName": if path.is_empty() || path == "/" { "Device storage".to_string() } else { path.rsplit('/').next().unwrap_or("Folder").to_string() },
        "currentPath": path,
        "parentPath": if path.is_empty() || path == "/" { serde_json::Value::Null } else { serde_json::json!(path.rsplit_once('/').map(|(p, _)| if p.is_empty() { "/".to_string() } else { p.to_string() }).unwrap_or_else(|| "/".to_string())) },
        "totalItems": items.len(),
    });
    let mut out = vec![header.to_string()];
    for item in &items {
        out.push(item.to_string());
    }
    out.push(serde_json::json!({"done": true}).to_string());
    let mut joined = out.join("\n");
    joined.push('\n');
    joined
}

/// NDJSON stream for /api/search results (same wire shape as a listing).
fn ndjson_stream(folder_name: &str, path: &str, items: &[serde_json::Value]) -> String {
    let header = serde_json::json!({
        "header": true,
        "folderName": folder_name,
        "currentPath": path,
        "parentPath": serde_json::Value::Null,
        "totalItems": items.len(),
    });
    let mut out = vec![header.to_string()];
    for item in items {
        out.push(item.to_string());
    }
    out.push(serde_json::json!({"done": true}).to_string());
    let mut joined = out.join("\n");
    joined.push('\n');
    joined
}

/// Percent-decoding for the query values this server consumes.
fn url_decode(value: &str) -> String {
    let bytes = value.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        match bytes[i] {
            b'%' if i + 2 < bytes.len() => {
                let hex = std::str::from_utf8(&bytes[i + 1..i + 3]).unwrap_or("");
                if let Ok(byte) = u8::from_str_radix(hex, 16) {
                    out.push(byte);
                    i += 3;
                    continue;
                }
                out.push(bytes[i]);
                i += 1;
            }
            b'+' => {
                out.push(b' ');
                i += 1;
            }
            b => {
                out.push(b);
                i += 1;
            }
        }
    }
    String::from_utf8_lossy(&out).into_owned()
}

/// Small PNG served for every thumbnail request (a real decodable image so
/// the media grid shows actual previews).
fn thumbnail_png() -> Vec<u8> {
    // Encode via the image crate the desktop already bundles.
    let mut rgba = Vec::with_capacity(64 * 64 * 4);
    for y in 0..64 {
        for x in 0..64 {
            let (r, g, b) = if (x / 8 + y / 8) % 2 == 0 {
                (30u8, 44u8, 60u8)
            } else {
                (90u8, 160u8, 220u8)
            };
            rgba.extend_from_slice(&[r, g, b, 255]);
        }
    }
    let image = image::RgbaImage::from_raw(64, 64, rgba).expect("64x64 buffer");
    let mut png = std::io::Cursor::new(Vec::new());
    image
        .write_to(&mut png, image::ImageFormat::Png)
        .expect("png encode");
    png.into_inner()
}

fn respond(stream: &mut TcpStream, status: &str, ctype: &str, body: &[u8], cookie: Option<&str>) {
    let mut head = format!(
        "HTTP/1.1 {status}\r\nContent-Type: {ctype}\r\nContent-Length: {}\r\n",
        body.len()
    );
    if let Some(c) = cookie {
        head.push_str(&format!("Set-Cookie: {c}; Path=/\r\n"));
    }
    head.push_str("Connection: close\r\n\r\n");
    let _ = stream.write_all(head.as_bytes());
    let _ = stream.write_all(body);
    let _ = stream.flush();
    let _ = stream.shutdown(std::net::Shutdown::Both);
}

fn serve_http(listener: TcpListener, pin: String, camera_port: u16, shutdown: Arc<AtomicBool>) {
    for stream in listener.incoming() {
        if shutdown.load(Ordering::SeqCst) {
            return;
        }
        let Ok(mut stream) = stream else { continue };
        let mut reader = BufReader::new(stream.try_clone().expect("clone"));
        let mut request_line = String::new();
        if reader.read_line(&mut request_line).is_err() {
            continue;
        }
        let mut content_length = 0usize;
        loop {
            let mut line = String::new();
            match reader.read_line(&mut line) {
                Ok(0) => break,
                Ok(_) if line.trim().is_empty() => break,
                Ok(_) => {
                    let lower = line.to_ascii_lowercase();
                    if let Some(len) = lower.strip_prefix("content-length:") {
                        content_length = len.trim().parse().unwrap_or(0);
                    }
                }
                Err(_) => break,
            }
        }
        let mut body = Vec::new();
        if content_length > 0 {
            body.resize(content_length, 0);
            let _ = reader.read_exact(&mut body);
        }
        let body_str = String::from_utf8_lossy(&body).into_owned();

        let parts: Vec<&str> = request_line.split_whitespace().collect();
        let (method, raw_path) = match parts.as_slice() {
            [m, p, ..] => (m.to_string(), p.to_string()),
            _ => continue,
        };
        let path = raw_path.split('?').next().unwrap_or("").to_string();
        let query = raw_path
            .split_once('?')
            .map(|(_, q)| q.to_string())
            .unwrap_or_default();
        // The desktop sends the pairing PIN as a form body (pin=...&client=...).
        let pin_ok = body_str
            .split('&')
            .chain(query.split('&'))
            .any(|kv| kv == format!("pin={pin}"));

        match (method.as_str(), path.as_str()) {
            ("GET", "/api/server-info") => respond(
                &mut stream,
                "200 OK",
                "application/json",
                serde_json::json!({
                    "connectionMode": "WIFI_ROUTER",
                    "deviceName": "Fake Phone",
                    "requirePin": true,
                    "authenticated": true,
                    "language": "en",
                    "isRtl": false,
                    "uploadAllowed": true,
                    "uploadTrusted": true,
                    "platform": "android",
                })
                .to_string()
                .as_bytes(),
                None,
            ),
            ("POST", "/api/login") if pin_ok => respond(
                &mut stream,
                "200 OK",
                "application/json",
                br#"{"success": true}"#,
                Some("airslice_session=fake-session-1"),
            ),
            ("POST", "/api/login") => respond(
                &mut stream,
                "401 Unauthorized",
                "application/json",
                br#"{"error": "Wrong PIN"}"#,
                None,
            ),
            ("GET", "/api/storage") => respond(
                &mut stream,
                "200 OK",
                "application/json",
                serde_json::json!({
                    "formattedFree": "81.6GB",
                    "formattedTotal": "461.6GB",
                    "usedPercentage": 82.0,
                })
                .to_string()
                .as_bytes(),
                None,
            ),
            ("GET", "/api/files") => {
                let target = query
                    .split('&')
                    .find_map(|kv| {
                        kv.split_once('=')
                            .filter(|(k, _)| *k == "path" || *k == "from_path")
                            .map(|(_, v)| url_decode(v))
                    })
                    .unwrap_or_default();
                respond(
                    &mut stream,
                    "200 OK",
                    "application/x-ndjson",
                    ndjson_listing(&target).as_bytes(),
                    None,
                )
            }
            // Guest parity: /api/search streams a RECURSIVE listing filtered
            // by q (name contains) and type (video|photo|audio) — the real
            // engine walks the storage tree and emits dirPath per item.
            ("GET", "/api/search") => {
                let mut q = String::new();
                let mut kind = String::new();
                let mut target = String::new();
                for kv in query.split('&') {
                    if let Some((k, v)) = kv.split_once('=') {
                        match k {
                            "q" => q = url_decode(v),
                            "type" => kind = url_decode(v),
                            "path" => target = url_decode(v),
                            _ => {}
                        }
                    }
                }
                let q = q.to_lowercase();
                let kind = kind.to_lowercase();
                let mut items: Vec<serde_json::Value> = Vec::new();
                let roots: Vec<String> = if target.is_empty() {
                    folder_listing("/")
                        .iter()
                        .filter_map(|it| {
                            it.get("path").and_then(|p| p.as_str()).map(String::from)
                        })
                        .collect()
                } else {
                    vec![target.clone()]
                };
                for root in &roots {
                    let listing = if root == "/" {
                        folder_listing("/")
                    } else {
                        folder_listing(root)
                    };
                    for item in listing {
                        let name = item
                            .get("name")
                            .and_then(|n| n.as_str())
                            .unwrap_or_default()
                            .to_lowercase();
                        if !q.is_empty() && !name.contains(&q) {
                            continue;
                        }
                        if !kind.is_empty() {
                            let is_dir = item
                                .get("isDirectory")
                                .and_then(|d| d.as_bool())
                                .unwrap_or(false);
                            let is_video = item
                                .get("isMediaVideo")
                                .and_then(|v| v.as_bool())
                                .unwrap_or(false);
                            let is_image = item
                                .get("isMediaImage")
                                .and_then(|v| v.as_bool())
                                .unwrap_or(false);
                            let is_audio = item
                                .get("mimeType")
                                .and_then(|m| m.as_str())
                                .map(|m| m.starts_with("audio/"))
                                .unwrap_or(false);
                            let matched = match kind.as_str() {
                                "video" => is_video,
                                "photo" => is_image,
                                "audio" => is_audio,
                                "folder" => is_dir,
                                _ => true,
                            };
                            if !matched {
                                continue;
                            }
                        }
                        items.push(item);
                    }
                }
                let body = ndjson_stream("Device storage", &target, &items);
                respond(&mut stream, "200 OK", "application/x-ndjson", body.as_bytes(), None)
            }
            ("GET", "/api/thumbnail") => {
                respond(&mut stream, "200 OK", "image/png", &thumbnail_png(), None)
            }
            ("GET", "/api/camera/info") => respond(
                &mut stream,
                "200 OK",
                "application/json",
                serde_json::json!({ "active": true }).to_string().as_bytes(),
                None,
            ),
            ("POST", "/api/camera/grant") => respond(
                &mut stream,
                "200 OK",
                "application/json",
                serde_json::json!({
                    "success": true,
                    "token": "fake-camera-token-1",
                    "port": camera_port,
                    "expiresMs": 15_000,
                })
                .to_string()
                .as_bytes(),
                None,
            ),
            ("GET", "/api/download") | ("GET", "/api/stream") | ("GET", "/api/view") => respond(
                &mut stream,
                "200 OK",
                "application/octet-stream",
                &[0u8; 1024],
                None,
            ),
            _ => respond(
                &mut stream,
                "404 Not Found",
                "application/json",
                br#"{"error": "not found"}"#,
                None,
            ),
        }
    }
}

/// One camera session thread, faithful to LiveCameraManager: grant redeem,
/// welcome, start → stream-start → codec config + frames, ping/pong,
/// switch-camera/set-mirror handling.
fn serve_camera_session(
    mut writer: TcpStream,
    reader_stream: TcpStream,
    shutdown: Arc<AtomicBool>,
) {
    let _ = reader_stream.set_read_timeout(Some(Duration::from_millis(20)));
    let mut reader = FrameReader::new(reader_stream);
    let (frame_type, payload) = match reader.read_frame() {
        Ok(frame) => frame,
        Err(_) => return,
    };
    if frame_type != FRAME_JSON {
        return;
    }
    let hello: serde_json::Value = match serde_json::from_slice(&payload) {
        Ok(v) => v,
        Err(_) => return,
    };
    if hello["type"] != "hello" || hello["token"] != "fake-camera-token-1" {
        let _ = writer.write_all(
            &encode_json(&serde_json::json!({
                "type": "error", "error": "Invalid or expired camera grant"
            }))
            .unwrap_or_default(),
        );
        let _ = writer.shutdown(std::net::Shutdown::Both);
        return;
    }
    let welcome = serde_json::json!({
        "type": "welcome",
        "protocol": 1,
        "device": "Fake Phone",
        "cameras": ["front", "back"],
        "camera": "front",
        "profile": "480p30",
        "quality": "balanced",
        "mirrorPreview": true,
        "profiles": [
            {"id": "480p30", "label": "480p", "width": STREAM_W, "height": STREAM_H, "fps": 30}
        ],
        "qualities": [{"id": "balanced", "label": "Balanced"}],
    });
    if writer
        .write_all(&encode_json(&welcome).unwrap_or_default())
        .is_err()
    {
        return;
    }

    let mut encoder = match openh264::encoder::Encoder::new() {
        Ok(e) => e,
        Err(_) => return,
    };
    use openh264::formats::{RgbSliceU8, YUVBuffer};
    let mut frame_index = 0u64;
    let mut streaming = false;
    let mut config_sent = false;
    let mut mirror = true;
    let mut facing = "front".to_string();

    loop {
        if shutdown.load(Ordering::SeqCst) {
            return;
        }
        match reader.read_frame() {
            Ok((frame_type, payload)) => {
                if frame_type == FRAME_JSON {
                    if let Ok(message) = serde_json::from_slice::<serde_json::Value>(&payload) {
                        match message["type"].as_str().unwrap_or("") {
                            "start" => {
                                // Like LiveCameraManager: announce the stream
                                // before the first frames flow.
                                let _ = writer.write_all(
                                    &encode_json(&serde_json::json!({
                                        "type": "stream-start",
                                        "camera": facing, "width": STREAM_W,
                                        "height": STREAM_H, "fps": 30,
                                        "rotation": 0, "bitrate": 800_000,
                                        "mirrorPreview": mirror,
                                    }))
                                    .unwrap_or_default(),
                                );
                                streaming = true;
                            }
                            "ping" => {
                                let _ = writer.write_all(
                                    &encode_json(&serde_json::json!({"type": "pong"}))
                                        .unwrap_or_default(),
                                );
                            }
                            "switch-camera" => {
                                // A camera switch rebinds the encoder — fresh
                                // stream-start AND a fresh codec-config frame
                                // (a rebind creates a new MediaCodec whose
                                // first output is SPS/PPS). Faithful to
                                // LiveCameraManager: the rebind only happens
                                // while a stream is actually running, and a
                                // stream-start sent while the phone is not
                                // streaming would mask the desktop's watchdog
                                // on a lost "start".
                                facing = message["camera"].as_str().unwrap_or("back").to_string();
                                if streaming {
                                    let _ = writer.write_all(
                                        &encode_json(&serde_json::json!({
                                            "type": "stream-start",
                                            "camera": facing, "width": STREAM_W,
                                            "height": STREAM_H, "fps": 30,
                                            "rotation": 0, "bitrate": 800_000,
                                            "mirrorPreview": mirror,
                                        }))
                                        .unwrap_or_default(),
                                    );
                                    config_sent = false;
                                }
                            }
                            "set-mirror" => {
                                mirror = message["mirror"].as_bool().unwrap_or(true);
                                let _ = writer.write_all(
                                    &encode_json(&serde_json::json!({
                                        "type": "mirror", "mirror": mirror
                                    }))
                                    .unwrap_or_default(),
                                );
                            }
                            "request-keyframe" => {}
                            "stop" => return,
                            _ => {}
                        }
                    }
                }
            }
            Err(_) => {
                if !streaming {
                    std::thread::sleep(Duration::from_millis(10));
                }
            }
        }
        if streaming {
            let mut rgb = vec![0u8; STREAM_W * STREAM_H * 3];
            let step = (frame_index % 90) as usize;
            let (r, g, b) = match step / 30 {
                0 => (230u8, 40u8, 40u8),
                1 => (40u8, 200u8, 70u8),
                _ => (60u8, 90u8, 230u8),
            };
            // Gradient stripe so motion is visible frame to frame. The math
            // runs in u32: u8*u8 overflows (release wraps to near-black —
            // which is exactly the black CI viewer this once produced).
            let band = (step % 30) * STREAM_W / 30;
            for y in 0..STREAM_H {
                for x in 0..STREAM_W {
                    let shade = if (x + band) % 48 < 24 { 255u32 } else { 160u32 };
                    let idx = (y * STREAM_W + x) * 3;
                    rgb[idx] = ((r as u32 * shade) / 255) as u8;
                    rgb[idx + 1] = ((g as u32 * shade) / 255) as u8;
                    rgb[idx + 2] = ((b as u32 * shade) / 255) as u8;
                }
            }
            let yuv = YUVBuffer::from_rgb8_source(RgbSliceU8::new(&rgb, (STREAM_W, STREAM_H)));
            // Every frame an IDR: keeps the verification stream free of
            // inter-frame paths so a screenshot always shows the pattern.
            encoder.force_intra_frame();
            if let Ok(encoded) = encoder.encode(&yuv) {
                let mut bitstream = Vec::new();
                let _ = encoded.write_vec(&mut bitstream);
                if !config_sent {
                    let (sps_opt, pps_opt) = crate::camera_recorder::extract_sps_pps(&bitstream);
                    if let (Some(sps), Some(pps)) = (sps_opt, pps_opt) {
                        let mut cfg = vec![0, 0, 0, 1];
                        cfg.extend_from_slice(&sps);
                        cfg.extend_from_slice(&[0, 0, 0, 1]);
                        cfg.extend_from_slice(&pps);
                        let sample = H264Sample {
                            kind: H264_CONFIG,
                            pts_us: frame_index * 33_333,
                            data: cfg,
                        };
                        if let Ok(bytes) = encode_h264(&sample) {
                            let _ = writer.write_all(&bytes);
                            config_sent = true;
                        }
                    }
                }
                let kind = if frame_index % 30 == 0 {
                    H264_KEYFRAME
                } else {
                    H264_DELTA
                };
                let sample = H264Sample {
                    kind,
                    pts_us: frame_index * 33_333,
                    data: bitstream,
                };
                if let Ok(bytes) = encode_h264(&sample) {
                    let _ = writer.write_all(&bytes);
                }
            }
            frame_index += 1;
            if frame_index % 10 == 0 {
                let _ = writer.flush();
            }
            std::thread::sleep(Duration::from_millis(33));
        }
    }
}

impl FakePhone {
    /// Starts the HTTP and camera servers on loopback. Drop the handle (or
    /// exit the process) to stop them.
    pub fn start(pin: String) -> Self {
        let shutdown = Arc::new(AtomicBool::new(false));
        let http = TcpListener::bind("127.0.0.1:0").expect("bind http");
        let cam = TcpListener::bind("127.0.0.1:0").expect("bind camera");
        let base_url = format!(
            "http://127.0.0.1:{}",
            http.local_addr().expect("addr").port()
        );
        let camera_port = cam.local_addr().expect("addr").port();

        let http_shutdown = Arc::clone(&shutdown);
        let http_pin = pin.clone();
        std::thread::Builder::new()
            .name("airslice-fake-phone-http".into())
            .spawn(move || serve_http(http, http_pin, camera_port, http_shutdown))
            .expect("spawn http");

        let cam_shutdown = Arc::clone(&shutdown);
        std::thread::Builder::new()
            .name("airslice-fake-phone-camera".into())
            .spawn(move || {
                for stream in cam.incoming() {
                    if cam_shutdown.load(Ordering::SeqCst) {
                        return;
                    }
                    let Ok(stream) = stream else { continue };
                    let Ok(write_half) = stream.try_clone() else {
                        continue;
                    };
                    let shutdown = Arc::clone(&cam_shutdown);
                    std::thread::Builder::new()
                        .name("airslice-fake-phone-session".into())
                        .spawn(move || serve_camera_session(write_half, stream, shutdown))
                        .ok();
                }
            })
            .expect("spawn camera");

        Self {
            base_url,
            pin,
            shutdown,
        }
    }
}
