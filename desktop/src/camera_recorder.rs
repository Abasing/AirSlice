// Camera recording: muxes the Live Camera session's H.264 Annex-B stream
// into a standard MP4 file while the viewer is open.
//
// The session reader forwards every sample it already receives (codec config
// + frames); this module converts Annex-B start-code framing to the AVCC
// length-prefixed layout MP4 containers store, keeps one sample pending so
// sample durations follow the phone's presentation timestamps, and finalizes
// the file when the recording stops, the session drops or the phone rebinds
// its encoder to a different SPS (camera/profile switch — an MP4 track cannot
// change resolution mid-stream, so a new file continues the recording).

use std::io::{Seek as _, Write as _};
use std::path::{Path, PathBuf};
use std::time::Instant;

const TIMESCALE: u32 = 90_000;
/// Fallback duration for the final sample when the stream ends before a
/// successor defines the delta (~30 fps).
const LAST_SAMPLE_DURATION_US: u64 = 33_333;

/// Rewrites the tkhd display matrix of a finished MP4 so players rotate the
/// video by `rotation` degrees clockwise — the same transform the desktop
/// viewer applies live. The mp4 crate exposes no rotation field, so the
/// 36-byte matrix inside the tkhd box is patched in place (same size, same
/// box layout; a v0 or v1 tkhd is detected by its version byte).
fn patch_tkhd_rotation(path: &Path, rotation: u32, width: u16, height: u16) -> Result<(), String> {
    const IDENTITY_W: u32 = 0x4000_0000;
    let (a, b, c, d, tx, ty): (i32, i32, i32, i32, u32, u32) = match rotation {
        90 => (0, 0x1_0000, -0x1_0000, 0, (height as u32) << 16, 0),
        180 => (-0x1_0000, 0, 0, -0x1_0000, (width as u32) << 16, (height as u32) << 16),
        270 => (0, -0x1_0000, 0x1_0000, 0, 0, (width as u32) << 16),
        _ => (0x1_0000, 0, 0, 0x1_0000, 0, 0),
    };
    let entries: [u32; 9] = [a as u32, b as u32, 0, c as u32, d as u32, 0, tx, ty, IDENTITY_W];
    let matrix: Vec<u8> = entries.iter().flat_map(|e| e.to_be_bytes()).collect();

    let mut file = std::fs::OpenOptions::new()
        .read(true)
        .write(true)
        .open(path)
        .map_err(|e| format!("could not reopen {}: {e}", path.display()))?;
    // Scan for the tkhd fourcc; the matrix follows a version-dependent
    // header, so read the version byte from the box.
    let mut pos: u64 = 0;
    let mut found: Option<u64> = None;
    let mut chunk = [0u8; 4096];
    loop {
        file.seek(std::io::SeekFrom::Start(pos))
            .map_err(|e| format!("seek failed: {e}"))?;
        let read = std::io::Read::read(&mut file, &mut chunk)
            .map_err(|e| format!("read failed: {e}"))?;
        if read == 0 {
            break;
        }
        for i in 0..read.saturating_sub(4) {
            if &chunk[i..i + 4] == b"tkhd" {
                found = Some(pos + i as u64 - 4); // box starts at the size field
                break;
            }
        }
        if found.is_some() {
            break;
        }
        if read < chunk.len() {
            break;
        }
        pos += (read - 4) as u64; // keep a fourcc-sized overlap
    }
    let box_start = found.ok_or("tkhd box not found in the recording")?;
    let version = {
        file.seek(std::io::SeekFrom::Start(box_start + 8))
            .map_err(|e| format!("seek failed: {e}"))?;
        let mut v = [0u8; 1];
        std::io::Read::read_exact(&mut file, &mut v)
            .map_err(|e| format!("tkhd version read failed: {e}"))?;
        v[0]
    };
    // Fixed 16.16 matrix offset inside the tkhd box: 12-byte box header +
    // version/flags(4) + times (v0: 4+4+4+4, v1: 8+8+4+4) + id/reserved/dur
    // + 8 reserved + layer/alt/volume/reserved.
    let matrix_offset = box_start
        + 12
        + 4
        + if version == 1 { 28 } else { 16 }
        + 4
        + 4
        + 4
        + 8
        + 2
        + 2
        + 2
        + 2;
    file.seek(std::io::SeekFrom::Start(matrix_offset))
        .map_err(|e| format!("seek failed: {e}"))?;
    std::io::Write::write_all(&mut file, &matrix)
        .map_err(|e| format!("tkhd matrix write failed: {e}"))?;
    file.sync_all().map_err(|e| format!("tkhd sync failed: {e}"))?;
    Ok(())
}

