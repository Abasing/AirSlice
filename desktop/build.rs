// Embeds the Android launcher icon into the exe so Explorer, the taskbar and
// the installer's uninstall entry all show the real AirSlice mark.
fn main() {
    if std::env::var("CARGO_CFG_TARGET_OS").as_deref() == Ok("windows") {
        let _ = winresource::WindowsResource::new()
            .set_icon("../assets/app.ico")
            .compile();
    }
}
