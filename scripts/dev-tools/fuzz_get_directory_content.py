#!/usr/bin/env python3
"""
Fuzz simulation of FileManager.getDirectoryContent (exact port of the Kotlin
decision tree) to find every input combination that renders the guest's
dead-end screens.

Guest UI mapping (from app.js renderGrid + permissionLimitedCardHtml):
  items>0, limited=False            -> file cards            (GOOD)
  items>0, limited=True             -> cards + warning        (recoverable)
  items=0, limited=True             -> explainer card + Retry (recoverable)
  items=0, limited=False, root      -> "This folder is empty" (DEAD END #1)
  items=0, limited=False, non-root  -> "This folder is empty" (legit empty dir)
  401                               -> PIN modal
  403                               -> problem card
"""
import itertools
import json

STANDARD_DIRS = ["DCIM", "Download", "Documents", "Movies", "Music", "Pictures",
                 "Recordings", "Alarms", "Audiobooks", "Notifications", "Podcasts",
                 "Ringtones", "Android"]


def get_directory_content(raw_listing, granted, scope_active, shared_dirs_visible,
                          target_exists, is_root_requested, on_real_phone=True):
    """
    Exact port. Arguments:
      raw_listing         : None (denied) | [] | [names...]
      granted             : hasFullStorageAccess()
      scope_active        : sharedFolders non-empty
      shared_dirs_visible : whether each shared folder path exists+isDirectory
      target_exists       : dir.exists() && isDirectory
      is_root_requested   : guest asked for root (canonical match)
    """
    items = []
    dir_exists = target_exists

    # 1. direct scan — attempted unconditionally
    if raw_listing is not None:
        items = [n for n in raw_listing if not n.startswith(".")]

    scan_denied = raw_listing is None

    # 2. MediaStore when scan denied or empty
    used_media_store = False
    if not items:
        # With granted=True, MediaStore always knows something on a real phone.
        # With granted=False, the app sees only its own indexed media (often none).
        media_items = (["DCIM", "Download", "Movies", "Pictures"]
                       if (on_real_phone and (granted or True)) else [])
        # Samsung quirk: MediaStore query itself can fail without read access
        if not granted and not on_real_phone:
            media_items = []
        used_media_store = bool(media_items)
        items = list(media_items)

    # 3. root fallback
    used_root_fallback = False
    if not items and is_root_requested:
        if on_real_phone:
            items = [d for d in STANDARD_DIRS if d in ("DCIM", "Download", "Android")]
        else:
            items = []
        used_root_fallback = bool(items)

    # 4. diagnostic + limited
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
               or (is_root_requested and not items)
               or ((not granted) and bool(items) and diagnostic != "ok"))

    # 5. scope filtering at root
    if is_root_requested and scope_active:
        scoped = []
        if shared_dirs_visible:
            scoped = ["SharedFolder"]  # metadata only
        items = scoped
        limited = not scoped

    final = ("scope_invalid" if (is_root_requested and scope_active and not items)
             else "scope_ok" if (is_root_requested and scope_active) else diagnostic)

    return {"items": items, "limited": limited, "diagnostic": final,
            "granted": granted}


def screen_for(result, is_root):
    if result["items"]:
        return "CARDS" + ("+WARNING" if result["limited"] else "")
    if result["limited"]:
        return "EXPLAINER(recoverable)"
    if is_root:
        return "*** THIS FOLDER IS EMPTY (dead end) ***"
    return "empty folder (legit for a real empty dir)"


# ---- enumerate all input combinations --------------------------------------
raws = {
    "null_denied": None,
    "empty_array": [],
    "listing_ok": ["DCIM", "Download", ".thumbnails", "Movies"],
}
grants = [True, False]
scopes = [(False, False), (True, False), (True, True)]  # (active, visible)
exists = [True, False]
roots = [True, False]
phones = [True, False]

dead_ends = []
for (rname, raw), granted, (scope_active, scoped_visible), exists_, is_root, phone in itertools.product(
        raws.items(), grants, scopes, exists, roots, phones):
    res = get_directory_content(raw, granted, scope_active, scoped_visible,
                                exists_, is_root, phone)
    scr = screen_for(res, is_root)
    if "THIS FOLDER IS EMPTY" in scr:
        dead_ends.append((rname, granted, scope_active, scoped_visible, exists_, is_root, phone, res))

print(f"Total dead-end combos at ROOT: {len(dead_ends)}")
for d in dead_ends:
    print(" raw=%s granted=%s scope=%s/%s exists=%s phone=%s -> %s" % d[:7])
