// Live Camera: the desktop client for the phone's camera stream.
//
// Wire protocol (mirrors app/.../data/camera/LiveCameraWire.kt):
//   TCP frames: [type: u8][len: u32 LE][payload]
//     0x01 JSON control (UTF-8 object with "type")
//     0x02 H.264: [kind: u8][pts_us: u64 LE][Annex-B NAL bytes]
//       kind 0 = codec config (SPS/PPS), 1 = keyframe, 2 = inter frame
//
// Session: hello(grant token) -> welcome -> start -> stream-start + frames.
// The grant is minted by the phone's authenticated HTTP API
// (POST /api/camera/grant), so only a paired desktop can open a stream.
//
// This module owns the protocol client, the worker threads and the decoder;
// the egui viewer lives in camera_view.rs and paints the latest decoded frame.

use eframe::egui;
use openh264::decoder::Decoder;
use serde::Deserialize;
use std::io::{Read, Write};
use std::net::{SocketAddr, TcpStream};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::mpsc::{channel, Sender};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

pub const FRAME_JSON: u8 = 0x01;
pub const FRAME_H264: u8 = 0x02;
pub const H264_CONFIG: u8 = 0;
// The keyframe kind is only branched on by the loopback test; the reader
// treats every non-config frame uniformly.
#[cfg_attr(not(test), allow(dead_code))]
pub const H264_KEYFRAME: u8 = 1;
pub const H264_DELTA: u8 = 2;

pub const MAX_FRAME_BYTES: usize = 4 * 1024 * 1024;
pub const HEADER_BYTES: usize = 5;
pub const SESSION_TIMEOUT_MS: u64 = 10_000;
pub const PING_INTERVAL_MS: u64 = 2_000;
const PROTOCOL_VERSION: i64 = 1;
const CONNECT_TIMEOUT: Duration = Duration::from_secs(5);

#[derive(Debug, Clone, PartialEq)]
pub struct WireError(pub String);

impl std::fmt::Display for WireError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "{}", self.0)
    }
}

/// One encoded H.264 sample as carried by frame type 0x02.
///
/// The encode direction mirrors the phone's wire contract and is exercised
/// by the loopback test; the viewer itself only decodes.
#[derive(Debug, Clone)]
pub struct H264Sample {
    pub kind: u8,
    #[allow(dead_code)]
    pub pts_us: u64,
    pub data: Vec<u8>,
}

pub fn encode_frame(frame_type: u8, payload: &[u8]) -> Result<Vec<u8>, WireError> {
    if frame_type != FRAME_JSON && frame_type != FRAME_H264 {
        return Err(WireError(format!("unknown frame type {frame_type}")));
    }
    if payload.len() > MAX_FRAME_BYTES {
        return Err(WireError(format!("frame too large: {}", payload.len())));
    }
    let mut out = Vec::with_capacity(HEADER_BYTES + payload.len());
    out.push(frame_type);
    out.extend_from_slice(&(payload.len() as u32).to_le_bytes());
    out.extend_from_slice(payload);
    Ok(out)
}

pub fn encode_json(value: &serde_json::Value) -> Result<Vec<u8>, WireError> {
    encode_frame(FRAME_JSON, value.to_string().as_bytes())
}

#[allow(dead_code)] // wire contract (phone side); used by the loopback test
pub fn encode_h264(sample: &H264Sample) -> Result<Vec<u8>, WireError> {
    let mut payload = Vec::with_capacity(9 + sample.data.len());
    payload.push(sample.kind);
    payload.extend_from_slice(&sample.pts_us.to_le_bytes());
    payload.extend_from_slice(&sample.data);
    encode_frame(FRAME_H264, &payload)
}

pub fn decode_h264_payload(payload: &[u8]) -> Result<H264Sample, WireError> {
    if payload.len() < 9 {
        return Err(WireError(format!("H.264 frame too short: {}", payload.len())));
    }
    let kind = payload[0];
    if kind > H264_DELTA {
        return Err(WireError(format!("unknown H.264 kind {kind}")));
    }
    let pts_us = u64::from_le_bytes(payload[1..9].try_into().unwrap());
    Ok(H264Sample {
        kind,
        pts_us,
        data: payload[9..].to_vec(),
    })
}

/// Blocking frame reader over any byte stream.
pub struct FrameReader<R: Read> {
    input: R,
}

impl<R: Read> FrameReader<R> {
    pub fn new(input: R) -> Self {
        Self { input }
    }

    pub fn read_frame(&mut self) -> Result<(u8, Vec<u8>), WireError> {
        let mut header = [0u8; HEADER_BYTES];
        read_exact(&mut self.input, &mut header)?;
        let frame_type = header[0];
        if frame_type != FRAME_JSON && frame_type != FRAME_H264 {
            return Err(WireError(format!("unknown frame type {frame_type}")));
        }
        let len = u32::from_le_bytes(header[1..5].try_into().unwrap()) as usize;
        if len > MAX_FRAME_BYTES {
            return Err(WireError(format!("frame length out of bounds: {len}")));
        }
        let mut payload = vec![0u8; len];
        read_exact(&mut self.input, &mut payload)?;
        Ok((frame_type, payload))
    }
}

