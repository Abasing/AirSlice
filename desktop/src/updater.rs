// Self-updater: one-click updates straight from the official GitHub releases.
//
// The flow is the classic Windows self-replace dance:
//   1. Download the release zip into %TEMP% and stage it.
//   2. Spawn ourselves with --apply-update <staged-dir>, then exit.
//   3. The spawned instance renames the running exe to .old (allowed even
//      while running), copies the staged files over, relaunches the new
//      build and cleans the .old leftover on the next start.
// This works the same for installer-made installs and manual zip installs,
// so every install path auto-updates cleanly without the user clicking
// through anything beyond one Update button.

use serde::Deserialize;
use std::path::PathBuf;
use std::time::Duration;

const RELEASES_API: &str = "https://api.github.com/repos/Abasing/AirSlice/releases?per_page=15";
const RELEASE_TAG_PREFIX: &str = "desktop-v";
const APP_ASSET_ZIP: &str = "AirSlice-Windows.zip";

#[derive(Clone, Debug)]
pub struct UpdateInfo {
    pub version: String,
    pub zip_url: String,
    pub notes: String,
}

/// Where the one-click update flow stands; polled by the chrome bar.
#[derive(Clone, Debug)]
pub enum UpdateUiState {
    Idle,
    Available(UpdateInfo),
    Latest,
    Downloading,
    Failed(String),
}

#[derive(Deserialize)]
struct ReleaseListEntry {
    tag_name: String,
    #[serde(default)]
    prerelease: bool,
    #[serde(default)]
    draft: bool,
    #[serde(default)]
    body: String,
    #[serde(default)]
    assets: Vec<ReleaseAsset>,
}

#[derive(Deserialize)]
struct ReleaseAsset {
    name: String,
    #[serde(rename = "browser_download_url")]
    download_url: String,
}

/// Compares dotted numeric versions; anything unparseable counts as older.
fn version_is_newer(candidate: &str, current: &str) -> bool {
    let parse = |v: &str| -> Vec<u64> {
        v.trim()
            .trim_start_matches('v')
            .split('.')
            .map(|part| part.trim().parse::<u64>().unwrap_or(0))
            .collect()
    };
    let mut a = parse(candidate);
    let mut b = parse(current);
    let len = a.len().max(b.len());
    a.resize(len, 0);
    b.resize(len, 0);
    a > b
}

/// Finds the newest desktop release whose version is newer than `current`.
/// Manual installs and installer installs both land here, because the check
/// simply walks the public releases list — no local install bookkeeping.
pub fn check_for_update(current_version: &str) -> Result<Option<UpdateInfo>, String> {
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(8))
        .build();
    let res = agent
        .get(RELEASES_API)
        .set("User-Agent", "airslice-desktop")
        .set("Accept", "application/vnd.github+json")
        .timeout(Duration::from_secs(20))
        .call()
        .map_err(|err| format!("Update check failed: {err}"))?;

    let releases: Vec<ReleaseListEntry> = res
        .into_json()
        .map_err(|err| format!("Could not parse releases: {err}"))?;

    for release in releases {
        if release.draft {
            continue;
        }
        let Some(version) = release.tag_name.strip_prefix(RELEASE_TAG_PREFIX) else {
            continue;
        };
        if !version_is_newer(version, current_version) {
            // The list is newest-first; the first desktop tag we out-rank
            // means nothing newer is published.
            return Ok(None);
        }
        if let Some(zip) = release
            .assets
            .iter()
            .find(|asset| asset.name.eq_ignore_ascii_case(APP_ASSET_ZIP))
        {
            return Ok(Some(UpdateInfo {
                version: version.to_string(),
                zip_url: zip.download_url.clone(),
                notes: release.body.lines().take(6).collect::<Vec<_>>().join("\n"),
            }));
        }
    }
    Ok(None)
}

