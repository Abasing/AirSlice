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
use std::net::{SocketAddr, TcpStream, ToSocketAddrs};
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::mpsc::{channel, Sender};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

use crate::camera_recorder::{annexb_to_avcc, extract_sps_pps, CameraRecorder};
use openh264::formats::YUVSource;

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
        return Err(WireError(format!(
            "H.264 frame too short: {}",
            payload.len()
        )));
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
            Err(e)
                if e.kind() == std::io::ErrorKind::WouldBlock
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
    /// The active lens has a flash unit, so the viewer may offer a torch.
    pub torch_available: bool,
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
    /// Mirror of the displayed image. The phone owns this state (its welcome
    /// and stream-start carry `mirrorPreview`, its "mirror" control echoes
    /// changes made from either side) so flipping on the phone and flipping
    /// here cannot disagree.
    mirror: Mutex<bool>,
    /// Torch of the phone's active camera; the phone owns this state the
    /// same way it owns mirror, and broadcasts changes to both ends.
    torch_on: Mutex<bool>,
    stop_flag: Arc<AtomicBool>,
    /// Outgoing control messages to the session writer.
    command_tx: Mutex<Option<Sender<serde_json::Value>>>,
    /// Bumped whenever phase/caps change so the UI repaints.
    change_counter: AtomicU64,
    /// Arrival time of the last pong (for RTT measurement).
    pong_at: Mutex<Option<Instant>>,
    /// The most recent connection failure, surfaced in the viewer while
    /// retrying so a stuck session explains itself.
    last_error: Mutex<Option<String>>,
    /// The user wants the session recorded (start/stop toggle).
    record_request: AtomicBool,
    /// When the current recording was requested (drives the REC timer even
    /// before the first frame opens the file).
    record_requested_at: Mutex<Option<Instant>>,
    /// The active MP4 writer, opened once the first codec config and decoded
    /// frame are available.
    recorder: Mutex<Option<CameraRecorder>>,
    /// Path of the last finished recording, surfaced as a one-shot toast.
    last_recording: Mutex<Option<String>>,
    /// Bumped whenever a recording finishes so the UI wakes for the toast.
    recording_done: AtomicU64,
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
                mirror: Mutex::new(true),
                torch_on: Mutex::new(false),
                pong_at: Mutex::new(None),
                last_error: Mutex::new(None),
                record_request: AtomicBool::new(false),
                record_requested_at: Mutex::new(None),
                recorder: Mutex::new(None),
                last_recording: Mutex::new(None),
                recording_done: AtomicU64::new(0),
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
        self.inner
            .phase
            .lock()
            .map(|p| p.clone())
            .unwrap_or(CameraPhase::Stopped)
    }

    pub fn capabilities(&self) -> CameraCapabilities {
        self.inner
            .capabilities
            .lock()
            .map(|c| c.clone())
            .unwrap_or_default()
    }

    pub fn stats(&self) -> CameraStats {
        self.inner
            .stats
            .lock()
            .map(|s| s.clone())
            .unwrap_or_default()
    }

    pub fn rotation(&self) -> u32 {
        self.inner.rotation.load(Ordering::Relaxed) as u32
    }

    pub fn camera_facing(&self) -> String {
        self.inner
            .camera_facing
            .lock()
            .map(|f| f.clone())
            .unwrap_or_else(|_| "front".into())
    }

    /// Mirror of the displayed image; the phone is the source of truth.
    pub fn mirror(&self) -> bool {
        self.inner.mirror.lock().map(|m| *m).unwrap_or(true)
    }

    /// Torch of the phone's active camera.
    pub fn torch_on(&self) -> bool {
        self.inner.torch_on.lock().map(|t| *t).unwrap_or(false)
    }

    fn set_torch_state(&self, on: bool) {
        if let Ok(mut guard) = self.inner.torch_on.lock() {
            if *guard != on {
                *guard = on;
                self.inner.change_counter.fetch_add(1, Ordering::SeqCst);
                self.egui_ctx.request_repaint();
            }
        }
    }

    fn set_mirror_state(&self, mirror: bool) {
        if let Ok(mut guard) = self.inner.mirror.lock() {
            if *guard != mirror {
                *guard = mirror;
                self.inner.change_counter.fetch_add(1, Ordering::SeqCst);
                self.egui_ctx.request_repaint();
            }
        }
    }

    /// The latest connection failure (empty when the session is healthy).
    pub fn last_error(&self) -> String {
        self.inner
            .last_error
            .lock()
            .ok()
            .and_then(|e| e.clone())
            .unwrap_or_default()
    }

    fn set_last_error(&self, text: &str) {
        if let Ok(mut guard) = self.inner.last_error.lock() {
            *guard = Some(text.to_string());
        }
    }

    fn clear_last_error(&self) {
        if let Ok(mut guard) = self.inner.last_error.lock() {
            *guard = None;
        }
    }

    /// The newest decoded frame (rendering always draws this, never a queue).
    pub fn latest_frame(&self) -> Option<Arc<DecodedFrame>> {
        self.inner.latest_frame.lock().ok().and_then(|f| f.clone())
    }

    /// Test scaffolding: feed a synthetic frame into the render path.
    #[cfg(test)]
    pub fn inject_test_frame(&self, width: usize, height: usize, rgb: Vec<u8>) {
        let frame = Arc::new(DecodedFrame { width, height, rgb });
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

    /// Flip the displayed image. Applied locally at once and mirrored to the
    /// phone (`set-mirror`), which stores it and broadcasts "mirror" back —
    /// the phone's own Flip button and the desktop button share one state.
    pub fn toggle_mirror(&self) {
        let next = !self.mirror();
        self.set_mirror_state(next);
        self.send_command(serde_json::json!({"type": "set-mirror", "mirror": next}));
    }

    /// Recording state for the selftest diagnostics.
    pub fn record_state(&self) -> (bool, bool) {
        (
            self.inner.record_request.load(Ordering::SeqCst),
            self.inner
                .recorder
                .lock()
                .map(|g| g.is_some())
                .unwrap_or(false),
        )
    }

    /// Toggle the phone's torch. The phone stores the state and broadcasts
    /// "torch" back, so the phone app's own torch button stays in sync.
    pub fn toggle_torch(&self) {
        let next = !self.torch_on();
        self.set_torch_state(next);
        self.send_command(serde_json::json!({"type": "set-torch", "on": next}));
    }

    // -- recording -----------------------------------------------------------

    /// Toggles recording of the camera session into an MP4 file under the
    /// user's Videos folder. The file is finalized when recording stops, the
    /// session drops, or the phone re-encodes at a different resolution.
    pub fn toggle_recording(&self) {
        let next = !self.inner.record_request.load(Ordering::SeqCst);
        self.inner.record_request.store(next, Ordering::SeqCst);
        if let Ok(mut at) = self.inner.record_requested_at.lock() {
            *at = if next { Some(Instant::now()) } else { None };
        }
        if !next {
            self.finish_recording();
        }
        self.inner.change_counter.fetch_add(1, Ordering::SeqCst);
        self.egui_ctx.request_repaint();
    }

    pub fn recording_active(&self) -> bool {
        self.inner.record_request.load(Ordering::SeqCst)
    }

    /// When recording started (the toggle, not the file-open moment).
    pub fn recording_started_at(&self) -> Option<Instant> {
        self.inner
            .record_requested_at
            .lock()
            .ok()
            .and_then(|at| *at)
    }

    /// The pending first-sample gap is invisible to the user; the recorder's
    /// start instant is the honest "REC" clock start.
    pub fn take_last_recording(&self) -> Option<String> {
        if self.inner.recording_done.load(Ordering::SeqCst) == 0 {
            return None;
        }
        self.inner.recording_done.store(0, Ordering::SeqCst);
        self.inner.last_recording.lock().ok()?.take()
    }

    /// Finalizes the current recording, if any. Safe from any thread. The
    /// mp4 finalize writes to disk, so it runs on a worker: stopping a
    /// recording must never freeze the caller (a UI click would stall the
    /// whole window for the duration of the disk write).
    fn finish_recording(&self) {
        let recorder = match self.inner.recorder.lock() {
            Ok(mut guard) => guard.take(),
            Err(_) => return,
        };
        let Some(mut recorder) = recorder else { return };
        let client = self.clone();
        std::thread::Builder::new()
            .name("airslice-camera-record-finalize".into())
            .spawn(move || match recorder.finish() {
                Ok(path) => {
                    if let Ok(mut slot) = client.inner.last_recording.lock() {
                        *slot = Some(path.display().to_string());
                    }
                    client.inner.recording_done.fetch_add(1, Ordering::SeqCst);
                    client.egui_ctx.request_repaint();
                }
                Err(err) => client.set_last_error(&format!("Recording failed: {err}")),
            })
            .ok();
    }

    /// Output directory for recordings: `%USERPROFILE%\Videos\AirSlice`,
    /// falling back to the executable's folder when the profile redirect is
    /// missing (portable installs, tests).
    fn record_dir() -> PathBuf {
        if let Ok(profile) = std::env::var("USERPROFILE") {
            let videos = PathBuf::from(&profile).join("Videos").join("AirSlice");
            if videos.parent().map(|p| p.exists()).unwrap_or(false) {
                return videos;
            }
        }
        std::env::current_exe()
            .ok()
            .and_then(|p| p.parent().map(|p| p.join("recordings")))
            .unwrap_or_else(|| PathBuf::from("."))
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
                    self.set_last_error(&err.0);
                    // Only genuinely unrecoverable conditions end the loop.
                    // Everything else — a grant that expired mid-flight, the
                    // phone's preemption window after a network blip, a
                    // silently rejected connection, a busy grant pool — is a
                    // race the next attempt can win, so keep retrying.
                    let text = err.0;
                    if text.contains("Authentication")
                        || text.contains("protocol")
                        || text.contains("cannot stream")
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
    ///
    /// Every exit path tears the socket down and joins the reader thread: a
    /// leaked reader holds a cloned file descriptor, which keeps the TCP
    /// connection (and the phone's session slot) alive long after this
    /// session ended and starves the reconnect loop of the phone's
    /// two-connections-per-address budget.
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
        self.clear_last_error();
        // The camera TCP server runs on its own port on the same host the
        // HTTP API is reachable at.
        let authority = host_of(base_url);
        let host = host_without_port(&authority);
        let addr = format!("{}:{}", host, grant.port);
        let socket_addr = match addr.parse::<SocketAddr>() {
            Ok(parsed) => parsed,
            Err(_) => {
                // A hostname rather than a literal IP: resolve it.
                let resolved = addr
                    .to_socket_addrs()
                    .map_err(|e| WireError(format!("bad camera address {addr}: {e}")))?
                    .next()
                    .ok_or_else(|| WireError(format!("camera address {addr} did not resolve")))?;
                resolved
            }
        };

        // 2. TCP connect + handshake.
        let stream = TcpStream::connect_timeout(&socket_addr, CONNECT_TIMEOUT)
            .map_err(|e| WireError(format!("could not reach the camera stream: {e}")))?;
        stream.set_nodelay(true).ok();

        // 3. Reader + decoder thread owns the read half; writer relay runs
        //    here. The reader also holds a clone of the write half so it can
        //    wake the writer when the stream ends (EOF, phone closed the
        //    socket, decoder death) instead of leaving it blind until the
        //    ping timeout.
        let read_half = stream.try_clone().map_err(|e| WireError(e.to_string()))?;
        let writer_wake_half = stream.try_clone().map_err(|e| WireError(e.to_string()))?;
        let mut write_half = stream;

        send_line(
            &mut write_half,
            &serde_json::json!({
                "type": "hello",
                "token": grant.token,
                "name": whoami(),
                "protocol": PROTOCOL_VERSION,
            }),
        )?;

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
            .spawn(move || reader.run(read_half, writer_wake_half))
            .map_err(|e| WireError(e.to_string()))?;

        let mut last_ping = Instant::now() - Duration::from_secs(10);
        let mut pending_ping: Option<Instant> = None;
        // A welcome without a following stream-start means the phone is stuck
        // binding its camera; sit with a bounded watchdog instead of a blank
        // "Starting the stream…" forever.
        let mut session_up_since: Option<Instant> = None;
        let outcome = 'writer: loop {
            if self.inner.stop_flag.load(Ordering::SeqCst) {
                break 'writer Ok(());
            }
            // Drain pending commands without blocking.
            while let Ok(command) = command_rx.try_recv() {
                if let Err(e) = send_line(&mut write_half, &command) {
                    break 'writer Err(e);
                }
            }
            let now = Instant::now();
            if now.duration_since(last_ping) >= Duration::from_millis(PING_INTERVAL_MS) {
                if let Err(e) = send_line(&mut write_half, &serde_json::json!({"type": "ping"})) {
                    break 'writer Err(e);
                }
                if pending_ping.is_none() {
                    pending_ping = Some(now);
                }
                last_ping = now;
            }
            if let Some(sent_at) = pending_ping {
                let pong_at = self.inner.pong_at.lock().ok().and_then(|guard| *guard);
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
                    break 'writer Err(WireError("camera stopped responding".into()));
                }
            }
            if self.phase() == CameraPhase::SessionUp {
                let since = session_up_since.get_or_insert_with(Instant::now);
                if since.elapsed() > Duration::from_secs(15) {
                    break 'writer Err(WireError(
                        "The phone accepted the session but never started the stream. Restart Live Camera on the phone, then try again.".into(),
                    ));
                }
            } else {
                session_up_since = None;
            }
            std::thread::sleep(Duration::from_millis(50));
        };

        // Unconditional teardown: kill the socket so the reader and the phone
        // both see the end immediately, then join the reader.
        let _ = write_half.shutdown(std::net::Shutdown::Both);
        let _ = reader_thread.join();
        outcome
    }
}