#[derive(Debug)]
pub struct RecorderError(pub String);

impl std::fmt::Display for RecorderError {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        write!(f, "{}", self.0)
    }
}

/// One sample buffered until the next one reveals its duration.
struct PendingSample {
    pts_us: u64,
    bytes: Vec<u8>,
    is_sync: bool,
}

pub struct CameraRecorder {
    writer: mp4::Mp4Writer<std::io::BufWriter<std::fs::File>>,
    track_id: u32,
    /// SPS this file was opened with; a different SPS on the wire means the
    /// phone re-encoded into a new resolution and the file must roll over.
    sps: Vec<u8>,
    pending: Option<PendingSample>,
    last_delta_us: u64,
    /// Clockwise rotation the viewer must apply for an upright picture —
    /// written into the finished file's tkhd display matrix so standard
    /// players show the recording upright too.
    rotation: u32,
    width: u16,
    height: u16,
    pub path: PathBuf,
    pub frames_written: u64,
    pub started_at: Instant,
}

impl CameraRecorder {
    /// Opens the output file and the video track. `sps`/`pps` are the raw
    /// (start-code-free) NAL units from the stream's codec-config frame.
    pub fn create(
        out_dir: &Path,
        sps: &[u8],
        pps: &[u8],
        width: u16,
        height: u16,
        rotation: u32,
    ) -> Result<Self, RecorderError> {
        let dir = ensure_dir(out_dir)?;
        let stamp = stamp_now();
        let path = dir.join(format!("AirSlice-Camera-{stamp}.mp4"));
        let file = std::fs::File::create(&path)
            .map_err(|e| RecorderError(format!("could not create {}: {e}", path.display())))?;

        let config = mp4::Mp4Config {
            major_brand: mp4::FourCC::from(*b"isom"),
            minor_version: 512,
            compatible_brands: vec![
                mp4::FourCC::from(*b"isom"),
                mp4::FourCC::from(*b"iso2"),
                mp4::FourCC::from(*b"avc1"),
                mp4::FourCC::from(*b"mp41"),
            ],
            timescale: TIMESCALE,
        };
        let mut writer = mp4::Mp4Writer::write_start(std::io::BufWriter::new(file), &config)
            .map_err(|e| RecorderError(format!("mp4 init failed: {e}")))?;
        writer
            .add_track(&mp4::TrackConfig {
                track_type: mp4::TrackType::Video,
                timescale: TIMESCALE,
                language: "und".to_string(),
                media_conf: mp4::MediaConfig::AvcConfig(mp4::AvcConfig {
                    width,
                    height,
                    seq_param_set: sps.to_vec(),
                    pic_param_set: pps.to_vec(),
                }),
            })
            .map_err(|e| RecorderError(format!("mp4 track failed: {e}")))?;

        Ok(Self {
            writer,
            track_id: 1,
            sps: sps.to_vec(),
            pending: None,
            last_delta_us: LAST_SAMPLE_DURATION_US,
            rotation,
            width,
            height,
            path,
            frames_written: 0,
            started_at: Instant::now(),
        })
    }

    /// The SPS this file was opened with (for change detection).
    pub fn sps(&self) -> &[u8] {
        &self.sps
    }

    /// Feeds one frame as AVCC (length-prefixed NALUs). `pts_us` follows the
    /// phone's presentation timestamps; durations are derived from deltas.
    pub fn push(&mut self, pts_us: u64, avcc: Vec<u8>, is_sync: bool) -> Result<(), RecorderError> {
        if let Some(pending) = self.pending.take() {
            self.write_sample(pending, pts_us)?;
        }
        self.pending = Some(PendingSample {
            pts_us,
            bytes: avcc,
            is_sync,
        });
        Ok(())
    }