/// Stages the update zip into the OS temp dir and returns the staged folder
/// containing the new binaries. Runs on a worker thread; errors are strings
/// so the UI can show them without unwrapping.
pub fn download_update(zip_url: &str) -> Result<PathBuf, String> {
    let agent = ureq::AgentBuilder::new()
        .timeout_connect(Duration::from_secs(10))
        .build();
    let res = agent
        .get(zip_url)
        .set("User-Agent", "airslice-desktop")
        .timeout(Duration::from_secs(300))
        .call()
        .map_err(|err| format!("Download failed: {err}"))?;

    let stage_dir = std::env::temp_dir().join("airslice-update");
    let _ = std::fs::remove_dir_all(&stage_dir);
    std::fs::create_dir_all(&stage_dir)
        .map_err(|err| format!("Could not create staging dir: {err}"))?;
    let zip_path = stage_dir.join("update.zip");

    let mut body = res.into_reader();
    let mut file = std::fs::File::create(&zip_path)
        .map_err(|err| format!("Could not write update file: {err}"))?;
    std::io::copy(&mut body, &mut file).map_err(|err| format!("Download interrupted: {err}"))?;
    drop(file);

    // Extract only the payloads we patch: the app exe and mpv.
    let mut archive = zip::ZipArchive::new(
        std::fs::File::open(&zip_path)
            .map_err(|err| format!("Could not open update zip: {err}"))?,
    )
    .map_err(|err| format!("Bad update zip: {err}"))?;
    for index in 0..archive.len() {
        let mut entry = archive
            .by_index(index)
            .map_err(|err| format!("Bad zip entry: {err}"))?;
        let Some(name) = entry.enclosed_name().map(|p| p.to_path_buf()) else {
            continue;
        };
        let file_name = name
            .file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("")
            .to_ascii_lowercase();
        let is_payload = file_name == "airslice.exe" || file_name == "mpv.exe";
        if !is_payload {
            continue;
        }
        let mut out = std::fs::File::create(stage_dir.join(&file_name))
            .map_err(|err| format!("Could not stage {file_name}: {err}"))?;
        std::io::copy(&mut entry, &mut out)
            .map_err(|err| format!("Could not extract {file_name}: {err}"))?;
    }
    let _ = std::fs::remove_file(&zip_path);
    Ok(stage_dir)
}

/// Spawns the apply-update child (a fresh copy of the current exe) and
/// returns once the child is running; the caller then exits immediately.
pub fn spawn_apply_update(stage_dir: &std::path::Path) -> Result<(), String> {
    let current_exe = std::env::current_exe().map_err(|err| format!("Where am I? {err}"))?;
    let _ = std::process::Command::new(current_exe)
        .arg("--apply-update")
        .arg(stage_dir)
        .spawn()
        .map_err(|err| format!("Could not start updater: {err}"));
    Ok(())
}

/// Applies a staged update from the --apply-update child process.
/// Renames the running exe, copies staged payloads over, relaunches.
pub fn apply_update(stage_dir: &std::path::Path) {
    let Ok(current_exe) = std::env::current_exe() else {
        return;
    };
    let Some(exe_dir) = current_exe.parent() else {
        return;
    };

    // Give the parent a moment to fully exit before touching its files.
    std::thread::sleep(Duration::from_millis(1200));

    let old_exe = exe_dir.join("AirSlice.exe.old");
    let _ = std::fs::remove_file(&old_exe);
    if std::fs::rename(&current_exe, &old_exe).is_err() {
        // Rename failed means the file is still locked; retry a few times.
        for _ in 0..10 {
            std::thread::sleep(Duration::from_millis(500));
            if std::fs::rename(&current_exe, &old_exe).is_ok() {
                break;
            }
        }
    }

    for payload in ["AirSlice.exe", "mpv.exe"] {
        let staged = stage_dir.join(payload.to_ascii_lowercase());
        if !staged.exists() {
            continue;
        }
        let target = exe_dir.join(payload);
        for attempt in 0..10 {
            match std::fs::copy(&staged, &target) {
                Ok(_) => break,
                Err(_) => std::thread::sleep(Duration::from_millis(400 + attempt * 200)),
            }
        }
    }

    // Relaunch the freshly installed build.
    let _ = std::process::Command::new(exe_dir.join("AirSlice.exe")).spawn();
    std::process::exit(0);
}

/// Startup cleanup: remove the previous version's leftover when the relaunch
/// succeeds, so update churn never accumulates.
pub fn cleanup_old_binary() {
    if let Ok(exe) = std::env::current_exe() {
        if let Some(dir) = exe.parent() {
            let leftover = dir.join("AirSlice.exe.old");
            if leftover.exists() {
                // The fresh exe may not have had time to boot the old one out.
                std::thread::sleep(Duration::from_millis(800));
                let _ = std::fs::remove_file(&leftover);
            }
        }
    }
}