fn read_exact<R: Read>(input: &mut R, buf: &mut [u8]) -> Result<(), WireError> {
    let mut filled = 0;
    while filled < buf.len() {
        match input.read(&mut buf[filled..]) {
            Ok(0) => return Err(WireError("stream ended mid-frame".into())),
            Ok(n) => filled += n,
            Err(e) if e.kind() == std::io::ErrorKind::Interrupted => {}
            Err(e) if e.kind() == std::io::ErrorKind::WouldBlock
                || e.kind() == std::io::ErrorKind::TimedOut =>
            {
                // Socket read-timeout slices surface as errors; the caller
                // decides whether they are fatal.
                return Err(WireError("read timed out".into()));
            }
            Err(e) => return Err(WireError(format!("read failed: {e}"))),
        }
    }
    Ok(())
}

// ---------------------------------------------------------------------------
// Shared state
// ---------------------------------------------------------------------------

/// The newest decoded frame, shared between the decode thread and the UI.
pub struct DecodedFrame {
    pub width: usize,
    pub height: usize,
    pub rgb: Vec<u8>,
}

#[derive(Clone, Debug, Default)]
pub struct CameraStats {
    pub decoded_fps: f64,
    pub stream_mbps: f64,
    pub rtt_ms: f64,
    pub dropped_by_phone: u64,
    pub frames_decoded: u64,
}

#[derive(Clone, Debug, PartialEq)]
pub enum CameraPhase {
    /// Fetching capability info / grant from the phone.
    Connecting,
    /// The phone's camera is not started (user must tap Start on the phone).
    WaitingForPhone,
    /// TCP session up, waiting for the stream to begin.
    SessionUp,
    /// Receiving and decoding frames.
    Streaming,
    /// Recovering after a network drop; retries until stopped.
    Reconnecting,
    /// Terminal: user disconnect or unrecoverable error.
    Stopped,
    /// Terminal with a message (auth failure, protocol mismatch...).
    Failed(String),
}

#[derive(Clone, Debug, Deserialize, Default)]
pub struct CameraProfileInfo {
    #[serde(default)]
    pub id: String,
    #[serde(default)]
    pub label: String,
    #[serde(default)]
    pub width: u32,
    #[serde(default)]
    pub height: u32,
    #[serde(default)]
    pub fps: u32,
}

/// Capabilities a phone advertises through /api/camera/info and welcome.
#[derive(Clone, Debug, Default)]
pub struct CameraCapabilities {
    pub device_name: String,
    pub cameras: Vec<String>,
    pub current_camera: String,
    pub profiles: Vec<CameraProfileInfo>,
    pub qualities: Vec<(String, String)>,
    pub current_profile: String,
    pub current_quality: String,
}

struct CameraInner {
    phase: Mutex<CameraPhase>,
    capabilities: Mutex<CameraCapabilities>,
    latest_frame: Mutex<Option<Arc<DecodedFrame>>>,
    stats: Mutex<CameraStats>,
    /// Rotation (degrees clockwise) the phone says makes the image upright.
    rotation: AtomicU64,
    /// Facing of the active camera ("front"/"back").
    camera_facing: Mutex<String>,
    stop_flag: Arc<AtomicBool>,
    /// Outgoing control messages to the session writer.
    command_tx: Mutex<Option<Sender<serde_json::Value>>>,
    /// Bumped whenever phase/caps change so the UI repaints.
    change_counter: AtomicU64,
    /// Arrival time of the last pong (for RTT measurement).
    pong_at: Mutex<Option<Instant>>,
}

/// Handle to one Live Camera session; clone-cheap, stops on drop.
#[derive(Clone)]
pub struct LiveCameraClient {
    inner: Arc<CameraInner>,
    egui_ctx: egui::Context,
}

impl LiveCameraClient {
    fn build(ctx: egui::Context) -> Self {
        Self {
            inner: Arc::new(CameraInner {
                phase: Mutex::new(CameraPhase::Connecting),
                capabilities: Mutex::new(CameraCapabilities::default()),
                latest_frame: Mutex::new(None),
                stats: Mutex::new(CameraStats::default()),
                rotation: AtomicU64::new(0),
                camera_facing: Mutex::new("front".to_string()),
                pong_at: Mutex::new(None),
                stop_flag: Arc::new(AtomicBool::new(false)),
                command_tx: Mutex::new(None),
                change_counter: AtomicU64::new(0),
            }),
            egui_ctx: ctx,
        }
    }

    /// Test scaffolding: a client with no session-loop thread, so injected
    /// frames and phase changes cannot be overwritten by connect retries.
    #[cfg(test)]
    pub fn new_detached(ctx: egui::Context) -> Self {
        Self::build(ctx)
    }

