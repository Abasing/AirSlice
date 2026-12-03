// mpv playback control.
//
// The app spawns the bundled mpv.exe with its own borderless window (its built-in
// OSC gives full seek/volume controls) and talks to it over the JSON IPC named
// pipe so the egui UI can also pause, seek, change speed/volume and stop.
// mpv decodes with the machine's hardware when available and falls back to
// software, which is exactly what browsers refuse to do for HEVC/x265.

use serde_json::json;
// Windows-only IPC plumbing imports these; keep them intact on non-Windows
// dev hosts (cfg'd functions disappear there, so the linter sees no use).
#[cfg_attr(not(windows), allow(unused_imports))]
use std::io::{BufRead, BufReader, Write};
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
#[cfg_attr(not(windows), allow(unused_imports))]
use std::time::Duration;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{channel, Sender};
use std::sync::{Arc, Mutex};
use std::thread::JoinHandle;

#[derive(Clone, Debug, Default)]
pub struct MpvStatus {
    pub paused: bool,
    pub time_pos: f64,
    pub duration: f64,
    pub speed: f64,
    pub finished: bool,
}

pub struct MpvPlayer {
    child: Arc<Mutex<Option<Child>>>,
    status: Arc<Mutex<MpvStatus>>,
    command_tx: Option<Sender<String>>,
    stop_flag: Arc<AtomicBool>,
    #[allow(dead_code)]
    reader_handle: Option<JoinHandle<()>>,
    writer_handle: Option<JoinHandle<()>>,
}

impl MpvPlayer {
    pub fn status(&self) -> MpvStatus {
        self.status
            .lock()
            .map(|guard| guard.clone())
            .unwrap_or_default()
    }

    /// Spawns mpv for `stream_url` and wires up IPC (Windows named pipe).
    /// `start_sec` resumes a saved timestamp; `hwdec` enables D3D11VA/NVDEC.
    pub fn launch(
        mpv_exe: &Path,
        stream_url: &str,
        title: &str,
        start_sec: Option<f64>,
        hwdec: bool,
    ) -> Result<MpvPlayer, String> {
        let unique = format!(
            "airslice_mpv_{}_{}",
            std::process::id(),
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .map(|d| d.as_millis())
                .unwrap_or(0)
        );

        let mut command = Command::new(mpv_exe);
        command
            .arg(format!(
                "--input-ipc-server={}",
                ipc_server_address(&unique)
            ))
            .arg(format!("--title={title}"))
            .arg("--force-window=yes")
            .arg("--keep-open=no")
            .arg("--no-border")
            .arg("--volume=85")
            .arg("--loop=no");
        // Hardware decode is the whole point of the native client (HEVC/x265,
        // 10-bit); keep a clean software fallback when the user disables it.
        if hwdec {
            command.arg("--hwdec=auto-safe");
        } else {
            command.arg("--hwdec=no");
        }
        // Zero-bloat resume: jump straight to the saved timestamp.
        if let Some(start) = start_sec {
            if start > 1.0 {
                command.arg(format!("--start={:.1}", start));
            }
        }
        command
            .arg(stream_url)
            .stdout(Stdio::null())
            .stderr(Stdio::null());

        let child = command
            .spawn()
            .map_err(|e| format!("Could not start mpv ({e}). Make sure mpv.exe sits next to AirSlice.exe."))?;

        let stop_flag = Arc::new(AtomicBool::new(false));
        let status = Arc::new(Mutex::new(MpvStatus::default()));
        let child_handle = Arc::new(Mutex::new(Some(child)));
        let (tx, rx) = channel::<String>();

        #[cfg(windows)]
        let (writer_handle, reader_handle) = {
            let pipe_path = pipe_client_path(&unique);
            let status_thread = Arc::clone(&status);
            let stop_writer = Arc::clone(&stop_flag);
            let stop_reader = Arc::clone(&stop_flag);
            let pipe_path_writer = pipe_path.clone();

            let writer = std::thread::spawn(move || {
                run_ipc_writer(&pipe_path_writer, rx, stop_writer);
            });
            let reader = std::thread::spawn(move || {
                run_ipc_reader(&pipe_path, status_thread, stop_reader);
            });
            (Some(writer), Some(reader))
        };

        #[cfg(not(windows))]
        let (writer_handle, reader_handle) = {
            // Non-Windows v1: mpv's own OSC handles controls; no IPC wiring.
            drop(rx);
            let _ = &status;
            let _ = &child_handle;
            (None, None)
        };

        Ok(MpvPlayer {
            child: child_handle,
            status,
            command_tx: Some(tx),
            stop_flag,
            reader_handle,
            writer_handle,
        })
    }

    pub fn send_command(&self, command: serde_json::Value) {
        if let Some(tx) = &self.command_tx {
            let _ = tx.send(format!("{command}\n"));
        }
    }

    pub fn set_paused(&self, paused: bool) {
        self.send_command(json!({"command": ["set_property", "pause", paused]}));
    }

    pub fn toggle_pause(&self) {
        let paused = self.status().paused;
        self.set_paused(!paused);
    }

    pub fn seek_relative(&self, seconds: f64) {
        self.send_command(json!({"command": ["seek", seconds, "relative"]}));
    }

    pub fn set_speed(&self, speed: f64) {
        self.send_command(json!({"command": ["set_property", "speed", speed]}));
    }

    pub fn set_volume(&self, volume_percent: f64) {
        self.send_command(json!({"command": ["set_property", "volume", volume_percent]}));
    }