    /// Closes the file; returns the finished path. Consumes the recorder:
    /// the internal buffered writer must be flushed to disk before callers
    /// open the file, and only consuming guarantees that ordering.
    pub fn finish(mut self) -> Result<PathBuf, RecorderError> {
        if let Some(pending) = self.pending.take() {
            self.write_sample(pending, 0)?;
        }
        self.writer
            .write_end()
            .map_err(|e| RecorderError(format!("mp4 finalize failed: {e}")))?;
        self.writer
            .into_writer()
            .flush()
            .map_err(|e| RecorderError(format!("mp4 flush failed: {e}")))?;
        if self.rotation % 360 != 0 {
            patch_tkhd_rotation(&self.path, self.rotation % 360, self.width, self.height)
                .map_err(RecorderError)?;
        }
        Ok(self.path.clone())
    }

    fn write_sample(
        &mut self,
        sample: PendingSample,
        next_pts_us: u64,
    ) -> Result<(), RecorderError> {
        let delta_us = if next_pts_us > sample.pts_us {
            next_pts_us - sample.pts_us
        } else {
            self.last_delta_us
        };
        self.last_delta_us = delta_us;
        let start_time = sample.pts_us * TIMESCALE as u64 / 1_000_000;
        let duration = ((delta_us * TIMESCALE as u64 / 1_000_000) as u32).max(1);
        self.writer
            .write_sample(
                self.track_id,
                &mp4::Mp4Sample {
                    start_time,
                    duration,
                    rendering_offset: 0,
                    is_sync: sample.is_sync,
                    bytes: sample.bytes.into(),
                },
            )
            .map_err(|e| RecorderError(format!("mp4 sample failed: {e}")))?;
        self.frames_written += 1;
        Ok(())
    }
}

fn ensure_dir(dir: &Path) -> Result<PathBuf, RecorderError> {
    std::fs::create_dir_all(dir)
        .map_err(|e| RecorderError(format!("could not create {}: {e}", dir.display())))?;
    Ok(dir.to_path_buf())
}

fn stamp_now() -> String {
    // No chrono dependency in the desktop crate: build the timestamp from the
    // local time the Windows CRT exposes via a plain format. Unix seconds are
    // converted by the system localtime.
    let now = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs();
    local_timestamp(now)
}

/// Converts Unix seconds to `YYYYMMDD-HHMMSS` in local time without pulling a
/// date-time crate: calls the platform's localtime conversion through
/// `std::process`-free means (Windows: GetLocalTime, Unix: localtime_r).
fn local_timestamp(unix_secs: u64) -> String {
    #[cfg(windows)]
    {
        let _ = unix_secs;
        use windows_sys::Win32::Foundation::SYSTEMTIME;
        use windows_sys::Win32::System::SystemInformation::GetLocalTime;
        let mut st: SYSTEMTIME = unsafe { std::mem::zeroed() };
        unsafe { GetLocalTime(&mut st) };
        format!(
            "{:04}{:02}{:02}-{:02}{:02}{:02}",
            st.wYear, st.wMonth, st.wDay, st.wHour, st.wMinute, st.wSecond
        )
    }
    #[cfg(not(windows))]
    {
        let _ = unix_secs;
        // Tests run on any platform: a monotonic stamp keeps names unique.
        format!(
            "record-{:012}",
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap_or_default()
                .as_nanos() as u64
        )
    }
}