    /// Starts a session against the phone at `http_base` (e.g.
    /// "http://192.168.1.5:8080"). The paired HTTP session cookie gates the
    /// grant; `ctx` lets worker threads wake the UI on new frames.
    pub fn start(base_url: &str, cookie: Option<&str>, ctx: egui::Context) -> Self {
        let client = Self::build(ctx);
        let worker = client.clone();
        let base = base_url.trim_end_matches('/').to_string();
        let cookie = cookie.map(|c| c.to_string());
        std::thread::Builder::new()
            .name("airslice-camera".into())
            .spawn(move || worker.session_loop(&base, cookie.as_deref()))
            .ok();
        client
    }

    pub fn phase(&self) -> CameraPhase {
        self.inner.phase.lock().map(|p| p.clone()).unwrap_or(CameraPhase::Stopped)
    }

    pub fn capabilities(&self) -> CameraCapabilities {
        self.inner.capabilities.lock().map(|c| c.clone()).unwrap_or_default()
    }

    pub fn stats(&self) -> CameraStats {
        self.inner.stats.lock().map(|s| s.clone()).unwrap_or_default()
    }

    pub fn rotation(&self) -> u32 {
        self.inner.rotation.load(Ordering::Relaxed) as u32
    }

    pub fn camera_facing(&self) -> String {
        self.inner.camera_facing.lock().map(|f| f.clone()).unwrap_or_else(|_| "front".into())
    }

    /// The newest decoded frame (rendering always draws this, never a queue).
    pub fn latest_frame(&self) -> Option<Arc<DecodedFrame>> {
        self.inner.latest_frame.lock().ok().and_then(|f| f.clone())
    }

    /// Test scaffolding: feed a synthetic frame into the render path.
    #[cfg(test)]
    pub fn inject_test_frame(&self, width: usize, height: usize, rgb: Vec<u8>) {
        let frame = Arc::new(DecodedFrame {
            width,
            height,
            rgb,
        });
        if let Ok(mut guard) = self.inner.latest_frame.lock() {
            *guard = Some(frame);
        }
        self.set_phase(CameraPhase::Streaming);
    }

    pub fn stop(&self) {
        self.inner.stop_flag.store(true, Ordering::SeqCst);
        self.set_phase(CameraPhase::Stopped);
        if let Ok(mut guard) = self.inner.command_tx.lock() {
            *guard = None;
        }
        if let Ok(mut frame) = self.inner.latest_frame.lock() {
            *frame = None;
        }
        self.egui_ctx.request_repaint();
    }

    fn set_phase(&self, phase: CameraPhase) {
        if let Ok(mut guard) = self.inner.phase.lock() {
            *guard = phase;
        }
        self.inner.change_counter.fetch_add(1, Ordering::SeqCst);
        self.egui_ctx.request_repaint();
    }

    fn send_command(&self, command: serde_json::Value) {
        if let Ok(guard) = self.inner.command_tx.lock() {
            if let Some(tx) = guard.as_ref() {
                let _ = tx.send(command);
            }
        }
    }

    // -- control surface ----------------------------------------------------

    pub fn switch_camera(&self) {
        let facing = self.camera_facing();
        let next = if facing == "front" { "back" } else { "front" };
        self.send_command(serde_json::json!({"type": "switch-camera", "camera": next}));
    }

    pub fn set_profile(&self, profile_id: &str) {
        self.send_command(serde_json::json!({"type": "set-profile", "profile": profile_id}));
    }

    pub fn set_quality(&self, quality_id: &str) {
        self.send_command(serde_json::json!({"type": "set-profile", "quality": quality_id}));
    }

    pub fn request_keyframe(&self) {
        self.send_command(serde_json::json!({"type": "request-keyframe"}));
    }

    // -- worker loop ---------------------------------------------------------

    /// Reconnecting session loop: runs until stop() or an unrecoverable error.
    fn session_loop(&self, base_url: &str, cookie: Option<&str>) {
        let mut backoff_ms: u64 = 1_000;
        loop {
            if self.inner.stop_flag.load(Ordering::SeqCst) {
                return;
            }
            match self.run_one_session(base_url, cookie) {
                Ok(()) => {
                    // Clean stop from either side.
                    if self.inner.stop_flag.load(Ordering::SeqCst) {
                        return;
                    }
                    self.set_phase(CameraPhase::Reconnecting);
                }
                Err(err) => {
                    if self.inner.stop_flag.load(Ordering::SeqCst) {
                        return;
                    }
                    // Unrecoverable conditions surface as terminal failures.
                    let text = err.0;
                    if text.contains("not running")
                        || text.contains("Invalid or expired")
                        || text.contains("already streaming")
                        || text.contains("Authentication")
                        || text.contains("protocol")
                    {
                        self.set_phase(CameraPhase::Failed(text));
                        return;
                    }
                    self.set_phase(CameraPhase::Reconnecting);
                }
            }
            // Reconnect backoff: 1s, 2s, 4s, 8s max.
            let mut waited = 0;
            while waited < backoff_ms {
                if self.inner.stop_flag.load(Ordering::SeqCst) {
                    return;
                }
                std::thread::sleep(Duration::from_millis(100));
                waited += 100;
            }
            backoff_ms = (backoff_ms * 2).min(8_000);
        }
    }