    pub fn stop(&mut self) {
        self.stop_flag.store(true, Ordering::SeqCst);
        self.send_command(json!({"command": ["quit"]}));
        if let Ok(mut guard) = self.child.lock() {
            if let Some(mut child) = guard.take() {
                let _ = child.kill();
                let _ = child.wait();
            }
        }
        self.command_tx = None;
    }

    pub fn is_running(&mut self) -> bool {
        if let Ok(mut guard) = self.child.lock() {
            if let Some(child) = guard.as_mut() {
                return matches!(child.try_wait(), Ok(None));
            }
        }
        false
    }
}

impl Drop for MpvPlayer {
    fn drop(&mut self) {
        self.stop();
    }
}

#[cfg(windows)]
fn ipc_server_address(unique: &str) -> String {
    format!(r"\\.\pipe\{unique}")
}

#[cfg(not(windows))]
fn ipc_server_address(unique: &str) -> String {
    format!("/tmp/{unique}.sock")
}

#[cfg(windows)]
fn pipe_client_path(unique: &str) -> String {
    format!(r"\\.\pipe\{unique}")
}

// The writer retries opening the pipe for a few seconds because mpv creates
// the IPC server asynchronously after the process starts.
#[cfg(windows)]
fn run_ipc_writer(pipe_path: &str, rx: std::sync::mpsc::Receiver<String>, stop: Arc<AtomicBool>) {
    let mut file = None;
    for _ in 0..40 {
        if stop.load(Ordering::SeqCst) {
            return;
        }
        match std::fs::OpenOptions::new()
            .read(true)
            .write(true)
            .open(pipe_path)
        {
            Ok(handle) => {
                file = Some(handle);
                break;
            }
            Err(_) => std::thread::sleep(Duration::from_millis(150)),
        }
    }
    let mut file = match file {
        Some(f) => f,
        None => return,
    };

    for command in [
        json!({"command": ["observe_property", 1, "time-pos"]}).to_string(),
        json!({"command": ["observe_property", 2, "duration"]}).to_string(),
        json!({"command": ["observe_property", 3, "pause"]}).to_string(),
        json!({"command": ["observe_property", 4, "speed"]}).to_string(),
    ] {
        let _ = writeln!(file, "{command}");
    }
    let _ = file.flush();

    loop {
        match rx.recv_timeout(Duration::from_secs(1)) {
            Ok(line) => {
                if stop.load(Ordering::SeqCst) {
                    return;
                }
                if writeln!(file, "{line}").is_err() {
                    return;
                }
                let _ = file.flush();
            }
            Err(std::sync::mpsc::RecvTimeoutError::Timeout) => {
                if stop.load(Ordering::SeqCst) {
                    return;
                }
                // Idle; keep the pipe open so later commands still arrive.
            }
            Err(std::sync::mpsc::RecvTimeoutError::Disconnected) => return,
        }
    }
}

#[cfg(windows)]
fn run_ipc_reader(pipe_path: &str, status: Arc<Mutex<MpvStatus>>, stop: Arc<AtomicBool>) {
    // Wait for the writer to win the pipe race; reader just needs read access.
    let mut file = None;
    for _ in 0..40 {
        if stop.load(Ordering::SeqCst) {
            return;
        }
        match std::fs::OpenOptions::new().read(true).open(pipe_path) {
            Ok(handle) => {
                file = Some(handle);
                break;
            }
            Err(_) => std::thread::sleep(Duration::from_millis(150)),
        }
    }
    let file = match file {
        Some(f) => f,
        None => return,
    };

    let reader = BufReader::new(file);
    for line in reader.lines() {
        if stop.load(Ordering::SeqCst) {
            return;
        }
        let line = match line {
            Ok(l) => l,
            Err(_) => return,
        };
        let value: serde_json::Value = match serde_json::from_str(&line) {
            Ok(v) => v,
            Err(_) => continue,
        };
        if value.get("event").and_then(|e| e.as_str()) == Some("property-change") {
            let id = value.get("id").and_then(|i| i.as_u64()).unwrap_or(0);
            let data = value.get("data");
            if let Ok(mut guard) = status.lock() {
                match id {
                    1 => {
                        guard.time_pos = data.and_then(|d| d.as_f64()).unwrap_or(0.0);
                    }
                    2 => {
                        guard.duration = data.and_then(|d| d.as_f64()).unwrap_or(0.0);
                    }
                    3 => {
                        guard.paused = data.and_then(|d| d.as_bool()).unwrap_or(false);
                    }
                    4 => {
                        guard.speed = data.and_then(|d| d.as_f64()).unwrap_or(1.0);
                    }
                    _ => {}
                }
            }
        } else if value.get("event").and_then(|e| e.as_str()) == Some("end-file") {
            if let Ok(mut guard) = status.lock() {
                guard.finished = true;
            }
            return;
        }
    }
    // Reader EOF means mpv closed the pipe (window closed / playback ended).
    if let Ok(mut guard) = status.lock() {
        guard.finished = true;
    }
}

/// Locate mpv.exe: next to the app, in an mpv/ subfolder, or on PATH.
pub fn resolve_mpv_exe() -> PathBuf {
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            for candidate in [dir.join("mpv.exe"), dir.join("mpv").join("mpv.exe")] {
                if candidate.exists() {
                    return candidate;
                }
            }
        }
    }
    PathBuf::from("mpv")
}
