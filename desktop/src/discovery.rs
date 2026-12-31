// LAN discovery client, LocalSend-style.
//
// The phone announces itself on UDP 224.0.0.167:51234 (plus a broadcast copy,
// for networks where multicast is filtered) every 3 seconds while its server
// runs, and answers {"type":"probe"} datagrams directly. The desktop side
// listens for both channels and keeps a live roster of phones, so pairing is
// a single tap instead of typing an IP address.

use serde::Deserialize;
use std::net::UdpSocket;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

pub const DISCOVERY_PORT: u16 = 51234;
const MULTICAST_GROUP: &str = "224.0.0.167";
const ENTRY_TTL: Duration = Duration::from_secs(12);

#[derive(Clone, Debug)]
pub struct DiscoveredPhone {
    pub id: String,
    pub name: String,
    pub host: String,
    pub port: u16,
    pub platform: String,
    /// Live Camera is armed on this phone (from the announce payload).
    pub camera_active: bool,
    pub last_seen: Instant,
}

impl DiscoveredPhone {
    pub fn endpoint(&self) -> String {
        format!("{}:{}", self.host, self.port)
    }
}

#[derive(Deserialize)]
struct Announce {
    #[serde(default)]
    r#type: String,
    #[serde(default)]
    id: String,
    #[serde(default)]
    name: String,
    #[serde(default)]
    port: u16,
    #[serde(default)]
    platform: String,
    // {"active": true, "port": 8090} while Live Camera runs on the phone.
    #[serde(default)]
    camera: Option<AnnounceCamera>,
}

#[derive(Deserialize)]
struct AnnounceCamera {
    #[serde(default)]
    active: bool,
}

pub struct DiscoveryHandle {
    phones: Arc<Mutex<Vec<DiscoveredPhone>>>,
    stop_flag: Arc<AtomicBool>,
    probe_socket: Mutex<Option<UdpSocket>>,
    /// Payload broadcast every 3s while "Share from This PC" is running
    /// (None = quiet, so private mode sends zero discovery packets).
    announce: Arc<Mutex<Option<String>>>,
}

impl DiscoveryHandle {
    /// Starts the listener thread and returns a handle. Never blocks.
    pub fn start() -> Self {
        let phones = Arc::new(Mutex::new(Vec::<DiscoveredPhone>::new()));
        let stop_flag = Arc::new(AtomicBool::new(false));
        let announce = Arc::new(Mutex::new(None::<String>));

        let listener = UdpSocket::bind(("0.0.0.0", DISCOVERY_PORT));
        if let Ok(socket) = &listener {
            let _ = socket.set_read_timeout(Some(Duration::from_millis(500)));
            // Best-effort multicast join; broadcast copies reach us regardless.
            let _ = socket.join_multicast_v4(
                &MULTICAST_GROUP.parse().unwrap_or([224, 0, 0, 167].into()),
                &[0, 0, 0, 0].into(),
            );
        }

        if let Ok(socket) = listener {
            let thread_phones = Arc::clone(&phones);
            let thread_stop = Arc::clone(&stop_flag);
            let thread_announce = Arc::clone(&announce);
            std::thread::spawn(move || {
                let mut buffer = [0u8; 4096];
                while !thread_stop.load(Ordering::SeqCst) {
                    match socket.recv_from(&mut buffer) {
                        Ok((read, origin)) => {
                            let text = String::from_utf8_lossy(&buffer[..read]);
                            let parsed = serde_json::from_str::<Announce>(&text).ok();
                            // Answer probes directed at us while hosting.
                            if let Some(payload) =
                                thread_announce.lock().ok().and_then(|a| a.clone())
                            {
                                if parsed.as_ref().map(|a| a.r#type.as_str()) == Some("probe") {
                                    let _ = socket.send_to(payload.as_bytes(), origin);
                                    continue;
                                }
                            }
                            if let Some(announce) = parsed {
                                if announce.r#type != "announce" || announce.port == 0 {
                                    continue;
                                }
                                if let Ok(mut roster) = thread_phones.lock() {
                                    let host = origin.ip().to_string();
                                    if let Some(existing) = roster.iter_mut().find(|phone| {
                                        phone.id == announce.id && !announce.id.is_empty()
                                    }) {
                                        existing.host = host;
                                        existing.port = announce.port;
                                        existing.name = if announce.name.is_empty() {
                                            existing.name.clone()
                                        } else {
                                            announce.name.clone()
                                        };
                                        existing.camera_active = announce
                                            .camera
                                            .as_ref()
                                            .map(|c| c.active)
                                            .unwrap_or(false);
                                        existing.last_seen = Instant::now();
                                    } else {
                                        roster.push(DiscoveredPhone {
                                            id: announce.id.clone(),
                                            name: if announce.name.is_empty() {
                                                "Phone".to_string()
                                            } else {
                                                announce.name.clone()
                                            },
                                            host,
                                            port: announce.port,
                                            platform: announce.platform.clone(),
                                            camera_active: announce
                                                .camera
                                                .as_ref()
                                                .map(|c| c.active)
                                                .unwrap_or(false),
                                            last_seen: Instant::now(),
                                        });
                                    }
                                    roster.retain(|phone| phone.last_seen.elapsed() < ENTRY_TTL);
                                }
                            }
                        }
                        Err(_) => std::thread::sleep(Duration::from_millis(120)),
                    }
                }
            });
        }