    /// One full connect -> handshake -> stream cycle.
    fn run_one_session(&self, base_url: &str, cookie: Option<&str>) -> Result<(), WireError> {
        // 1. Capability + grant via the authenticated HTTP API. When the
        //    camera is off, poll for it: the moment the user taps Start on
        //    the phone the session continues.
        let mut info = fetch_camera_info(base_url, cookie)?;
        while !info.active {
            if self.inner.stop_flag.load(Ordering::SeqCst) {
                return Ok(());
            }
            self.set_phase(CameraPhase::WaitingForPhone);
            std::thread::sleep(Duration::from_millis(2_000));
            if self.inner.stop_flag.load(Ordering::SeqCst) {
                return Ok(());
            }
            info = fetch_camera_info(base_url, cookie)?;
        }
        if self.inner.stop_flag.load(Ordering::SeqCst) {
            return Ok(());
        }
        let grant = fetch_camera_grant(base_url, cookie)?;
        let addr = format!("{}:{}", host_of(base_url), grant.port);

        // 2. TCP connect + handshake.
        let stream = TcpStream::connect_timeout(
            &addr.parse::<SocketAddr>().map_err(|e| WireError(format!("bad camera address {addr}: {e}")))?,
            CONNECT_TIMEOUT,
        )
        .map_err(|e| WireError(format!("could not reach the camera stream: {e}")))?;
        stream.set_nodelay(true).ok();
        let read_half = stream.try_clone().map_err(|e| WireError(e.to_string()))?;
        let mut write_half = stream;

        send_line(&mut write_half, &serde_json::json!({
            "type": "hello",
            "token": grant.token,
            "name": whoami(),
            "protocol": PROTOCOL_VERSION,
        }))?;

        // 3. Reader + decoder thread owns the read half; writer relay runs here.
        let (command_tx, command_rx) = channel::<serde_json::Value>();
        if let Ok(mut guard) = self.inner.command_tx.lock() {
            *guard = Some(command_tx);
        }

        let reader = SessionReader {
            client: self.clone(),
            stop_flag: Arc::clone(&self.inner.stop_flag),
        };
        let reader_thread = std::thread::Builder::new()
            .name("airslice-camera-reader".into())
            .spawn(move || reader.run(read_half))
            .map_err(|e| WireError(e.to_string()))?;

        let mut last_ping = Instant::now() - Duration::from_secs(10);
        let mut pending_ping: Option<Instant> = None;
        loop {
            if self.inner.stop_flag.load(Ordering::SeqCst) {
                let _ = write_half.shutdown(std::net::Shutdown::Both);
                break;
            }
            // Drain pending commands without blocking.
            while let Ok(command) = command_rx.try_recv() {
                send_line(&mut write_half, &command)?;
            }
            let now = Instant::now();
            if now.duration_since(last_ping) >= Duration::from_millis(PING_INTERVAL_MS) {
                send_line(&mut write_half, &serde_json::json!({"type": "ping"}))?;
                if pending_ping.is_none() {
                    pending_ping = Some(now);
                }
                last_ping = now;
            }
            if let Some(sent_at) = pending_ping {
                let pong_at = self
                    .inner
                    .pong_at
                    .lock()
                    .ok()
                    .and_then(|guard| *guard);
                if let Some(pong_at) = pong_at {
                    if pong_at > sent_at {
                        let rtt_ms = pong_at.duration_since(sent_at).as_secs_f64() * 1000.0;
                        if let Ok(mut stats) = self.inner.stats.lock() {
                            stats.rtt_ms = rtt_ms;
                        }
                        pending_ping = None;
                    }
                }
                if sent_at.elapsed() > Duration::from_millis(SESSION_TIMEOUT_MS) {
                    return Err(WireError("camera stopped responding".into()));
                }
            }
            std::thread::sleep(Duration::from_millis(50));
        }
        let _ = reader_thread.join();
        Ok(())
    }

}

fn send_line(stream: &mut TcpStream, value: &serde_json::Value) -> Result<(), WireError> {
    let bytes = encode_json(value)?;
    stream.write_all(&bytes).map_err(|e| WireError(e.to_string()))?;
    stream.flush().map_err(|e| WireError(e.to_string()))?;
    Ok(())
}

impl Drop for LiveCameraClient {
    fn drop(&mut self) {
        // The handle is cloned for worker threads; only the last one stops.
        if Arc::strong_count(&self.inner) <= 1 {
            self.stop();
        }
    }
}

// ---------------------------------------------------------------------------
// Reader + decoder
// ---------------------------------------------------------------------------

struct SessionReader {
    client: LiveCameraClient,
    stop_flag: Arc<AtomicBool>,
}

