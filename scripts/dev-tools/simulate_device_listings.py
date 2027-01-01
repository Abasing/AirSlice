#!/usr/bin/env python3
"""
Simulation of the NEW AirSlice FileManager.getDirectoryContent fallback chain
(app/src/main/java/com/anasdev/airslice/data/FileManager.kt), ported 1:1 to
Python, run against every device failure profile observed in the wild
(forums/issue reports/LocalSend-style reliability analysis).

For each profile we assert the INVARIANT THE USER NEEDS:
  * a broken phone NEVER produces a bare "This folder is empty" wall, and
  * a healthy phone never shows a false permission warning.
"""

import json
from dataclasses import dataclass, field
from typing import List, Optional

STANDARD_PUBLIC_ROOT_DIRS = ["DCIM", "Download", "Documents", "Movies", "Music", "Pictures",
                             "Recordings", "Alarms", "Audiobooks", "Notifications", "Podcasts",
                             "Ringtones", "Android"]
ROOT = "/storage/emulated/0"


class FakeFile:
    def __init__(self, path, is_dir=True, exists=True):
        self.path = path
        self.is_dir = is_dir
        self.exists_ = exists

    def list_files(self):
        return None  # overridden per profile via storage


@dataclass
class DeviceProfile:
    """Models what the OS/FUSE layer tells the app on a real device."""
    name: str
    root_list_files: Optional[List[str]] = None          # None = scan DENIED (null)
    sub_list_files: Optional[List[str]] = None           # for non-root dirs
    media_store_rows: List[str] = field(default_factory=list)  # DATA paths MediaStore returns
    media_store_denied: bool = False                     # query throws / cursor null
    standard_dirs_exist: List[str] = field(default_factory=list)
    all_files_access: bool = True
    shared_folders: List[str] = field(default_factory=list)  # configured scope
    shared_folders_on_disk: List[str] = field(default_factory=list)  # which still exist


def simulate_listing(profile: DeviceProfile, requested_path: Optional[str] = None):
    """1:1 port of the new getDirectoryContent() logic."""
    target_path = ROOT if not requested_path else requested_path
    is_root = (target_path == ROOT)
    dir_exists = True  # profiles model reachable roots; unreachable modeled via scan results
    items: List[dict] = []

    # 1. direct scan (canRead() is never trusted — always attempt)
    if is_root:
        raw = profile.root_list_files
    else:
        raw = profile.sub_list_files
    scan_denied = raw is None
    if raw:
        items = [{"name": n, "isDirectory": True} for n in raw if not n.startswith(".")]

    # 2. MediaStore reconstruction
    used_media_store = False
    if not items:
        if profile.media_store_denied:
            media = []
        else:
            media = []
            prefix = target_path
            seen = set()
            for data_path in profile.media_store_rows:
                if not data_path.startswith(prefix + "/"):
                    continue
                remainder = data_path[len(prefix) + 1:]
                if is_root:
                    top = remainder.split("/")[0]
                    if top and top not in seen:
                        seen.add(top)
                        media.append({"name": top, "isDirectory": True})
                elif "/" not in remainder:
                    media.append({"name": remainder, "isDirectory": False})
            media = media[:2000]
        used_media_store = bool(media)
        items.extend(media)

    # 3. standard-dirs root fallback (now also runs when everything else failed)
    used_root_fallback = False
    if not items and is_root:
        items.extend([{"name": d, "isDirectory": True} for d in STANDARD_PUBLIC_ROOT_DIRS
                      if d in profile.standard_dirs_exist])
        used_root_fallback = bool(items)

    # 4. diagnostic before scope filtering
    if not dir_exists:
        diagnostic = "unreachable"
    elif used_media_store:
        diagnostic = "media_backed"
    elif used_root_fallback:
        diagnostic = "root_fallback"
    elif scan_denied and not items:
        diagnostic = "scan_denied"
    elif not items:
        diagnostic = "empty"
    else:
        diagnostic = "ok"

    limited = (scan_denied
               or (is_root and not items)
               or ((not profile.all_files_access) and bool(items) and diagnostic != "ok"))

    # 5. share-scope filtering at root
    if is_root and profile.shared_folders:
        scoped = []
        for p in profile.shared_folders:
            if p in profile.shared_folders_on_disk:
                scoped.append({"name": p.split("/")[-1], "isDirectory": True})
        items = scoped
        limited = len(scoped) == 0

    if is_root and profile.shared_folders:
        final = "scope_invalid" if not items else "scope_ok"
    else:
        final = diagnostic

    return {
        "totalItems": len(items),
        "items": [i["name"] for i in items],
        "permissionLimited": limited,
        "diagnostic": final,
        "storageAccessGranted": profile.all_files_access,
        "sharedFolderCount": len(profile.shared_folders),
    }


def guest_view(result: dict) -> str:
    """What the guest UI renders for a server response."""
    if result["totalItems"] > 0 and not result["permissionLimited"]:
        return "LISTING"
    if result["permissionLimited"]:
        return "EXPLAINER CARD (reason: %s)" % result["diagnostic"]
    return "THIS FOLDER IS EMPTY"


def expect(name, cond, detail=""):
    print(("PASS  " if cond else "FAIL  ") + name + (f"  → {detail}" if detail else ""))
    return cond


