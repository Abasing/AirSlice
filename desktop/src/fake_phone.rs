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
    encode_h264, encode_json, FrameReader, H264Sample, H264_CONFIG, H264_DELTA, H264_KEYFRAME,
    FRAME_JSON,
};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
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
        ["Camera", "Movies", "Music", "Screenshots", "Download", "Documents"]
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
    let mut head = format!("HTTP/1.1 {status}\r\nContent-Type: {ctype}\r\nContent-Length: {}\r\n", body.len());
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
        let query = raw_path.split_once('?').map(|(_, q)| q.to_string()).unwrap_or_default();
        // The desktop sends the pairing PIN as a form body (pin=...&client=...).
        let pin_ok = body_str
            .split('&')
            .chain(query.split('&'))
            .any(|kv| kv == format!("pin={pin}"));

        match (method.as_str(), path.as_str()) {
            ("GET", "/api/server-info") => respond(
                &mut stream, "200 OK", "application/json",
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
                &mut stream, "200 OK", "application/json",
                br#"{"success": true}"#,
                Some("airslice_session=fake-session-1"),
            ),
            ("POST", "/api/login") => {
                respond(&mut stream, "401 Unauthorized", "application/json", br#"{"error": "Wrong PIN"}"#, None)
            }
            ("GET", "/api/storage") => respond(
                &mut stream, "200 OK", "application/json",
                serde_json::json!({
                    "formattedFree": "81.6GB",
                    "formattedTotal": "461.6GB",
                    "usedPercentage": 82.0,
                })
                .to_string()
                .as_bytes(),
                None,
            ),
            ("GET", "/api/files") | ("GET", "/api/search") => {
                let target = query
                    .split('&')
                    .find_map(|kv| {
                        kv.split_once('=')
                            .filter(|(k, _)| *k == "path" || *k == "from_path")
                            .map(|(_, v)| url_decode(v))
                    })
                    .unwrap_or_default();
                respond(&mut stream, "200 OK", "application/x-ndjson", ndjson_listing(&target).as_bytes(), None)
            }
            ("GET", "/api/thumbnail") => {
                respond(&mut stream, "200 OK", "image/png", &thumbnail_png(), None)
            }
            ("GET", "/api/camera/info") => respond(
                &mut stream, "200 OK", "application/json",
                serde_json::json!({ "active": true }).to_string().as_bytes(),
                None,
            ),
            ("POST", "/api/camera/grant") => respond(
                &mut stream, "200 OK", "application/json",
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
            ("GET", "/api/download") | ("GET", "/api/stream") | ("GET", "/api/view") => {
                respond(&mut stream, "200 OK", "application/octet-stream", &[0u8; 1024], None)
            }
            _ => respond(&mut stream, "404 Not Found", "application/json", br#"{"error": "not found"}"#, None),
        }
    }
}

/// One camera session thread, faithful to LiveCameraManager: grant redeem,
/// welcome, start → stream-start → codec config + frames, ping/pong,
/// switch-camera/set-mirror handling.
fn serve_camera_session(
    mut writer: TcpStream,
    reader_stream: TcpStream,
    phone_flip: std::sync::Arc<std::sync::Mutex<Option<bool>>>,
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
        let _ = writer.write_all(&encode_json(&serde_json::json!({
            "type": "error", "error": "Invalid or expired camera grant"
        })).unwrap_or_default());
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
    if writer.write_all(&encode_json(&welcome).unwrap_or_default()).is_err() {
        return;
    }

    // The stream itself is a committed fixture (length-prefixed Annex-B
    // access units, generated once on Linux): CI screenshots never depend on
    // an MSVC encoder, and any decode fault is attributable to the decoder.
    const FAKE_STREAM: &[u8] = include_bytes!("../fixtures/fake_camera_480x270.h264");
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
                                let _ = writer.write_all(&encode_json(
                                    &serde_json::json!({
                                        "type": "stream-start",
                                        "camera": facing, "width": STREAM_W,
                                        "height": STREAM_H, "fps": 30,
                                        "rotation": 0, "bitrate": 800_000,
                                        "mirrorPreview": mirror,
                                    }),
                                ).unwrap_or_default());
                                streaming = true;
                            }
                            // Faithful to LiveCameraManager: a camera switch
                            // rebinds the encoder (fresh stream-start) and
                            // keeps streaming.
                            "switch-camera" => {
                                // A camera switch rebinds the encoder — fresh
                                // stream-start AND a fresh codec-config frame
                                // (a rebind creates a new MediaCodec whose
                                // first output is SPS/PPS).
                                facing = message["camera"].as_str().unwrap_or("back").to_string();
                                let _ = writer.write_all(&encode_json(
                                    &serde_json::json!({
                                        "type": "stream-start",
                                        "camera": facing, "width": STREAM_W,
                                        "height": STREAM_H, "fps": 30,
                                        "rotation": 0, "bitrate": 800_000,
                                        "mirrorPreview": mirror,
                                    }),
                                ).unwrap_or_default());
                                config_sent = false;
                            }
                            // Faithful to setMirrorPreview: store and broadcast
                            // the shared state.
                            "set-mirror" => {
                                mirror = message["mirror"].as_bool().unwrap_or(true);
                                let _ = writer.write_all(&encode_json(
                                    &serde_json::json!({
                                        "type": "mirror", "mirror": mirror
                                    }),
                                ).unwrap_or_default());
                            }
                            "set-torch" => {
                                // The fake phone has no flash unit; report the
                                // state anyway so the roundtrip is observable.
                                let _ = writer.write_all(&encode_json(
                                    &serde_json::json!({
                                        "type": "torch", "on": message["on"]
                                    }),
                                ).unwrap_or_default());
                            }
                            "ping" => {
                                let _ = writer.write_all(&encode_json(
                                    &serde_json::json!({"type": "pong"}),
                                ).unwrap_or_default());
                            }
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
        // A pending phone-side flip (the phone's own Flip button) is broadcast
        // to the desktop.
        if let Some(mirror) = phone_flip.lock().unwrap().take() {
            let _ = writer.write_all(&encode_json(
                &serde_json::json!({"type": "mirror", "mirror": mirror}),
            ).unwrap_or_default());
        }
        if streaming {
            // Cycle the fixture forever: config once per pass, then the
            // length-prefixed access units.
            if !config_sent {
                let mut cursor = 0usize;
                let mut config_frame = None;
                while cursor + 4 <= FAKE_STREAM.len() {
                    let len = u32::from_le_bytes(
                        FAKE_STREAM[cursor..cursor + 4].try_into().unwrap(),
                    ) as usize;
                    let frame = &FAKE_STREAM[cursor + 4..cursor + 4 + len];
                    if config_frame.is_none() {
                        config_frame = Some(frame);
                    }
                    cursor += 4 + len;
                }
                if let Some(first) = config_frame {
                    // The fixture's first access unit carries SPS/PPS in-band;
                    // send it as codec config like MediaCodec does.
                    let sample = H264Sample {
                        kind: H264_CONFIG,
                        pts_us: 0,
                        data: first.to_vec(),
                    };
                    if let Ok(bytes) = encode_h264(&sample) {
                        let _ = writer.write_all(&bytes);
                        config_sent = true;
                    }
                }
            }
            if config_sent {
                let mut cursor = 0usize;
                let mut frame_index = 0u64;
                while cursor + 4 <= FAKE_STREAM.len() {
                    let len = u32::from_le_bytes(
                        FAKE_STREAM[cursor..cursor + 4].try_into().unwrap(),
                    ) as usize;
                    let frame = &FAKE_STREAM[cursor + 4..cursor + 4 + len];
                    let kind = if frame_index % 10 == 0 { H264_KEYFRAME } else { H264_DELTA };
                    let sample = H264Sample {
                        kind,
                        pts_us: frame_index * 33_333,
                        data: frame.to_vec(),
                    };
                    if let Ok(bytes) = encode_h264(&sample) {
                        let _ = writer.write_all(&bytes);
                    }
                    frame_index += 1;
                    cursor += 4 + len;
                    // Pace per frame so the viewer's fps stat reads like a
                    // real 30 fps stream instead of a burst.
                    std::thread::sleep(Duration::from_millis(33));
                }
                let _ = writer.flush();
            }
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
        let base_url = format!("http://127.0.0.1:{}", http.local_addr().expect("addr").port());
        let camera_port = cam.local_addr().expect("addr").port();
        let phone_flip: Arc<std::sync::Mutex<Option<bool>>> = Arc::default();

        let http_shutdown = Arc::clone(&shutdown);
        let http_pin = pin.clone();
        std::thread::Builder::new()
            .name("airslice-fake-phone-http".into())
            .spawn(move || serve_http(http, http_pin, camera_port, http_shutdown))
            .expect("spawn http");

        let cam_shutdown = Arc::clone(&shutdown);
        let cam_flip = Arc::clone(&phone_flip);
        std::thread::Builder::new()
            .name("airslice-fake-phone-camera".into())
            .spawn(move || {
                for stream in cam.incoming() {
                    if cam_shutdown.load(Ordering::SeqCst) {
                        return;
                    }
                    let Ok(stream) = stream else { continue };
                    let Ok(write_half) = stream.try_clone() else { continue };
                    let shutdown = Arc::clone(&cam_shutdown);
                    let flip = Arc::clone(&cam_flip);
                    std::thread::Builder::new()
                        .name("airslice-fake-phone-session".into())
                        .spawn(move || serve_camera_session(write_half, stream, flip, shutdown))
                        .ok();
                }
            })
            .expect("spawn camera");

        Self { base_url, pin, shutdown }
    }
}