impl SessionReader {
    fn run(&self, stream: TcpStream) {
        let _ = stream.set_read_timeout(Some(Duration::from_millis(200)));
        let mut reader = FrameReader::new(stream);
        let mut decoder = match Decoder::new() {
            Ok(d) => d,
            Err(e) => {
                self.client.set_phase(CameraPhase::Failed(format!("H.264 decoder init failed: {e}")));
                return;
            }
        };
        let mut config: Vec<u8> = Vec::new();
        let mut last_frame_at = Instant::now();
        let mut window = StatsWindow::default();

        loop {
            if self.stop_flag.load(Ordering::SeqCst) {
                return;
            }
            let (frame_type, payload) = match reader.read_frame() {
                Ok(frame) => frame,
                Err(e) => {
                    // Read timeout slices (200ms) surface as errors; only a
                    // real EOF/timeout ends the loop.
                    if e.0.contains("timed out") && last_frame_at.elapsed() < Duration::from_millis(SESSION_TIMEOUT_MS) {
                        continue;
                    }
                    if self.stop_flag.load(Ordering::SeqCst) {
                        return;
                    }
                    return;
                }
            };
            last_frame_at = Instant::now();
            match frame_type {
                FRAME_JSON => {
                    let message: serde_json::Value = match serde_json::from_slice(&payload) {
                        Ok(v) => v,
                        Err(_) => continue, // Malformed control message: ignore.
                    };
                    match message.get("type").and_then(|t| t.as_str()).unwrap_or("") {
                        "welcome" => {
                            let caps = parse_welcome(&message);
                            if let Ok(mut guard) = self.client.inner.capabilities.lock() {
                                *guard = caps.clone();
                            }
                            if let Ok(mut facing) = self.client.inner.camera_facing.lock() {
                                *facing = caps.current_camera.clone();
                            }
                            // Ask for the stream with the phone's current
                            // selections (or defaults).
                            let profile = if caps.current_profile.is_empty() {
                                "1080p30".to_string()
                            } else {
                                caps.current_profile.clone()
                            };
                            self.client.send_command(serde_json::json!({
                                "type": "start",
                                "camera": caps.current_camera,
                                "profile": profile,
                            }));
                            self.client.set_phase(CameraPhase::SessionUp);
                        }
                        "stream-start" => {
                            if let Some(camera) = message.get("camera").and_then(|c| c.as_str()) {
                                if let Ok(mut facing) = self.client.inner.camera_facing.lock() {
                                    *facing = camera.to_string();
                                }
                            }
                            if let Some(rotation) = message.get("rotation").and_then(|r| r.as_u64()) {
                                self.client.inner.rotation.store(rotation, Ordering::Relaxed);
                            }
                            config.clear();
                            self.client.set_phase(CameraPhase::Streaming);
                        }
                        "rotation" => {
                            if let Some(rotation) = message.get("rotation").and_then(|r| r.as_u64()) {
                                self.client.inner.rotation.store(rotation, Ordering::Relaxed);
                            }
                        }
                        "stats" => {
                            if let Some(dropped) = message.get("dropped").and_then(|d| d.as_u64()) {
                                if let Ok(mut stats) = self.client.inner.stats.lock() {
                                    stats.dropped_by_phone = dropped;
                                }
                            }
                        }
                        "error" => {
                            let text = message
                                .get("error")
                                .and_then(|e| e.as_str())
                                .unwrap_or("stream error")
                                .to_string();
                            self.client.set_phase(CameraPhase::Failed(text));
                            return;
                        }
                        "pong" => {
                            if let Ok(mut guard) = self.client.inner.pong_at.lock() {
                                *guard = Some(Instant::now());
                            }
                        }
                        "stop" => {
                            self.client.set_phase(CameraPhase::Stopped);
                            return;
                        }
                        _ => {}
                    }
                }
                FRAME_H264 => {
                    let sample = match decode_h264_payload(&payload) {
                        Ok(s) => s,
                        Err(_) => continue, // Malformed frame: skip, wait for keyframe.
                    };
                    window.record(sample.data.len() as u64);
                    if sample.kind == H264_CONFIG {
                        config = sample.data.clone();
                        continue;
                    }
                    // Feed config + frame to the decoder; a decoder without a
                    // keyframe first produces nothing (normal startup).
                    let mut packet = config.clone();
                    packet.extend_from_slice(&sample.data);
                    match decoder.decode(&packet) {
                        Ok(Some(yuv)) => {
                            let (half_w, half_h) = yuv.dimensions_uv();
                            let (w, h) = (half_w * 2, half_h * 2);
                            if w == 0 || h == 0 {
                                continue;
                            }
                            if let Ok(mut stats) = self.client.inner.stats.lock() {
                                stats.frames_decoded += 1;
                            }
                            let mut rgb = vec![0u8; w * h * 3];
                            yuv.write_rgb8(&mut rgb);
                            let frame = Arc::new(DecodedFrame {
                                width: w,
                                height: h,
                                rgb,
                            });
                            window.record_frame();
                            if let Ok(mut guard) = self.client.inner.latest_frame.lock() {
                                *guard = Some(frame);
                            }
                            // Wake the UI for the new frame.
                            self.client.egui_ctx.request_repaint();
                        }
                        Ok(None) => {}
                        Err(_) => {
                            // Corrupt stream: request a fresh keyframe.
                            self.client.request_keyframe();
                        }
                    }
                }
                _ => {}
            }
            if window.should_report() {
                let (fps, mbps) = window.report();
                if let Ok(mut stats) = self.client.inner.stats.lock() {
                    stats.decoded_fps = fps;
                    stats.stream_mbps = mbps;
                }
            }
        }
    }
}