def run():
    failures = 0

    # ---- Profile A: healthy phone (user granted All Files, FUSE works) ----
    a = DeviceProfile(
        name="Healthy phone",
        root_list_files=["Android", "DCIM", "Download", "Movies", "WhatsApp"],
        standard_dirs_exist=["DCIM", "Download"],
        all_files_access=True,
    )
    r = simulate_listing(a)
    failures += not expect("A healthy phone lists items", r["totalItems"] == 5 and r["diagnostic"] == "ok", guest_view(r))
    failures += not expect("A healthy phone shows NO false warning", not r["permissionLimited"], guest_view(r))

    # ---- Profile B: THE USER'S BUG — All Files granted, FUSE denies scan, MediaStore empty ----
    b = DeviceProfile(
        name="All-Files granted but FUSE denies scan (OEM quirk)",
        root_list_files=None,          # listFiles() -> null
        media_store_denied=True,       # MediaStore query also fails in this session
        standard_dirs_exist=["DCIM", "Download", "Movies"],  # exists() probes still work
        all_files_access=True,
    )
    r = simulate_listing(b)
    failures += not expect("B broken-scan phone STILL shows browsable root", r["totalItems"] == 3, guest_view(r))
    failures += not expect("B broken-scan phone flags permissionLimited", r["permissionLimited"], guest_view(r))
    failures += not expect("B diagnostic is root_fallback", r["diagnostic"] == "root_fallback", guest_view(r))
    failures += not expect("B guest NEVER sees bare 'This folder is empty'", guest_view(r) != "THIS FOLDER IS EMPTY", guest_view(r))

    # ---- Profile C: scan denied, MediaStore still works ----
    c = DeviceProfile(
        name="Scan denied, MediaStore indexed",
        root_list_files=None,
        media_store_rows=[f"{ROOT}/DCIM/photo1.jpg", f"{ROOT}/Download/doc.pdf", f"{ROOT}/Movies/v.mp4"],
        standard_dirs_exist=[],
        all_files_access=False,
    )
    r = simulate_listing(c)
    failures += not expect("C MediaStore reconstruction yields top folders", set(r["items"]) == {"DCIM", "Download", "Movies"}, guest_view(r))
    failures += not expect("C flagged media_backed + limited", r["diagnostic"] == "media_backed" and r["permissionLimited"], guest_view(r))

    # ---- Profile D: total denial (zero grants, nothing works) ----
    d = DeviceProfile(
        name="Total storage denial",
        root_list_files=None,
        media_store_denied=True,
        standard_dirs_exist=[],
        all_files_access=False,
    )
    r = simulate_listing(d)
    failures += not expect("D even total denial flags limited (never bare empty)", r["permissionLimited"] and r["totalItems"] == 0, guest_view(r))
    failures += not expect("D guest sees explainer card, not 'This folder is empty'", guest_view(r).startswith("EXPLAINER"), guest_view(r))

    # ---- Profile E: scoped sharing with valid folders ----
    e = DeviceProfile(
        name="Scoped sharing: Movies + Camera picked",
        root_list_files=["Android", "DCIM", "Download", "Movies"],
        standard_dirs_exist=["DCIM"],
        shared_folders=[f"{ROOT}/Movies", f"{ROOT}/DCIM/Camera"],
        shared_folders_on_disk=[f"{ROOT}/Movies", f"{ROOT}/DCIM/Camera"],
    )
    r = simulate_listing(e)
    failures += not expect("E scoped root shows ONLY shared folders", r["items"] == ["Movies", "Camera"], guest_view(r))
    failures += not expect("E scoped diagnostic is scope_ok", r["diagnostic"] == "scope_ok", guest_view(r))

    # ---- Profile F: scoped sharing but folders vanished (renamed/moved) ----
    f = DeviceProfile(
        name="Scoped sharing: folders vanished on disk",
        root_list_files=["Android", "DCIM"],
        shared_folders=[f"{ROOT}/Movies", f"{ROOT}/Projects"],
        shared_folders_on_disk=[],   # both gone
    )
    r = simulate_listing(f)
    failures += not expect("F vanished shared folders flag scope_invalid", r["diagnostic"] == "scope_invalid", guest_view(r))
    failures += not expect("F vanished shared folders show explainer, not bare empty", guest_view(r).startswith("EXPLAINER"), guest_view(r))

    # ---- Profile G: genuinely empty subfolder ----
    g = DeviceProfile(
        name="Genuinely empty subfolder",
        root_list_files=["DCIM", "Download"],
        sub_list_files=[],
        standard_dirs_exist=["DCIM"],
    )
    r = simulate_listing(g, ROOT + "/EmptyFolder")
    failures += not expect("G real empty subfolder says empty honestly", r["diagnostic"] == "empty" and not r["permissionLimited"], guest_view(r))
    failures += not expect("G real empty subfolder shows 'This folder is empty'", guest_view(r) == "THIS FOLDER IS EMPTY", guest_view(r))

    # ---- Profile H: hidden files only (dot-filtering must not lie) ----
    h = DeviceProfile(
        name="Subfolder with only hidden files",
        root_list_files=["DCIM"],
        sub_list_files=[".nomedia", ".thumbnails"],
        standard_dirs_exist=["DCIM"],
    )
    r = simulate_listing(h, ROOT + "/Pictures")
    failures += not expect("H hidden-only folder reports empty honestly", r["diagnostic"] == "empty", guest_view(r))

    print()
    if failures:
        print(f"DEVICE SIMULATION: {failures} FAILURES")
        raise SystemExit(1)
    print("DEVICE SIMULATION: ALL INVARIANTS HOLD — no dead-end states remain")


if __name__ == "__main__":
    run()
