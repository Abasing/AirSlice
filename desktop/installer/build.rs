// AirSlice installer build script.
//
// Two jobs:
//  1. Embed the Android launcher icon into the exe so Explorer, the taskbar
//     and the uninstall entry all show the real AirSlice mark (Windows only).
//  2. Stage the install payload so the shipped AirSlice-Setup.exe is FULLY
//     self-contained. CI passes AIRSLICE_PAYLOAD=<path to AirSlice-Windows.zip>
//     and that zip (AirSlice.exe + mpv.exe + README) is embedded into the
//     binary via include_bytes!. Dev builds without the env var get a tiny
//     placeholder zip so the crate always compiles; at runtime the installer
//     detects the placeholder and falls back to payload files next to itself,
//     so `cargo run` during development keeps working.
//
// Build scripts run with CWD = the crate dir (desktop/installer), so the icon
// sits one level up in desktop/assets/. Only linked on Windows targets; the
// result is best-effort so cross-checks on other hosts never break the build.
fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let _ = winresource::WindowsResource::new()
            .set_icon("../assets/app.ico")
            .compile();
    }

    let out_dir = std::path::PathBuf::from(
        std::env::var("OUT_DIR").expect("cargo always provides OUT_DIR"),
    );
    let staged = out_dir.join("airslice-payload.zip");

    let external = std::env::var("AIRSLICE_PAYLOAD").ok().map(std::path::PathBuf::from);
    let embedded_real = match external {
        Some(path) if path.is_file() => std::fs::copy(&path, &staged).is_ok(),
        Some(path) => {
            println!("cargo:warning=AIRSLICE_PAYLOAD points at a missing file: {}", path.display());
            false
        }
        None => false,
    };
    if !embedded_real {
        std::fs::write(&staged, placeholder_zip()).expect("stage dev payload zip");
    }

    // include_bytes!(env!("AIRSLICE_STAGED_PAYLOAD")) reads this path at compile time.
    println!("cargo:rustc-env=AIRSLICE_STAGED_PAYLOAD={}", staged.display());
    println!("cargo:rerun-if-env-changed=AIRSLICE_PAYLOAD");
    println!("cargo:rerun-if-changed=build.rs");
}

/// A valid, tiny zip that marks a dev build. The runtime payload loader
/// checks for this entry and falls back to sidecar files instead of
/// attempting to install an empty payload.
fn placeholder_zip() -> Vec<u8> {
    use std::io::Write;
    let buf = std::io::Cursor::new(Vec::new());
    let mut zip = zip::ZipWriter::new(buf);
    let options = zip::write::SimpleFileOptions::default()
        .compression_method(zip::CompressionMethod::Stored);
    zip.start_file("DEV-BUILD-NO-PAYLOAD.txt", options)
        .expect("placeholder zip entry");
    zip.write_all(
        b"This is a development build of the AirSlice installer.\n\
          No payload is embedded; it installs files found next to the exe.\n",
    )
    .expect("placeholder zip body");
    zip.finish().expect("finish placeholder zip").into_inner()
}