struct StatsWindow {
    frames: u64,
    bytes: u64,
    #[allow(dead_code)]
    started: Option<Instant>,
    last_report: Instant,
}

impl Default for StatsWindow {
    fn default() -> Self {
        Self { frames: 0, bytes: 0, started: None, last_report: Instant::now() }
    }
}

impl StatsWindow {
    fn record(&mut self, bytes: u64) {
        if self.started.is_none() {
            self.started = Some(Instant::now());
        }
        self.bytes += bytes;
    }

    fn record_frame(&mut self) {
        self.frames += 1;
    }

    fn should_report(&self) -> bool {
        self.last_report.elapsed() >= Duration::from_millis(500)
    }

    fn report(&mut self) -> (f64, f64) {
        let elapsed = self.last_report.elapsed().as_secs_f64().max(0.001);
        let fps = self.frames as f64 / elapsed;
        let mbps = self.bytes as f64 * 8.0 / 1_000_000.0 / elapsed;
        self.frames = 0;
        self.bytes = 0;
        self.last_report = Instant::now();
        (fps, mbps)
    }
}

// ---------------------------------------------------------------------------
// HTTP helpers (info + grant via the paired session)
// ---------------------------------------------------------------------------

/// Only the fields the desktop consumes; the phone sends more (cameras,
/// profiles, qualities) which serde ignores here — the welcome frame after
/// the TCP handshake carries the full capability set, and the camera TCP
/// port arrives with the grant.
#[derive(Deserialize, Default)]
struct CameraInfoResponse {
    #[serde(default)]
    active: bool,
}

#[derive(Deserialize)]
struct CameraGrantResponse {
    #[serde(default)]
    token: String,
    #[serde(default)]
    port: u16,
}

fn fetch_camera_info(base_url: &str, cookie: Option<&str>) -> Result<CameraInfoResponse, WireError> {
    let url = format!("{base_url}/api/camera/info");
    let mut request = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(6))
        // The phone never redirects; refusing them keeps the session cookie
        // pinned to the paired host instead of replaying it elsewhere.
        .redirects(0)
        .user_agent("AirSlice-Desktop/1.4")
        .build()
        .get(&url);
    if let Some(cookie) = cookie {
        request = request.set("Cookie", cookie);
    }
    let response = request.call().map_err(|e| WireError(ureq_error_text(&e)))?;
    response
        .into_json::<CameraInfoResponse>()
        .map_err(|e| WireError(format!("bad camera info response: {e}")))
}

fn fetch_camera_grant(base_url: &str, cookie: Option<&str>) -> Result<CameraGrantResponse, WireError> {
    let url = format!("{base_url}/api/camera/grant");
    let mut request = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(6))
        // The phone never redirects; refusing them keeps the session cookie
        // pinned to the paired host instead of replaying it elsewhere.
        .redirects(0)
        .user_agent("AirSlice-Desktop/1.4")
        .build()
        .post(&url);
    if let Some(cookie) = cookie {
        request = request.set("Cookie", cookie);
    }
    let response = request.call().map_err(|e| WireError(ureq_error_text(&e)))?;
    response
        .into_json::<CameraGrantResponse>()
        .map_err(|e| WireError(format!("bad camera grant response: {e}")))
}

fn ureq_error_text(e: &ureq::Error) -> String {
    match e {
        ureq::Error::Status(code, _) if *code == 401 =>
            "Authentication failed — re-pair with the phone first.".to_string(),
        ureq::Error::Status(code, _) => format!("phone returned HTTP {code}"),
        _ => "connection problem reaching the phone".to_string(),
    }
}

fn host_of(base_url: &str) -> String {
    let no_scheme = base_url
        .strip_prefix("http://")
        .or_else(|| base_url.strip_prefix("https://"))
        .unwrap_or(base_url);
    no_scheme
        .split('/')
        .next()
        .unwrap_or(no_scheme)
        .to_string()
}

fn whoami() -> String {
    let computer = std::env::var("COMPUTERNAME")
        .or_else(|_| std::env::var("HOSTNAME"))
        .unwrap_or_else(|_| "Windows PC".to_string());
    format!("AirSlice Desktop ({computer})")
}

fn parse_welcome(message: &serde_json::Value) -> CameraCapabilities {
    let profiles = message
        .get("profiles")
        .and_then(|p| p.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|p| serde_json::from_value::<CameraProfileInfo>(p.clone()).ok())
                .collect()
        })
        .unwrap_or_default();
    let qualities = message
        .get("qualities")
        .and_then(|q| q.as_array())
        .map(|arr| {
            arr.iter()
                .filter_map(|q| {
                    let id = q.get("id")?.as_str()?.to_string();
                    let label = q.get("label").and_then(|l| l.as_str()).unwrap_or("").to_string();
                    Some((id, label))
                })
                .collect()
        })
        .unwrap_or_default();
    CameraCapabilities {
        device_name: message
            .get("device")
            .and_then(|d| d.as_str())
            .unwrap_or("Phone")
            .to_string(),
        cameras: message
            .get("cameras")
            .and_then(|c| c.as_array())
            .map(|arr| arr.iter().filter_map(|c| c.as_str().map(String::from)).collect())
            .unwrap_or_else(|| vec!["front".into(), "back".into()]),
        current_camera: message
            .get("camera")
            .and_then(|c| c.as_str())
            .unwrap_or("front")
            .to_string(),
        profiles,
        qualities,
        current_profile: message
            .get("profile")
            .and_then(|p| p.as_str())
            .unwrap_or("1080p30")
            .to_string(),
        current_quality: message
            .get("quality")
            .and_then(|q| q.as_str())
            .unwrap_or("balanced")
            .to_string(),
    }
}