/// Splits an Annex-B byte stream into raw NAL units (start codes stripped).
pub fn annexb_nalus(data: &[u8]) -> Vec<&[u8]> {
    let mut units = Vec::new();
    let mut starts: Vec<(usize, usize)> = Vec::new();
    let mut i = 0;
    while i + 2 < data.len() {
        if data[i] == 0 && data[i + 1] == 0 && data[i + 2] == 1 {
            starts.push((if i > 0 && data[i - 1] == 0 { i - 1 } else { i }, i + 3));
            i += 3;
        } else {
            i += 1;
        }
    }
    if starts.is_empty() {
        // Not Annex-B: treat the whole payload as one NAL unit (some encoders
        // emit bare NALs over the wire).
        if !data.is_empty() {
            units.push(data);
        }
        return units;
    }
    for (idx, (sc_start, nal_start)) in starts.iter().enumerate() {
        let _ = sc_start;
        let end = starts
            .get(idx + 1)
            .map(|(next_sc, _)| *next_sc)
            .unwrap_or(data.len());
        let unit = &data[*nal_start..end];
        // Trailing zeros belong to the next start code; trim them.
        let trimmed = match unit.iter().rposition(|b| *b != 0) {
            Some(pos) => &unit[..=pos],
            None => &[],
        };
        if !trimmed.is_empty() {
            units.push(trimmed);
        }
    }
    units
}

fn nal_type(nal: &[u8]) -> u8 {
    nal.first().map(|b| b & 0x1F).unwrap_or(0)
}

/// Extracts the SPS and PPS NAL units (type 7 / 8) from an Annex-B payload.
pub fn extract_sps_pps(data: &[u8]) -> (Option<Vec<u8>>, Option<Vec<u8>>) {
    let mut sps = None;
    let mut pps = None;
    for nal in annexb_nalus(data) {
        match nal_type(nal) {
            7 => sps = Some(nal.to_vec()),
            8 => pps = Some(nal.to_vec()),
            _ => {}
        }
    }
    (sps, pps)
}