/// Shuts the socket down when dropped. The reader thread exits through many
/// paths; every one of them must end the writer's wait.
struct ShutdownOnDrop(TcpStream);
impl Drop for ShutdownOnDrop {
    fn drop(&mut self) {
        let _ = self.0.shutdown(std::net::Shutdown::Both);
    }
}

fn send_line(stream: &mut TcpStream, value: &serde_json::Value) -> Result<(), WireError> {
    let bytes = encode_json(value)?;
    stream
        .write_all(&bytes)
        .map_err(|e| WireError(e.to_string()))?;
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

/// Packed-I420 (Y, U, V planes without stride padding) -> RGB8, BT.601
/// full-range with the same coefficients openh264's own float converter
/// uses, so colors match the previous in-place conversion.
fn i420_to_rgb(w: usize, h: usize, yuv: &[u8], target: &mut [u8]) {
    let (uw, uh) = (w / 2, h / 2);
    let y_plane = &yuv[..w * h];
    let u_plane = &yuv[w * h..w * h + uw * uh];
    let v_plane = &yuv[w * h + uw * uh..];
    for row in 0..h {
        for col in 0..w {
            let y = y_plane[row * w + col] as f32;
            let u = u_plane[(row / 2) * uw + (col / 2)] as f32 - 128.0;
            let v = v_plane[(row / 2) * uw + (col / 2)] as f32 - 128.0;
            let i = (row * w + col) * 3;
            target[i] = (y + 1.402 * v).clamp(0.0, 255.0) as u8;
            target[i + 1] = (y - 0.344136 * u - 0.714136 * v).clamp(0.0, 255.0) as u8;
            target[i + 2] = (y + 1.772 * u).clamp(0.0, 255.0) as u8;
        }
    }
}

struct SessionReader {
    client: LiveCameraClient,
    stop_flag: Arc<AtomicBool>,
}

impl SessionReader {
    fn run(&self, stream: TcpStream, writer_wake_half: TcpStream) {
        // When this reader ends the writer must learn about it at once:
        // shutting the write half down makes its next send fail instead of
        // waiting out the full ping timeout on a dead session.
        let _wake_guard = ShutdownOnDrop(writer_wake_half);
        // The YUV->RGB conversion runs off the read path: the reader copies
        // the decoder's planes (cheap) and this worker does the expensive
        // color conversion, so a slow conversion never backs up the socket.
        let (conv_tx, conv_rx) = std::sync::mpsc::sync_channel::<(usize, usize, Vec<u8>)>(3);
        let publish_client = self.client.clone();
        let converter = std::thread::Builder::new()
            .name("airslice-camera-convert".into())
            .spawn(move || {
                while let Ok(item) = conv_rx.recv() {
                    // Drain to the newest frame; stale ones are never shown.
                    let mut newest = item;
                    while let Ok(next) = conv_rx.try_recv() {
                        newest = next;
                    }
                    let (w, h, packed) = newest;
                    if packed.len() != (3 * w * h) / 2 {
                        continue;
                    }
                    let mut rgb = vec![0u8; w * h * 3];
                    i420_to_rgb(w, h, &packed, &mut rgb);
                    let frame = Arc::new(DecodedFrame {
                        width: w,
                        height: h,
                        rgb,
                    });
                    if let Ok(mut guard) = publish_client.inner.latest_frame.lock() {
                        *guard = Some(frame);
                    }
                    publish_client.egui_ctx.request_repaint();
                }
            })
            .ok();
        // Every exit path (EOF, error, stop) must finalize an in-progress
        // recording so the file is playable instead of truncated.
        // conv_tx drops when run_session returns; the converter drains what
        // remains, then exits.
        let outcome = self.run_session(stream, conv_tx);
        if let Some(handle) = converter {
            let _ = handle.join();
        }
        self.client.finish_recording();
        outcome
    }

    fn run_session(
        &self,
        stream: TcpStream,
        conv_tx: std::sync::mpsc::SyncSender<(usize, usize, Vec<u8>)>,
    ) {
        let _ = stream.set_read_timeout(Some(Duration::from_millis(200)));
        let mut reader = FrameReader::new(stream);
        let mut decoder = match Decoder::new() {
            Ok(d) => d,
            Err(e) => {
                self.client.set_phase(CameraPhase::Failed(format!(
                    "H.264 decoder init failed: {e}"
                )));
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
                    if e.0.contains("timed out")
                        && last_frame_at.elapsed() < Duration::from_millis(SESSION_TIMEOUT_MS)
                    {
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
                            if let Some(mirror) =
                                message.get("mirrorPreview").and_then(|m| m.as_bool())
                            {
                                self.client.set_mirror_state(mirror);
                            }
                            if let Some(on) = message.get("torch").and_then(|t| t.as_bool()) {
                                self.client.set_torch_state(on);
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
                            if let Some(rotation) = message.get("rotation").and_then(|r| r.as_u64())
                            {
                                self.client
                                    .inner
                                    .rotation
                                    .store(rotation, Ordering::Relaxed);
                            }
                            if let Some(mirror) =
                                message.get("mirrorPreview").and_then(|m| m.as_bool())
                            {
                                self.client.set_mirror_state(mirror);
                            }
                            if let Some(on) = message.get("torch").and_then(|t| t.as_bool()) {
                                self.client.set_torch_state(on);
                            }
                            config.clear();
                            // The phone rebinds its encoder for a camera or
                            // profile switch, producing a fresh SPS/PPS and a
                            // possibly different resolution; decoding that
                            // into the old decoder context produces smeared
                            // frames, so start from a clean decoder.
                            match Decoder::new() {
                                Ok(d) => decoder = d,
                                Err(e) => {
                                    self.client.set_last_error(&format!(
                                        "H.264 decoder reinit failed: {e}"
                                    ));
                                }
                            }
                            self.client.set_phase(CameraPhase::Streaming);
                        }
                        "mirror" => {
                            // The phone broadcasts mirror changes made on
                            // either side; both ends share one state.
                            if let Some(mirror) = message.get("mirror").and_then(|m| m.as_bool()) {
                                self.client.set_mirror_state(mirror);
                            }
                        }
                        "torch" => {
                            if let Some(on) = message.get("on").and_then(|t| t.as_bool()) {
                                self.client.set_torch_state(on);
                            }
                        }
                        "rotation" => {
                            if let Some(rotation) = message.get("rotation").and_then(|r| r.as_u64())
                            {
                                self.client
                                    .inner
                                    .rotation
                                    .store(rotation, Ordering::Relaxed);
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
                            self.client.set_last_error(&text);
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
                        self.roll_recording_on_new_config(&config);
                        continue;
                    }
                    // Feed config + frame to the decoder; a decoder without a
                    // keyframe first produces nothing (normal startup).
                    // Encoders that repeat SPS in-band (some MediaCodec
                    // devices) must not get the config prepended twice.
                    let sample_has_params = crate::camera_recorder::annexb_nalus(&sample.data)
                        .first()
                        .map(|nal| matches!(nal.first().map(|b| b & 0x1F), Some(7) | Some(8)))
                        .unwrap_or(false);
                    let mut packet = if sample_has_params {
                        Vec::new()
                    } else {
                        config.clone()
                    };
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
                            window.record_frame();
                            self.feed_recorder(&config, &sample, w, h);
                            // Copy the decoder's planes out (cheap memcpys)
                            // and hand the color conversion to the worker.
                            let slices = yuv.split::<1>()[0];
                            let (sy, su, sv) = slices.strides();
                            let (y_plane, u_plane, v_plane) = (slices.y(), slices.u(), slices.v());
                            let (uw, uh) = (w / 2, h / 2);
                            let mut packed = Vec::with_capacity((3 * w * h) / 2);
                            for row in 0..h {
                                let start = row * sy;
                                packed.extend_from_slice(&y_plane[start..start + w]);
                            }
                            for row in 0..uh {
                                let start = row * su;
                                packed.extend_from_slice(&u_plane[start..start + uw]);
                            }
                            for row in 0..uh {
                                let start = row * sv;
                                packed.extend_from_slice(&v_plane[start..start + uw]);
                            }
                            let _ = conv_tx.try_send((w, h, packed));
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

    /// The phone re-encoded with a different SPS (camera or profile switch):
    /// an MP4 video track cannot change resolution mid-file, so finish the
    /// current recording; a new file opens on the first decoded frame of the
    /// new stream if the user is still recording.
    fn roll_recording_on_new_config(&self, config: &[u8]) {
        if !self.client.inner.record_request.load(Ordering::SeqCst) {
            return;
        }
        let (sps_opt, _pps) = extract_sps_pps(config);
        let Some(sps) = sps_opt else {
            return;
        };
        let mut guard = match self.client.inner.recorder.lock() {
            Ok(g) => g,
            Err(_) => return,
        };
        let rollover = guard.as_ref().map(|rec| rec.sps() != sps).unwrap_or(false);
        if rollover {
            if let Some(mut stale) = guard.take() {
                drop(guard);
                match stale.finish() {
                    Ok(path) => {
                        if let Ok(mut slot) = self.client.inner.last_recording.lock() {
                            *slot = Some(path.display().to_string());
                        }
                        self.client
                            .inner
                            .recording_done
                            .fetch_add(1, Ordering::SeqCst);
                        self.client.egui_ctx.request_repaint();
                    }
                    Err(err) => self
                        .client
                        .set_last_error(&format!("Recording failed: {err}")),
                }
            }
        }
    }

    /// Opens the MP4 writer on the first decoded frame (codec config plus
    /// dimensions are both known by then) and feeds the current sample.
    fn feed_recorder(&self, config: &[u8], sample: &H264Sample, w: usize, h: usize) {
        if !self.client.inner.record_request.load(Ordering::SeqCst) {
            return;
        }
        // Open the file lazily: SPS/PPS and the real dimensions are only
        // complete once the first frame decoded.
        let needs_open = self
            .client
            .inner
            .recorder
            .lock()
            .map(|g| g.is_none())
            .unwrap_or(false);
        if needs_open {
            let (Some(sps), Some(pps)) = extract_sps_pps(config) else {
                return; // Config not seen yet; the next frame retries.
            };
            let rotation = self.client.rotation();
            match CameraRecorder::create(
                &LiveCameraClient::record_dir(),
                &sps,
                &pps,
                w as u16,
                h as u16,
                rotation,
            ) {
                Ok(recorder) => {
                    if let Ok(mut guard) = self.client.inner.recorder.lock() {
                        *guard = Some(recorder);
                    }
                }
                Err(err) => {
                    self.client
                        .inner
                        .record_request
                        .store(false, Ordering::SeqCst);
                    self.client
                        .set_last_error(&format!("Recording failed: {err}"));
                    return;
                }
            }
        }
        let (avcc, is_sync) = annexb_to_avcc(&sample.data);
        let push_result = self
            .client
            .inner
            .recorder
            .lock()
            .ok()
            .and_then(|mut guard| {
                guard
                    .as_mut()
                    .map(|rec| rec.push(sample.pts_us, avcc, is_sync))
            });
        if let Some(Err(err)) = push_result {
            self.client
                .inner
                .record_request
                .store(false, Ordering::SeqCst);
            self.client.finish_recording();
            self.client
                .set_last_error(&format!("Recording stopped: {err}"));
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
        Self {
            frames: 0,
            bytes: 0,
            started: None,
            last_report: Instant::now(),
        }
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

fn fetch_camera_info(
    base_url: &str,
    cookie: Option<&str>,
) -> Result<CameraInfoResponse, WireError> {
    let url = format!("{base_url}/api/camera/info");
    let mut request = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(6))
        // Overall request timeout: the connect timeout alone would let a
        // stalled phone response wedge the viewer on "Connecting…" forever.
        .timeout(Duration::from_secs(12))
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

fn fetch_camera_grant(
    base_url: &str,
    cookie: Option<&str>,
) -> Result<CameraGrantResponse, WireError> {
    let url = format!("{base_url}/api/camera/grant");
    let mut request = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(6))
        .timeout(Duration::from_secs(12))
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
        ureq::Error::Status(code, _) if *code == 401 => {
            "Authentication failed — re-pair with the phone first.".to_string()
        }
        ureq::Error::Status(code, _) => format!("phone returned HTTP {code}"),
        _ => "connection problem reaching the phone".to_string(),
    }
}

fn host_of(base_url: &str) -> String {
    let no_scheme = base_url
        .strip_prefix("http://")
        .or_else(|| base_url.strip_prefix("https://"))
        .unwrap_or(base_url);
    no_scheme.split('/').next().unwrap_or(no_scheme).to_string()
}

/// Strips the HTTP port from an authority so the camera port can be
/// appended: the desktop always talks to the phone at `host:http-port`, and
/// the camera TCP server listens on its own port — appending it to an
/// authority that still carries `:8080` produces `host:8080:8090`, which is
/// not an address (this exact bug made every camera session fail before the
/// handshake ever ran).
fn host_without_port(authority: &str) -> String {
    // Bracketed IPv6: keep the brackets for SocketAddr parsing.
    if let Some(rest) = authority.strip_prefix('[') {
        if let Some(end) = rest.find(']') {
            return format!("[{}]", &rest[..end]);
        }
    }
    match authority.rsplit_once(':') {
        Some((host, port)) if port.chars().all(|c| c.is_ascii_digit()) => host.to_string(),
        _ => authority.to_string(),
    }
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
                    let label = q
                        .get("label")
                        .and_then(|l| l.as_str())
                        .unwrap_or("")
                        .to_string();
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
            .map(|arr| {
                arr.iter()
                    .filter_map(|c| c.as_str().map(String::from))
                    .collect()
            })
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
        torch_available: message
            .get("torchAvailable")
            .and_then(|t| t.as_bool())
            .unwrap_or(false),
    }
}

// ---------------------------------------------------------------------------
// Tests
// ---------------------------------------------------------------------------

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::TcpListener;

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
        let sample = H264Sample {
            kind: H264_KEYFRAME,
            pts_us: 987_654_321,
            data: vec![0, 0, 0, 1, 5],
        };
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

    /// The camera connect must strip the HTTP port before appending the
    /// camera port: `192.168.1.5:8080` + `:8090` is not an address, and this
    /// exact slip made every camera session die before the handshake.
    #[test]
    fn host_port_stripping() {
        assert_eq!(host_without_port("192.168.1.5:8080"), "192.168.1.5");
        assert_eq!(host_without_port("192.168.1.5"), "192.168.1.5");
        assert_eq!(host_without_port("10.0.0.2:9000"), "10.0.0.2");
        assert_eq!(host_without_port("[::1]:8080"), "[::1]");
        // Non-numeric tails are not ports; leave them alone.
        assert_eq!(host_without_port("phone.local"), "phone.local");
        // The resulting address must actually parse (IPv4 + IPv6).
        assert!("192.168.1.5:8090".parse::<SocketAddr>().is_ok());
        assert!("[::1]:8090".parse::<SocketAddr>().is_ok());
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
        info_tx.send(CameraInfoResponse { active: true }).unwrap();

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
            writer
                .write_all(&encode_json(&stream_start).unwrap())
                .unwrap();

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
                let yuv =
                    YUVBuffer::from_rgb8_source(openh264::formats::RgbSliceU8::new(&rgb, (w, h)));
                let encoded = encoder.encode(&yuv).unwrap();
                let mut bitstream = Vec::new();
                encoded.write_vec(&mut bitstream);
                let kind = if frame_index % 5 == 0 {
                    H264_KEYFRAME
                } else {
                    H264_DELTA
                };
                // The client may already be gone under parallel test load; a
                // failed write just ends the stream instead of poisoning the
                // whole suite.
                let _ = writer.write_all(
                    &encode_h264(&H264Sample {
                        kind,
                        pts_us: frame_index * 33_333,
                        data: bitstream,
                    })
                    .unwrap(),
                );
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
        let write_clone = stream.try_clone().unwrap();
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
        let reader_thread = std::thread::spawn(move || reader.run(read_half, write_clone));
        // Relay control commands to the phone exactly like the real writer
        // loop does (the reader auto-sends "start" once the welcome arrives).
        let relay = std::thread::spawn(move || {
            while let Ok(command) = command_rx.recv() {
                if send_line(&mut write_half, &command).is_err() {
                    break;
                }
            }
        });
        // The reader auto-sends start on welcome; feed it some time. The
        // generous deadline absorbs slow CI machines running tests in
        // parallel — a genuinely broken stream still fails here.
        let deadline = Instant::now() + Duration::from_secs(30);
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
        // Saturated primary frame: verify the YUV->RGB path produced a clean
        // color (the stream cycles red/green/blue; which frame is newest
        // depends on decoder warm-up timing, so assert chroma correctness
        // rather than a specific frame index).
        let first_px = &frame.rgb[0..3];
        let [r, g, b] = [first_px[0], first_px[1], first_px[2]];
        let dominant = r.max(g).max(b);
        assert!(
            dominant > 180,
            "expected a saturated primary pixel, got {first_px:?}"
        );
        let non_dominant = dominant - (dominant - r.min(g).min(b));
        assert!(
            r.min(g).min(b) < 90,
            "expected a pure primary, got {first_px:?}"
        );
        let _ = non_dominant;

        client.stop();
        phone.join().unwrap();
        reader_thread.join().unwrap();
        // The relay only exits when every command sender is gone.
        drop(command_tx);
        relay.join().unwrap();
        assert_eq!(client.phase(), CameraPhase::Stopped);
    }

    // -----------------------------------------------------------------
    // Full-loop tests against a fake phone that mirrors the real
    // contract: authenticated HTTP grant endpoint, TCP session handshake,
    // real H.264 video. Unlike the loopback test above these exercise the
    // production session_loop, including fetch_camera_info/grant.
    // -----------------------------------------------------------------

    /// In-process fake phone: HTTP /api/camera/info + /api/camera/grant plus
    /// the TCP wire session (hello -> welcome -> start -> stream), faithful
    /// to LiveCameraSession/LiveCameraManager/LocalServerEngine.
    struct FakePhone {
        base_url: String,
        issued: Arc<std::sync::Mutex<Vec<String>>>,
        /// One-shot hello rejection: the next handshake gets this error.
        reject_next: Arc<std::sync::Mutex<Option<String>>>,
        /// One-shot silent rejection: close the next connection at once.
        close_next: Arc<AtomicBool>,
        /// Last mirror state broadcast by "set-mirror"/its echo.
        mirror_state: Arc<std::sync::Mutex<Option<bool>>>,
        /// Last camera the session switched to via "switch-camera".
        camera_state: Arc<std::sync::Mutex<String>>,
        /// Simulates the phone's own Flip button: a pending mirror value to
        /// broadcast (the phone pushes its state, the desktop follows).
        phone_flip: Arc<std::sync::Mutex<Option<bool>>>,
    }

    impl FakePhone {
        fn flip_from_phone(&self, mirror: bool) {
            *self.phone_flip.lock().unwrap() = Some(mirror);
        }
    }

    impl FakePhone {
        fn start() -> Self {
            let http = TcpListener::bind("127.0.0.1:0").unwrap();
            let cam = TcpListener::bind("127.0.0.1:0").unwrap();
            let base_url = format!("http://127.0.0.1:{}", http.local_addr().unwrap().port());
            let cam_port = cam.local_addr().unwrap().port();
            let issued: Arc<std::sync::Mutex<Vec<String>>> = Arc::default();
            let reject_next: Arc<std::sync::Mutex<Option<String>>> = Arc::default();
            let close_next = Arc::new(AtomicBool::new(false));
            let mirror_state: Arc<std::sync::Mutex<Option<bool>>> = Arc::default();
            let camera_state = Arc::new(std::sync::Mutex::new("front".to_string()));
            let phone_flip: Arc<std::sync::Mutex<Option<bool>>> = Arc::default();

            // HTTP endpoint thread.
            let issued_http = Arc::clone(&issued);
            std::thread::spawn(move || {
                for stream in http.incoming() {
                    let Ok(mut stream) = stream else { continue };
                    let mut head = Vec::new();
                    let mut byte = [0u8; 1];
                    while head.ends_with(b"\r\n\r\n") == false {
                        match stream.read(&mut byte) {
                            Ok(1) => head.push(byte[0]),
                            _ => break,
                        }
                    }
                    let head = String::from_utf8_lossy(&head).to_string();
                    let first = head.lines().next().unwrap_or_default().to_string();
                    let (status, body) = if first.starts_with("GET /api/camera/info") {
                        (200, "{\"active\": true}".to_string())
                    } else if first.starts_with("POST /api/camera/grant") {
                        let token = format!(
                            "tok-{}-{}",
                            std::process::id(),
                            issued_http.lock().unwrap().len()
                        );
                        issued_http.lock().unwrap().push(token.clone());
                        let body = serde_json::json!({
                            "success": true, "token": token,
                            "port": cam_port, "expiresMs": 15_000
                        })
                        .to_string();
                        (200, body)
                    } else {
                        (404, "{\"error\":\"not found\"}".to_string())
                    };
                    let response = format!(
                        "HTTP/1.1 {status} OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{body}",
                        body.len()
                    );
                    let _ = stream.write_all(response.as_bytes());
                    let _ = stream.flush();
                    let _ = stream.shutdown(std::net::Shutdown::Both);
                }
            });

            // Camera TCP accept loop: each connection gets a session thread.
            let issued_cam = Arc::clone(&issued);
            let reject_cam = Arc::clone(&reject_next);
            let close_cam = Arc::clone(&close_next);
            let mirror_cam = Arc::clone(&mirror_state);
            let camera_cam = Arc::clone(&camera_state);
            let flip_cam = Arc::clone(&phone_flip);
            std::thread::spawn(move || {
                for stream in cam.incoming() {
                    let Ok(stream) = stream else { continue };
                    let issued = Arc::clone(&issued_cam);
                    let reject_next = Arc::clone(&reject_cam);
                    let close_next = Arc::clone(&close_cam);
                    let mirror_state = Arc::clone(&mirror_cam);
                    let camera_state = Arc::clone(&camera_cam);
                    let phone_flip = Arc::clone(&flip_cam);
                    std::thread::spawn(move || {
                        let Ok(write_half) = stream.try_clone() else {
                            return;
                        };
                        let mut writer = write_half;
                        let _ = stream.set_read_timeout(Some(Duration::from_millis(20)));
                        let mut reader = FrameReader::new(stream);
                        // Silent rejection (connection-cap behavior): close
                        // with no error frame, exactly like the phone does.
                        if close_next.swap(false, Ordering::SeqCst) {
                            let _ = writer.shutdown(std::net::Shutdown::Both);
                            return;
                        }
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
                        if hello["type"] != "hello" {
                            return;
                        }
                        // Redeem the grant like LiveCameraGrantManager.
                        let token = hello["token"].as_str().unwrap_or_default().to_string();
                        let redeemed = {
                            let mut grants = issued.lock().unwrap();
                            grants
                                .iter()
                                .position(|t| *t == token)
                                .map(|i| grants.remove(i))
                                .is_some()
                        };
                        if !redeemed {
                            let _ = writer.write_all(
                                &encode_json(&serde_json::json!({
                                    "type": "error", "error": "Invalid or expired camera grant"
                                }))
                                .unwrap(),
                            );
                            let _ = writer.shutdown(std::net::Shutdown::Both);
                            return;
                        }
                        // One-shot preemption-window rejection.
                        if let Some(message) = reject_next.lock().unwrap().take() {
                            let _ = writer.write_all(
                                &encode_json(&serde_json::json!({
                                    "type": "error", "error": message
                                }))
                                .unwrap(),
                            );
                            let _ = writer.shutdown(std::net::Shutdown::Both);
                            return;
                        }
                        let welcome = serde_json::json!({
                            "type": "welcome", "device": "Test Phone",
                            "cameras": ["front", "back"], "camera": "front",
                            "profile": "720p30", "quality": "balanced",
                            "mirrorPreview": true,
                            "profiles": [
                                {"id": "720p30", "label": "720p", "width": 160, "height": 120, "fps": 30}
                            ],
                            "qualities": []
                        });
                        if writer.write_all(&encode_json(&welcome).unwrap()).is_err() {
                            return;
                        }
                        // Stream on start at a steady cadence, like the real
                        // encoder thread; answer pings until the socket dies.
                        let mut streaming = false;
                        let mut frame_index = 0u64;
                        let mut config_sent = false;
                        let mut encoder = match openh264::encoder::Encoder::new() {
                            Ok(e) => e,
                            Err(_) => return,
                        };
                        loop {
                            match reader.read_frame() {
                                Ok((frame_type, payload)) => {
                                    if frame_type == FRAME_JSON {
                                        let message: serde_json::Value =
                                            match serde_json::from_slice(&payload) {
                                                Ok(v) => v,
                                                Err(_) => continue,
                                            };
                                        match message["type"].as_str().unwrap_or("") {
                                            "start" => {
                                                let _ = writer.write_all(
                                                    &encode_json(&serde_json::json!({
                                                        "type": "stream-start",
                                                        "camera": message["camera"], "width": 160,
                                                        "height": 120, "fps": 30,
                                                        "rotation": 0, "bitrate": 500_000,
                                                        "mirrorPreview": true
                                                    }))
                                                    .unwrap(),
                                                );
                                                streaming = true;
                                            }
                                            // Faithful to LiveCameraManager: a
                                            // camera switch rebinds the encoder
                                            // (fresh stream-start) and keeps
                                            // streaming.
                                            "switch-camera" => {
                                                let target =
                                                    message["camera"].as_str().unwrap_or("back");
                                                *camera_state.lock().unwrap() = target.to_string();
                                                let _ = writer.write_all(&encode_json(
                                                    &serde_json::json!({
                                                        "type": "stream-start",
                                                        "camera": target, "width": 160,
                                                        "height": 120, "fps": 30,
                                                        "rotation": 0, "bitrate": 500_000,
                                                        "mirrorPreview": mirror_state.lock().unwrap().unwrap_or(true)
                                                    }),
                                                ).unwrap());
                                            }
                                            // Faithful to setMirrorPreview: store
                                            // and broadcast the shared state.
                                            "set-mirror" => {
                                                let mirror =
                                                    message["mirror"].as_bool().unwrap_or(true);
                                                *mirror_state.lock().unwrap() = Some(mirror);
                                                let _ = writer.write_all(
                                                    &encode_json(&serde_json::json!({
                                                        "type": "mirror", "mirror": mirror
                                                    }))
                                                    .unwrap(),
                                                );
                                            }
                                            "ping" => {
                                                let _ = writer.write_all(
                                                    &encode_json(
                                                        &serde_json::json!({"type": "pong"}),
                                                    )
                                                    .unwrap(),
                                                );
                                            }
                                            "stop" => return,
                                            _ => {}
                                        }
                                    }
                                }
                                Err(_) => {
                                    if streaming {
                                        // Read-slice timeout: keep encoding.
                                    } else {
                                        std::thread::sleep(Duration::from_millis(10));
                                    }
                                }
                            }
                            // A pending phone-side flip (the phone's own
                            // Flip button) is broadcast to the desktop.
                            if let Some(mirror) = phone_flip.lock().unwrap().take() {
                                let _ = writer.write_all(
                                    &encode_json(
                                        &serde_json::json!({"type": "mirror", "mirror": mirror}),
                                    )
                                    .unwrap(),
                                );
                            }
                            if streaming && frame_index < 400 {
                                if let Some(sample) = encode_test_frame(&mut encoder, frame_index) {
                                    // The phone sends SPS/PPS as a separate
                                    // kind-0 frame before the first keyframe.
                                    if !config_sent {
                                        let (sps_opt, pps_opt) = extract_sps_pps(&sample.data);
                                        if let (Some(sps), Some(pps)) = (sps_opt, pps_opt) {
                                            let mut cfg = vec![0, 0, 0, 1];
                                            cfg.extend_from_slice(&sps);
                                            cfg.extend_from_slice(&[0, 0, 0, 1]);
                                            cfg.extend_from_slice(&pps);
                                            let _ = writer.write_all(
                                                &encode_h264(&H264Sample {
                                                    kind: H264_CONFIG,
                                                    pts_us: sample.pts_us,
                                                    data: cfg,
                                                })
                                                .unwrap(),
                                            );
                                            config_sent = true;
                                        }
                                    }
                                    let _ = writer.write_all(&encode_h264(&sample).unwrap());
                                }
                                frame_index += 1;
                                std::thread::sleep(Duration::from_millis(15));
                            }
                        }
                    });
                }
            });

            Self {
                base_url,
                issued,
                reject_next,
                close_next,
                mirror_state,
                camera_state,
                phone_flip,
            }
        }
    }

    fn encode_test_frame(
        encoder: &mut openh264::encoder::Encoder,
        index: u64,
    ) -> Option<H264Sample> {
        use openh264::formats::{RgbSliceU8, YUVBuffer};
        let (w, h) = (160usize, 120usize);
        let color = [(255u8, 0, 0), (0, 255, 0), (0, 0, 255)][(index % 3) as usize];
        let mut rgb = vec![0u8; w * h * 3];
        for px in rgb.chunks_exact_mut(3) {
            px[0] = color.0;
            px[1] = color.1;
            px[2] = color.2;
        }
        let yuv = YUVBuffer::from_rgb8_source(RgbSliceU8::new(&rgb, (w, h)));
        let encoded = encoder.encode(&yuv).ok()?;
        let mut bitstream = Vec::new();
        encoded.write_vec(&mut bitstream);
        let kind = if index % 5 == 0 {
            H264_KEYFRAME
        } else {
            H264_DELTA
        };
        Some(H264Sample {
            kind,
            pts_us: index * 33_333,
            data: bitstream,
        })
    }

    fn wait_for_streaming(client: &LiveCameraClient, seconds: u64) -> CameraStats {
        let deadline = Instant::now() + Duration::from_secs(seconds);
        loop {
            let stats = client.stats();
            if stats.frames_decoded >= 5 {
                assert_eq!(client.phase(), CameraPhase::Streaming);
                return stats;
            }
            if Instant::now() > deadline {
                panic!(
                    "no stream after {seconds}s: phase {:?}, last_error {:?}",
                    client.phase(),
                    client.last_error()
                );
            }
            std::thread::sleep(Duration::from_millis(50));
        }
    }

    /// Decoder isolation against a committed known-good stream: the fixture
    /// is three solid-color frames (red, green, blue) generated once on
    /// Linux and checked in. Decoding it must return those exact colors on
    /// every platform — an MSVC build whose decoder produces black frames
    /// fails here with no encoder in the loop, which separates a decoder
    /// fault from a fake-phone encoder fault.
    #[test]
    fn decodes_known_good_fixture_with_exact_colors() {
        // The fixture is length-prefixed access units (u32 LE per frame).
        let bytes = include_bytes!("../fixtures/rgb_frames_160x120.h264");
        let mut frames: Vec<&[u8]> = Vec::new();
        let mut cursor = 0usize;
        while cursor + 4 <= bytes.len() {
            let len = u32::from_le_bytes(bytes[cursor..cursor + 4].try_into().unwrap()) as usize;
            let start = cursor + 4;
            let end = start + len;
            assert!(end <= bytes.len(), "fixture framing must be intact");
            frames.push(&bytes[start..end]);
            cursor = end;
        }
        assert_eq!(frames.len(), 3, "fixture must carry three frames");

        let mut decoder = Decoder::new().expect("decoder");
        // YUV rounding costs a few LSBs; the hue must stay exact.
        let expected: [(u8, [usize; 3]); 3] =
            [(b'R', [0, 1, 2]), (b'G', [1, 0, 2]), (b'B', [2, 0, 1])];
        for (index, frame) in frames.iter().enumerate() {
            let yuv = decoder
                .decode(frame)
                .unwrap_or_else(|e| panic!("decode frame {index} failed: {e}"));
            let yuv = yuv.expect("every fixture frame must decode to a picture");
            let (half_w, half_h) = yuv.dimensions_uv();
            let (w, h) = (half_w * 2, half_h * 2);
            assert_eq!((w, h), (160, 120), "fixture frame size");
            let mut rgb = vec![0u8; w * h * 3];
            yuv.write_rgb8(&mut rgb);
            let got = [rgb[0], rgb[1], rgb[2]];
            let (hue, channels) = expected[index];
            assert!(
                got[channels[0]] > 180,
                "frame {index} must be {hue}-dominant, got {got:?}"
            );
            assert!(
                got[channels[1]] < 90 && got[channels[2]] < 90,
                "frame {index} must be a clean {hue}, got {got:?}"
            );
        }
    }

    /// The production session loop must carry the whole flow: HTTP info,
    /// HTTP grant, TCP handshake, welcome parsing, start command and video.
    #[test]
    fn full_session_loop_via_http_grant_and_tcp() {
        let phone = FakePhone::start();
        let client = LiveCameraClient::start(&phone.base_url, None, egui::Context::default());
        let stats = wait_for_streaming(&client, 20);
        // The stats window reports every 500ms; give it one window.
        let deadline = Instant::now() + Duration::from_secs(5);
        let mut fps = stats.decoded_fps;
        while fps <= 0.0 && Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(50));
            fps = client.stats().decoded_fps;
        }
        assert!(fps > 0.0, "decoded fps stat never reported");
        let caps = client.capabilities();
        assert_eq!(caps.device_name, "Test Phone");
        assert_eq!(caps.current_camera, "front");
        assert_eq!(caps.profiles.len(), 1);
        assert_eq!(client.latest_frame().unwrap().width, 160);
        client.stop();
    }

    /// The `--fake-phone --fake-camera` CI screenshot path must decode the
    /// colored pattern, not black frames: this pins the evidence pipeline that
    /// the visual workflow relies on.
    #[test]
    fn fake_phone_camera_stream_decodes_colored_pixels() {
        let phone = crate::fake_phone::FakePhone::start("1234".to_string());
        let client =
            LiveCameraClient::start(&phone.base_url, Some("1234"), egui::Context::default());
        let deadline = Instant::now() + Duration::from_secs(20);
        loop {
            assert!(
                Instant::now() < deadline,
                "fake camera never reached Streaming (phase: {:?})",
                client.phase()
            );
            if matches!(client.phase(), CameraPhase::Streaming) {
                break;
            }
            std::thread::sleep(Duration::from_millis(50));
        }
        // Wait for a decoded frame, then require non-black content.
        let deadline = Instant::now() + Duration::from_secs(10);
        loop {
            let frame = client.latest_frame();
            if let Some(frame) = frame {
                assert!(
                    frame.width == 480 && frame.height == 270,
                    "unexpected frame size {}x{}",
                    frame.width,
                    frame.height
                );
                assert!(
                    frame.rgb[0..3] != [0, 0, 0],
                    "decoded fake-camera frame is black: {:?}",
                    &frame.rgb[0..3]
                );
                break;
            }
            assert!(
                Instant::now() < deadline,
                "no frame decoded (stats: {:?})",
                client.stats()
            );
            std::thread::sleep(Duration::from_millis(100));
        }
        client.stop();
    }

    /// The phone can legitimately reject a reconnecting desktop with
    /// "already streaming" during its 3s stall-preemption window. The
    /// desktop must keep retrying and recover, not declare permanent death.
    #[test]
    fn reconnect_recovers_after_already_streaming_rejection() {
        let phone = FakePhone::start();
        *phone.reject_next.lock().unwrap() =
            Some("Camera is already streaming to another device".to_string());
        let client = LiveCameraClient::start(&phone.base_url, None, egui::Context::default());
        wait_for_streaming(&client, 30);
        assert_ne!(client.phase(), CameraPhase::Failed(String::new()));
        client.stop();
    }

    /// When the phone silently closes the connection (connection-cap
    /// rejection), the desktop must notice quickly and retry — not sit out
    /// the full ping timeout on a dead socket.
    #[test]
    fn reconnect_recovers_after_silent_rejection() {
        let phone = FakePhone::start();
        phone.close_next.store(true, Ordering::SeqCst);
        let started = Instant::now();
        let client = LiveCameraClient::start(&phone.base_url, None, egui::Context::default());
        wait_for_streaming(&client, 30);
        // One full dead-session wait would cost SESSION_TIMEOUT_MS alone;
        // the writer wake must cut that short.
        assert!(
            started.elapsed() < Duration::from_millis(SESSION_TIMEOUT_MS),
            "recovery took {:?} — the writer did not wake on reader exit",
            started.elapsed()
        );
        client.stop();
    }

    /// Mirror must be one shared session state: the desktop's Mirror button
    /// sends "set-mirror", the phone stores and broadcasts it back, and
    /// flipping on the phone updates the desktop view as well.
    #[test]
    fn mirror_state_syncs_from_both_sides() {
        let phone = FakePhone::start();
        let client = LiveCameraClient::start(&phone.base_url, None, egui::Context::default());
        wait_for_streaming(&client, 20);
        assert!(
            client.mirror(),
            "welcome mirrorPreview=true must land as the initial state"
        );

        // Desktop side flip: command out, broadcast back, state applied.
        client.toggle_mirror();
        let deadline = Instant::now() + Duration::from_secs(10);
        while client.mirror() && Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(50));
        }
        assert!(
            !client.mirror(),
            "desktop mirror state must follow its own toggle"
        );
        let deadline = Instant::now() + Duration::from_secs(10);
        while phone.mirror_state.lock().unwrap().is_none() && Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(50));
        }
        assert_eq!(
            *phone.mirror_state.lock().unwrap(),
            Some(false),
            "the phone must store the shared mirror state"
        );

        // Phone side flip: the phone broadcasts its new state; the desktop
        // view must follow.
        phone.flip_from_phone(true);
        let deadline = Instant::now() + Duration::from_secs(10);
        while !client.mirror() && Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(50));
        }
        assert!(
            client.mirror(),
            "desktop mirror must follow the phone's broadcast"
        );
        client.stop();
    }

    /// The desktop camera-switch button rebinds the phone's encoder: the
    /// facing must update (stream-start), the decoder must reset and the
    /// video must keep flowing.
    #[test]
    fn camera_switch_updates_facing_and_keeps_streaming() {
        let phone = FakePhone::start();
        let client = LiveCameraClient::start(&phone.base_url, None, egui::Context::default());
        wait_for_streaming(&client, 20);
        let before = client.stats().frames_decoded;

        client.switch_camera();
        let deadline = Instant::now() + Duration::from_secs(10);
        while client.camera_facing() != "back" && Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(50));
        }
        assert_eq!(
            client.camera_facing(),
            "back",
            "stream-start must update the facing"
        );
        assert_eq!(*phone.camera_state.lock().unwrap(), "back");

        // The stream must continue after the rebind (frames keep arriving).
        let deadline = Instant::now() + Duration::from_secs(10);
        while client.stats().frames_decoded < before + 5 && Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(50));
        }
        assert!(
            client.stats().frames_decoded >= before + 5,
            "video must keep flowing after a camera switch"
        );
        assert_eq!(client.phase(), CameraPhase::Streaming);
        client.stop();
    }

    /// The record button must produce a finished, playable MP4 file with the
    /// session's samples, finalized when recording stops.
    #[test]
    fn recording_produces_a_playable_mp4() {
        let phone = FakePhone::start();
        let client = LiveCameraClient::start(&phone.base_url, None, egui::Context::default());
        wait_for_streaming(&client, 20);

        client.toggle_recording();
        assert!(client.recording_active());
        // Wait until the recorder has been fed 25 samples beyond the
        // pre-recording baseline (frames keep decoding the whole time).
        let baseline = client.stats().frames_decoded;
        let deadline = Instant::now() + Duration::from_secs(20);
        while client.stats().frames_decoded < baseline + 25 && Instant::now() < deadline {
            std::thread::sleep(Duration::from_millis(50));
        }
        assert!(
            client.stats().frames_decoded >= baseline + 25,
            "stream stalled during recording"
        );

        client.toggle_recording();
        assert!(!client.recording_active());
        let deadline = Instant::now() + Duration::from_secs(10);
        let path = loop {
            if let Some(path) = client.take_last_recording() {
                break path;
            }
            assert!(
                Instant::now() < deadline,
                "finished recording was never reported"
            );
            std::thread::sleep(Duration::from_millis(50));
        };
        assert!(
            std::path::Path::new(&path).exists(),
            "recording missing at {path}"
        );

        let file = std::fs::File::open(&path).unwrap();
        let reader = mp4::Mp4Reader::read_header(
            std::io::BufReader::new(file),
            std::fs::metadata(&path).unwrap().len() as u64,
        )
        .expect("the recording must parse as MP4");
        let track = reader.tracks().values().next().expect("video track");
        assert_eq!(track.track_type().ok(), Some(mp4::TrackType::Video));
        assert!(
            track.sample_count() >= 25,
            "every fed frame must be a stored sample"
        );
        assert!(matches!(track.media_type(), Ok(mp4::MediaType::H264)));
        client.stop();
    }
}

