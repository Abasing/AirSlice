// Build scripts run with CWD = the crate dir (desktop/installer), so the icon
// sits one level up in desktop/assets/. Only linked on Windows targets; the
// result is best-effort so cross-checks on other hosts never break the build.
fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let _ = winresource::WindowsResource::new()
            .set_icon("../assets/app.ico")
            .compile();
    }
}