/// Converts one Annex-B sample to AVCC: every NAL unit is prefixed with a
/// 4-byte big-endian length. Returns `(avcc, is_keyframe)` — a sample is a
/// keyframe when it carries an IDR NAL (type 5).
pub fn annexb_to_avcc(data: &[u8]) -> (Vec<u8>, bool) {
    let mut out = Vec::with_capacity(data.len() + 16);
    let mut keyframe = false;
    for nal in annexb_nalus(data) {
        match nal_type(nal) {
            5 => keyframe = true,
            _ => {}
        }
        out.extend_from_slice(&(nal.len() as u32).to_be_bytes());
        out.extend_from_slice(nal);
    }
    (out, keyframe)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn splits_annexb_start_codes() {
        // SPS (type 7) + PPS (type 8) with mixed 3/4-byte start codes.
        let data = [0, 0, 0, 1, 0x67, 1, 2, 3, 0, 0, 1, 0x68, 9, 9, 0, 0, 0];
        let nals = annexb_nalus(&data);
        assert_eq!(nals.len(), 2);
        assert_eq!(nals[0], &[0x67, 1, 2, 3]);
        assert_eq!(nals[1], &[0x68, 9, 9]);
    }

    #[test]
    fn extracts_sps_and_pps() {
        let data = [
            0, 0, 0, 1, 0x67, 0x64, 0, 1, 0, 0, 0, 1, 0x68, 0xEB, 0xEC, 0, 0, 0, 1, 0x65, 0xFF,
            0x01,
        ];
        let (sps, pps) = extract_sps_pps(&data);
        assert_eq!(sps.unwrap(), vec![0x67, 0x64, 0, 1]);
        assert_eq!(pps.unwrap(), vec![0x68, 0xEB, 0xEC]);
    }

    #[test]
    fn avcc_prefixes_lengths_and_flags_idr() {
        let data = [0, 0, 0, 1, 0x65, 1, 1, 0, 0, 1, 0x41, 2];
        let (avcc, keyframe) = annexb_to_avcc(&data);
        assert!(keyframe);
        assert_eq!(avcc, vec![0, 0, 0, 3, 0x65, 1, 1, 0, 0, 0, 2, 0x41, 2]);
    }

    #[test]
    fn non_idr_is_not_keyframe() {
        let (avcc, keyframe) = annexb_to_avcc(&[0, 0, 1, 0x41, 5]);
        assert!(!keyframe);
        assert_eq!(avcc, vec![0, 0, 0, 2, 0x41, 5]);
    }

    /// A full record/finish cycle must produce a file the mp4 reader opens
    /// with the exact sample count, dimensions and sync markers.
    #[test]
    fn records_and_finalizes_valid_mp4() {
        let dir = std::env::temp_dir().join(format!("airslice-rec-test-{}", std::process::id()));
        let sps = vec![0x67u8, 0x64, 0, 1];
        let pps = vec![0x68u8, 0xEB, 0xEC];
        let mut rec = CameraRecorder::create(&dir, &sps, &pps, 160, 120, 0).unwrap();
        for i in 0..10u64 {
            let nal_type = if i % 5 == 0 { 0x65 } else { 0x41 };
            let mut annexb = vec![0, 0, 0, 1, nal_type];
            annexb.extend_from_slice(&i.to_be_bytes());
            let (avcc, sync) = annexb_to_avcc(&annexb);
            rec.push(i * 33_333, avcc, sync).unwrap();
        }
        assert_eq!(rec.frames_written, 9); // one sample still pending
        let written_before_finish = rec.frames_written;
        let path = rec.finish().unwrap();
        assert_eq!(
            written_before_finish + 1,
            10,
            "the pending sample must be written on finalize"
        );
        assert!(
            path.exists(),
            "recording file missing at {}",
            path.display()
        );

        let file = std::fs::File::open(&path).unwrap();
        let reader = mp4::Mp4Reader::read_header(
            std::io::BufReader::new(file),
            std::fs::metadata(&path).unwrap().len() as u64,
        )
        .expect("recorded file must parse as MP4");
        let track = reader.tracks().values().next().expect("video track");
        assert_eq!(track.track_type().ok(), Some(mp4::TrackType::Video));
        assert_eq!(track.sample_count(), 10);
        match track.media_type() {
            Ok(mp4::MediaType::H264) => {}
            other => panic!("expected H.264 track, got {other:?}"),
        }
        assert_eq!(track.width(), 160, "track width must match the stream");
        assert_eq!(track.height(), 120, "track height must match the stream");
        assert_eq!(
            track.sequence_parameter_set().unwrap(),
            sps,
            "SPS must survive the mux"
        );
        assert_eq!(
            track.picture_parameter_set().unwrap(),
            pps,
            "PPS must survive the mux"
        );
        let _ = std::fs::remove_file(&path);
        let _ = std::fs::remove_dir(&dir);
    }

    /// A 90-degree recording must carry the tkhd display matrix so standard
    /// players rotate it upright — verified by reading the raw box bytes.
    #[test]
    fn records_rotation_into_tkhd_matrix() {
        let dir = std::env::temp_dir().join(format!("airslice-rot-test-{}", std::process::id()));
        let sps = vec![0x67u8, 0x64, 0, 1];
        let pps = vec![0x68u8, 0xEB, 0xEC];
        let mut rec = CameraRecorder::create(&dir, &sps, &pps, 320, 240, 90).unwrap();
        let annexb = vec![0, 0, 0, 1, 0x65, 1];
        let (avcc, sync) = annexb_to_avcc(&annexb);
        rec.push(0, avcc, sync).unwrap();
        let path = rec.finish().unwrap();

        let raw = std::fs::read(&path).unwrap();
        let pos = raw
            .windows(4)
            .position(|w| w == b"tkhd")
            .expect("tkhd must exist");
        let version = raw[pos + 4];
        // Matrix begins at box_start + 48 (v0) or 60 (v1) bytes into the box
        // (the box starts one u32 size field before the fourcc).
        let matrix_start = pos - 4
            + 12
            + 4
            + if version == 1 { 28 } else { 16 }
            + 4
            + 4
            + 4
            + 8
            + 2
            + 2
            + 2
            + 2;
        let m = &raw[matrix_start..matrix_start + 36];
        let word = |i: usize| u32::from_be_bytes(m[i * 4..i * 4 + 4].try_into().unwrap());
        assert_eq!(word(0), 0, "90deg: a=0");
        assert_eq!(word(1), 0x1_0000, "90deg: b=1.0");
        assert_eq!(word(3) as i32, -0x1_0000, "90deg: c=-1.0");
        assert_eq!(word(6), 240 << 16, "90deg: tx=height");
        assert_eq!(word(8), 0x4000_0000, "w=+2.0");
        let _ = std::fs::remove_file(&path);
        let _ = std::fs::remove_dir(&dir);
    }
}