#[cfg(test)]
mod config_repro {
    use super::*;

    /// Reproduces the CI black-frame pattern locally: the viewer prepends the
    /// phone's codec-config (SPS/PPS) to every sample. Feeding the same
    /// SPS+PPS+IDR packet repeatedly must keep decoding the same picture.
    #[test]
    fn repeated_config_packets_stay_colorful() {
        let bytes = include_bytes!("../fixtures/rgb_frames_160x120.h264");
        let mut frames: Vec<&[u8]> = Vec::new();
        let mut cursor = 0usize;
        while cursor + 4 <= bytes.len() {
            let len = u32::from_le_bytes(bytes[cursor..cursor + 4].try_into().unwrap()) as usize;
            frames.push(&bytes[cursor + 4..cursor + 4 + len]);
            cursor += 4 + len;
        }
        assert_eq!(frames.len(), 3);

        // The desktop's config = the first frame's SPS+PPS NALs.
        let nals = crate::camera_recorder::annexb_nalus(frames[0]);
        let sps = nals
            .iter()
            .find(|n| n.first().map(|b| b & 0x1F) == Some(7))
            .unwrap();
        let pps = nals
            .iter()
            .find(|n| n.first().map(|b| b & 0x1F) == Some(8))
            .unwrap();
        let mut config = vec![0, 0, 0, 1];
        config.extend_from_slice(sps);
        config.extend_from_slice(&[0, 0, 0, 1]);
        config.extend_from_slice(pps);

        let mut decoder = Decoder::new().expect("decoder");
        for round in 0..5 {
            let mut packet = config.clone();
            packet.extend_from_slice(frames[0]);
            let yuv = decoder.decode(&packet).expect("decode").expect("picture");
            let (half_w, half_h) = yuv.dimensions_uv();
            let (w, h) = (half_w * 2, half_h * 2);
            let mut rgb = vec![0u8; w * h * 3];
            yuv.write_rgb8(&mut rgb);
            println!("round {round}: {}x{} px {:?}", w, h, &rgb[0..3]);
            assert!(
                rgb[0] > 180,
                "round {round} must stay red, got {:?}",
                &rgb[0..3]
            );
        }
    }
}