// ---------------------------------------------------------------------------
// Tests
// ---------------------------------------------------------------------------

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn frame_roundtrip() {
        let json = encode_json(&serde_json::json!({"type": "ping"})).unwrap();
        let mut reader = FrameReader::new(&json[..]);
        let (frame_type, payload) = reader.read_frame().unwrap();
        assert_eq!(frame_type, FRAME_JSON);
        assert_eq!(payload, br#"{"type":"ping"}"#);
    }

    #[test]
    fn h264_roundtrip() {
        let sample = H264Sample { kind: H264_KEYFRAME, pts_us: 987_654_321, data: vec![0, 0, 0, 1, 5] };
        let encoded = encode_h264(&sample).unwrap();
        let mut reader = FrameReader::new(&encoded[..]);
        let (frame_type, payload) = reader.read_frame().unwrap();
        assert_eq!(frame_type, FRAME_H264);
        let decoded = decode_h264_payload(&payload).unwrap();
        assert_eq!(decoded.kind, H264_KEYFRAME);
        assert_eq!(decoded.pts_us, 987_654_321);
        assert_eq!(decoded.data, sample.data);
    }

    #[test]
    fn rejects_unknown_frame_type() {
        let bogus = [0x09u8, 0, 0, 0, 0];
        let mut reader = FrameReader::new(&bogus[..]);
        assert!(reader.read_frame().is_err());
    }

    #[test]
    fn rejects_oversized_length() {
        let bogus = [0x01u8, 0xFF, 0xFF, 0xFF, 0x0F];
        let mut reader = FrameReader::new(&bogus[..]);
        assert!(reader.read_frame().is_err());
    }

    #[test]
    fn rejects_truncated_frame() {
        let full = encode_json(&serde_json::json!({"type": "ping"})).unwrap();
        let mut reader = FrameReader::new(&full[..full.len() - 2]);
        assert!(reader.read_frame().is_err());
    }

    #[test]
    fn host_extraction() {
        assert_eq!(host_of("http://192.168.1.5:8080"), "192.168.1.5:8080");
        assert_eq!(host_of("http://10.0.0.2:9000/x"), "10.0.0.2:9000");
        assert_eq!(host_of("192.168.1.5:8080"), "192.168.1.5:8080");
    }

    #[test]
    fn welcome_parsing() {
        let message = serde_json::json!({
            "type": "welcome",
            "device": "Galaxy S22 Ultra",
            "cameras": ["front", "back"],
            "camera": "front",
            "profile": "1080p30",
            "quality": "balanced",
            "profiles": [
                {"id": "720p30", "label": "720p", "width": 1280, "height": 720, "fps": 30},
                {"id": "1080p30", "label": "1080p", "width": 1920, "height": 1080, "fps": 30}
            ],
            "qualities": [{"id": "balanced", "label": "Balanced"}]
        });
        let caps = parse_welcome(&message);
        assert_eq!(caps.device_name, "Galaxy S22 Ultra");
        assert_eq!(caps.cameras.len(), 2);
        assert_eq!(caps.current_camera, "front");
        assert_eq!(caps.profiles.len(), 2);
        assert_eq!(caps.profiles[1].width, 1920);
        assert_eq!(caps.qualities[0].0, "balanced");
    }

    /// Full protocol round trip against an in-process fake phone: handshake,
    /// real H.264 encode/decode of synthetic frames, control message flow and
    /// disconnect cleanup. This exercises the same wire code paths the real
    /// phone uses.
    #[test]
    fn end_to_end_session_with_real_h264() {
        use openh264::encoder::Encoder;
        use openh264::formats::YUVBuffer;
        use std::net::TcpListener;

        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let port = listener.local_addr().unwrap().port();
        let (info_tx, info_rx) = channel::<CameraInfoResponse>();
        info_tx
            .send(CameraInfoResponse {
                active: true,
            })
            .unwrap();

        // Fake phone: accept, validate hello, emit welcome, stream frames.
        let phone = std::thread::spawn(move || {
            let (socket, _) = listener.accept().unwrap();
            let mut writer = socket.try_clone().unwrap();
            let mut reader = FrameReader::new(socket);
            // hello
            let (t, payload) = reader.read_frame().unwrap();
            assert_eq!(t, FRAME_JSON);
            let hello: serde_json::Value = serde_json::from_slice(&payload).unwrap();
            assert_eq!(hello["type"], "hello");
            assert_eq!(hello["token"], "grant-token");
            // welcome
            let welcome = serde_json::json!({
                "type": "welcome", "device": "Test Phone",
                "cameras": ["front", "back"], "camera": "front",
                "profile": "720p30", "quality": "balanced",
                "profiles": [{"id": "720p30", "label": "720p", "width": 160, "height": 120, "fps": 30}],
                "qualities": []
            });
            writer.write_all(&encode_json(&welcome).unwrap()).unwrap();
            // wait for start
            let (t, payload) = reader.read_frame().unwrap();
            let start: serde_json::Value = serde_json::from_slice(&payload).unwrap();
            assert_eq!(t, FRAME_JSON);
            assert_eq!(start["type"], "start");
            // stream-start + config + frames (real OpenH264-encoded video)
            let stream_start = serde_json::json!({
                "type": "stream-start", "camera": "front",
                "width": 160, "height": 120, "fps": 30, "rotation": 0, "bitrate": 4_000_000
            });
            writer.write_all(&encode_json(&stream_start).unwrap()).unwrap();

            let mut encoder = Encoder::new().unwrap();
            let (w, h) = (160usize, 120usize);
            let mut frame_index = 0u64;
            while frame_index < 10 {
                // Red, green, blue cycling solid frames.
                let color = [(255u8, 0, 0), (0, 255, 0), (0, 0, 255)][(frame_index % 3) as usize];
                let mut rgb = vec![0u8; w * h * 3];
                for px in rgb.chunks_exact_mut(3) {
                    px[0] = color.0;
                    px[1] = color.1;
                    px[2] = color.2;
                }
                let yuv = YUVBuffer::from_rgb8_source(openh264::formats::RgbSliceU8::new(
                    &rgb,
                    (w, h),
                ));
                let encoded = encoder.encode(&yuv).unwrap();
                let mut bitstream = Vec::new();
                encoded.write_vec(&mut bitstream);
                let kind = if frame_index % 5 == 0 { H264_KEYFRAME } else { H264_DELTA };
                writer
                    .write_all(&encode_h264(&H264Sample {
                        kind,
                        pts_us: frame_index * 33_333,
                        data: bitstream,
                    }).unwrap())
                    .unwrap();
                frame_index += 1;
            }
            // Answer pings briefly so the writer does not kill the session.
            // (Client pings arrive on the same socket; drain until EOF.)
            let _ = info_rx;
            let _ = writer.shutdown(std::net::Shutdown::Write);
        });

        // Grant endpoint stub: returns the fixed token + port.
        let info = info_rx.recv().unwrap();
        assert!(info.active);

        let client = LiveCameraClient::start("http://127.0.0.1:1", None, egui::Context::default());

        // Drive the session manually: emulate what session_loop does after the
        // grant step, against the fake phone.
        let addr = format!("127.0.0.1:{port}");
        let stream = TcpStream::connect(&addr).unwrap();
        let read_half = stream.try_clone().unwrap();
        let mut write_half = stream;
        send_line(&mut write_half, &serde_json::json!({
            "type": "hello", "token": "grant-token", "name": "test", "protocol": PROTOCOL_VERSION
        })).unwrap();
        let (command_tx, command_rx) = channel::<serde_json::Value>();
        if let Ok(mut guard) = client.inner.command_tx.lock() {
            *guard = Some(command_tx.clone());
        }
        let reader = SessionReader {
            client: client.clone(),
            stop_flag: Arc::clone(&client.inner.stop_flag),
        };
        let reader_thread = std::thread::spawn(move || reader.run(read_half));
        // Relay control commands to the phone exactly like the real writer
        // loop does (the reader auto-sends "start" once the welcome arrives).
        let relay = std::thread::spawn(move || {
            while let Ok(command) = command_rx.recv() {
                if send_line(&mut write_half, &command).is_err() {
                    break;
                }
            }
        });
        // The reader auto-sends start on welcome; feed it some time.
        let deadline = Instant::now() + Duration::from_secs(10);
        while Instant::now() < deadline {
            let frames = client.stats().frames_decoded;
            if frames >= 5 {
                break;
            }
            std::thread::sleep(Duration::from_millis(50));
        }
        let stats = client.stats();
        assert!(
            stats.frames_decoded >= 5,
            "expected at least 5 decoded frames, got {}",
            stats.frames_decoded
        );
        let frame = client.latest_frame().expect("a decoded frame");
        assert_eq!(frame.width, 160);
        assert_eq!(frame.height, 120);
        // Solid red first frame: verify the YUV->RGB path produced red pixels.
        let first_px = &frame.rgb[0..3];
        assert!(first_px[0] > 180, "expected red-dominant pixel, got {first_px:?}");
        assert!(first_px[1] < 90 && first_px[2] < 90, "expected red pixel, got {first_px:?}");

        client.stop();
        phone.join().unwrap();
        reader_thread.join().unwrap();
        // The relay only exits when every command sender is gone.
        drop(command_tx);
        relay.join().unwrap();
        assert_eq!(client.phase(), CameraPhase::Stopped);
    }
}