        // A separate outbound socket fires probes; replies come back to the
        // listener's roster via the phone's unicast answers.
        let probe_socket = UdpSocket::bind(("0.0.0.0", 0));

        // The hosting broadcaster: every 3s it re-announces when a payload is
        // set; when cleared (private mode) it stays completely silent.
        {
            let broadcast_announce = Arc::clone(&announce);
            let broadcast_stop = Arc::clone(&stop_flag);
            std::thread::spawn(move || {
                let socket = UdpSocket::bind(("0.0.0.0", 0));
                let Ok(socket) = socket else { return };
                loop {
                    if broadcast_stop.load(Ordering::SeqCst) {
                        return;
                    }
                    if let Ok(payload) = broadcast_announce.lock() {
                        if let Some(payload) = payload.as_ref() {
                            let _ = socket.send_to(
                                payload.as_bytes(),
                                (
                                    MULTICAST_GROUP
                                        .parse::<std::net::Ipv4Addr>()
                                        .unwrap_or([224, 0, 0, 167].into()),
                                    DISCOVERY_PORT,
                                ),
                            );
                            let _ = socket
                                .send_to(payload.as_bytes(), ("255.255.255.255", DISCOVERY_PORT));
                        }
                    }
                    std::thread::sleep(Duration::from_secs(3));
                }
            });
        }

        Self {
            phones,
            stop_flag,
            probe_socket: Mutex::new(probe_socket.ok()),
            announce,
        }
    }

    /// Broadcasts a probe so quiet phones answer immediately.
    pub fn send_probe(&self) {
        let probe = serde_json::json!({"type": "probe", "platform": "windows"}).to_string();
        if let Ok(guard) = self.probe_socket.lock() {
            if let Some(socket) = guard.as_ref() {
                let _ = socket.send_to(
                    probe.as_bytes(),
                    (
                        MULTICAST_GROUP
                            .parse::<std::net::Ipv4Addr>()
                            .unwrap_or([224, 0, 0, 167].into()),
                        DISCOVERY_PORT,
                    ),
                );
                let _ = socket.send_to(probe.as_bytes(), ("255.255.255.255", DISCOVERY_PORT));
            }
        }
    }

    /// Current roster sorted by recency.
    pub fn snapshot(&self) -> Vec<DiscoveredPhone> {
        self.phones
            .lock()
            .map(|roster| {
                let mut phones = roster.clone();
                phones.sort_by_key(|phone| phone.last_seen);
                phones.reverse();
                phones
            })
            .unwrap_or_default()
    }

    /// Starts announcing this PC as an AirSlice host (public mode).
    /// Pass `None` to stop broadcasting (private mode = zero packets).
    /// `requires_pin` rides in the announce so phone guests can show the
    /// lock icon on protected hosts before they ever connect.
    pub fn set_host_announce(&self, name: &str, port: Option<u16>, requires_pin: bool) {
        let payload = port.map(|port| {
            let host_name = if name.is_empty() {
                std::env::var("COMPUTERNAME").unwrap_or_else(|_| "This PC".to_string())
            } else {
                name.to_string()
            };
            serde_json::json!({
                "type": "announce",
                "id": format!("pc-{}", std::process::id()),
                "name": host_name,
                "port": port,
                "platform": "windows",
                "pin": requires_pin,
            })
            .to_string()
        });
        if let Ok(mut guard) = self.announce.lock() {
            *guard = payload;
        }
    }

    pub fn stop(&self) {
        self.stop_flag.store(true, Ordering::SeqCst);
    }
}

impl Drop for DiscoveryHandle {
    fn drop(&mut self) {
        self.stop();
    }
}

/// Best-effort LAN IP of this machine (for the host endpoint pill). Falls
/// back to a loopback-looking address when no interface answers.
pub fn local_lan_ip() -> String {
    if let Ok(socket) = UdpSocket::bind(("0.0.0.0", 0)) {
        if socket.connect(("224.0.0.167", DISCOVERY_PORT)).is_ok() {
            if let Ok(addr) = socket.local_addr() {
                return addr.ip().to_string();
            }
        }
    }
    "127.0.0.1".to_string()
}