#[cfg(test)]
mod fixture_repro {
    use super::*;

    /// The committed fake-camera stream (solid-color frames, one per access
    /// unit) must decode to saturated primaries on every platform: CI
    /// screenshots show this exact bitstream, so a decoder fault shows up
    /// here first. Patterned (multi-slice) frames from the test encoder
    /// decode to black in the loopback and must never be committed.
    #[test]
    fn fake_camera_fixture_decodes_saturated_primaries() {
        let bytes = include_bytes!("../fixtures/fake_camera_480x270.h264");
        let mut decoder = Decoder::new().expect("decoder");
        let mut cursor = 0usize;
        let mut index = 0usize;
        let expected: [(u8, [usize; 3]); 3] =
            [(b'R', [0, 1, 2]), (b'G', [1, 0, 2]), (b'B', [2, 0, 1])];
        while cursor + 4 <= bytes.len() {
            let len = u32::from_le_bytes(bytes[cursor..cursor + 4].try_into().unwrap()) as usize;
            let frame = &bytes[cursor + 4..cursor + 4 + len];
            cursor += 4 + len;
            let yuv = decoder.decode(frame).expect("decode").expect("picture");
            let (half_w, half_h) = yuv.dimensions_uv();
            let (w, h) = (half_w * 2, half_h * 2);
            assert_eq!((w, h), (480, 270), "fixture frame size");
            let mut rgb = vec![0u8; w * h * 3];
            yuv.write_rgb8(&mut rgb);
            let got = [rgb[0], rgb[1], rgb[2]];
            let (hue, channels) = expected[(index / 5) % 3];
            assert!(
                got[channels[0]] > 180 && got[channels[1]] < 100 && got[channels[2]] < 100,
                "frame {index} must be a clean {hue}, got {got:?}"
            );
            index += 1;
        }
        assert!(index >= 30, "fixture must carry 30 frames, got {index}");
    }
}
