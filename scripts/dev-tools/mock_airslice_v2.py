#!/usr/bin/env python3
"""AirSlice mock v2 — faithful to LocalServerEngine after the dev-25 fixes.

Simulates the FULL guest-facing surface so the real web assets can be driven
in a headless browser:
  /api/server-info    requirePin / allowUploads flags (env-switchable)
  /auth/check-approval  PIN-off cookie handshake + 1-Tap approval polling
  /api/login          idempotent re-pairing (valid cookie => success without PIN)
  /api/storage        session-gated storage stats
  /api/files          NDJSON listing incl. Arabic/emoji filenames
  /api/search         NDJSON search
  /api/view           session-gated full image: resolves the requested
                      path against the shared inventory (403 outside
                      root, 404 unknown) and serves THAT file's bytes —
                      same contract as the engine's /api/view
  /api/thumbnail      session-gated, per-path thumbnail bytes
  /api/download       session-gated single-file download (engine route:
                      boundary 403 / missing 404 / real bytes with a
                      Content-Disposition attachment)
  /api/stream         session-gated video stream of the MP4 fixture with
                      byte-Range support (200 full / 206 partial /
                      416 unsatisfiable) like VideoStreamDataSource
  /api/media-info     session-gated track inventory JSON in the exact
                      shape the byte-level MP4 analyzer reports
  /download-zip (+ /api/zip alias)  session-gated ZIP of selected
                      paths or a whole folder — real zip bytes
  /api/upload-request + /api/upload-status + /api/upload  (hyphenated
                      routes — byte-identical to LocalServerEngine's real
                      registration; a guest upload is refused until the
                      host approves, and one approval is consumed by one
                      upload, exactly like consumeIfApproved())
  /mock/approve + /mock/deny   TEST-ONLY host stand-in (the phone's live
                      approval card): flip a pending request by id
Env: MOCK_PORT, MOCK_PIN=on|off, MOCK_UPLOADS=on|off, MOCK_LANG=en|ar,
     MOCK_HOST (cookies ignore ports, so parallel instances that must not
     share the browser's cookie jar bind distinct hosts, e.g. 127.0.0.2)
"""
import io
import json
import os
import pathlib
import re
import sys
import uuid
import zipfile
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import urlparse, parse_qs, quote

REPO = os.environ.get("AIRSLICE_REPO", "/home/z/my-project/AirSlice")
WEB = os.path.join(REPO, "app/src/main/assets/web")
PORT = int(os.environ.get("MOCK_PORT", "8778"))
REQUIRE_PIN = os.environ.get("MOCK_PIN", "on") == "on"
ALLOW_UPLOADS = os.environ.get("MOCK_UPLOADS", "off") == "off" and False or os.environ.get("MOCK_UPLOADS", "off") == "on"

SESSION_TOKEN = uuid.uuid4().hex[:16]
DEVICE_TOKEN = uuid.uuid4().hex  # remembered-device credential (Task 5.3)
VALID_COOKIES = set()
UPLOAD_REQUESTS = {}
TRUSTED_IPS = set()
SIM_LIMIT = os.environ.get("MOCK_LIMIT", "off") in ("on", "strict")   # DEVICE_LIMIT simulation
SIM_BLOCK = os.environ.get("MOCK_BLOCK", "off") == "on"   # DEVICE_BLOCKED simulation
import mimetypes

ROOT = "/storage/emulated/0"
HOST = os.environ.get("MOCK_HOST", "127.0.0.1")  # distinct hosts get distinct cookie jars
LANG = os.environ.get("MOCK_LANG", "en")          # host language preference
IS_RTL = LANG == "ar"


def item(name, rel, is_dir=False, size=0, video=False, image=False):
    return {
        "name": name, "path": ROOT + rel, "isDirectory": is_dir,
        "sizeBytes": size, "formattedSize": "Folder" if is_dir else f"{size} B",
        "lastModified": 1735689600000, "formattedDate": "2025-01-01 10:00",
        "lastAccessedMillis": 1735689600000, "formattedAccessDate": "2025-01-01 10:00",
        "mimeType": "video/mp4" if video else ("image/jpeg" if image else ""),
        "isMediaImage": image, "isMediaVideo": video,
    }


FOLDERS = [
    item("DCIM", "/DCIM", is_dir=True),
    item("Download", "/Download", is_dir=True),
    item("Movies", "/Movies", is_dir=True),
    item("Screenshots", "/Screenshots", is_dir=True),
    item("مجلدات-الصور", "/مجلدات-الصور", is_dir=True),
]
FILES = [
    item("Big Buck Bunny.mp4", "/Movies/Big Buck Bunny.mp4", size=1580036608, video=True),
    item("S徒 IMG_2026.jpg", "/DCIM/IMG_2026.jpg", size=2411520, image=True),
    item("IMG_2027.jpg", "/DCIM/IMG_2027.jpg", size=1811520, image=True),
    item("IMG_2028.jpg", "/DCIM/IMG_2028.jpg", size=2211520, image=True),
    item("song.mp3", "/Music/song.mp3", size=4211520),
    item(".notes.txt", "/Documents/report.txt", size=42),
]


def find_file(path):
    """Engine-style resolveWithinStorageRoot for the fixed inventory."""
    if not path or not path.startswith(ROOT):
        return None
    for f in FILES:
        if f["path"] == path:
            return f
    return None


def media_bytes_for(path):
    """Deterministic per-path image bytes so lightbox navigation really
    swaps content between neighbours (full_N.jpg pool)."""
    media = pathlib.Path(os.path.join(REPO, "scripts", "dev-tools", "mock_media"))
    fulls = sorted(media.glob("full_*.jpg"))
    if not fulls:
        return None
    image_paths = [f["path"] for f in FILES if f.get("isMediaImage")]
    if path in image_paths:
        pos = image_paths.index(path)
    else:
        pos = sum(ord(c) for c in path) % max(len(image_paths), 1)
    return fulls[pos % len(fulls)].read_bytes()


def video_bytes_for(path):
    """Stream bytes for a known video entry (the tiny dual-audio MP4)."""
    entry = find_file(path)
    if entry is None or not entry.get("isMediaVideo"):
        return None
    mp4 = pathlib.Path(os.path.join(REPO, "scripts", "dev-tools", "mock_media", "bunny.mp4"))
    return mp4.read_bytes() if mp4.exists() else b"mock-mp4"


def header_for(path, total, limited=False, diag="ok"):
    return {
        "header": True, "currentPath": path or ROOT,
        "parentPath": ROOT if (path and path != ROOT) else None,
        "folderName": "Internal Storage" if not path else (path.rsplit("/", 1)[-1] or "Storage"),
        "totalItems": total, "permissionLimited": limited, "diagnostic": diag,
        "storageAccessGranted": True, "sharedFolderCount": 0,
    }


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        pass

    @property
    def client_ip(self):
        return self.client_address[0]

    def cookie_token(self):
        raw = self.headers.get("Cookie", "")
        for part in raw.split(";"):
            k, _, v = part.strip().partition("=")
            if k == "airslice_session":
                return v
        return None

    def device_token(self):
        raw = self.headers.get("Cookie", "")
        for part in raw.split(";"):
            k, _, v = part.strip().partition("=")
            if k == "airslice_device":
                return v
        return None

    def authenticated(self):
        if not REQUIRE_PIN:
            return True
        tok = self.cookie_token()
        return bool(tok and tok in VALID_COOKIES)

    def _ndjson(self, records, code=200):
        body = ("\n".join(json.dumps(r, separators=(",", ":")) for r in records) + "\n").encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/x-ndjson; charset=UTF-8")
        self.send_header("Cache-Control", "no-cache, no-store, must-revalidate, max-age=0")
        self.send_header("Connection", "close")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _json(self, obj, code=200, set_cookie=False, set_device=False):
        body = json.dumps(obj).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=UTF-8")
        self.send_header("Content-Length", str(len(body)))
        if set_cookie:
            self.send_header("Set-Cookie", f"airslice_session={SESSION_TOKEN}; Path=/; SameSite=Lax")
        if set_device:
            self.send_header("Set-Cookie", f"airslice_device={DEVICE_TOKEN}; Path=/; SameSite=Lax; Max-Age=31536000")
        self.end_headers()
        self.wfile.write(body)

    def do_POST(self):
        parsed = urlparse(self.path)
        path, qs = parsed.path, parse_qs(parsed.query)

        if path == "/api/login":
            # Strict mode (MOCK_LIMIT=strict) also refuses loopback so the
            # rejection card can be exercised from a local browser; the real
            # engine always trusts its own preview.
            if SIM_LIMIT and (os.environ.get("MOCK_LIMIT") == "strict"
                              or self.client_ip not in ("127.0.0.1", "::1")):
                return self._json({
                    "success": False, "code": "DEVICE_LIMIT",
                    "error": "The host's guest limit is reached — disconnect a device and try again",
                }, 403)
            if self.authenticated():
                return self._json({"success": True, "message": "Already paired"}, set_cookie=True, set_device=True)
            length = int(self.headers.get("Content-Length", 0) or 0)
            body = self.rfile.read(length).decode() if length else ""
            pin = parse_qs(body).get("pin", [""])[0]
            if pin == "1234":
                VALID_COOKIES.add(SESSION_TOKEN)
                return self._json({"success": True, "message": "Pairing successful"}, set_cookie=True, set_device=True)
            return self._json({"success": False, "error": "Invalid 4-digit PIN code"}, 401)

        if path == "/auth/resume":
            # Remembered-device resume (Task 5.3): device cookie => session.
            if self.device_token() == DEVICE_TOKEN:
                VALID_COOKIES.add(SESSION_TOKEN)
                return self._json({"success": True, "resumed": True}, set_cookie=True)
            return self._json({"success": False, "error": "No remembered session for this device — pair again"}, 401)

        if path == "/auth/request-approval":
            rid = uuid.uuid4().hex[:12]
            UPLOAD_REQUESTS[rid] = {"ip": self.client_ip, "status": "PENDING", "kind": "conn"}
            return self._json({"success": True, "requestId": rid})

        if path == "/api/upload-request":
            if not ALLOW_UPLOADS:
                return self._json({"success": False, "error": "The host is not accepting files"}, 403)
            rid = uuid.uuid4().hex[:12]
            if self.client_ip in TRUSTED_IPS:
                # Host hand-picked senders skip the per-file approval tap,
                # mirroring the engine's allowedSenders fast path.
                UPLOAD_REQUESTS[rid] = {"ip": self.client_ip, "status": "APPROVED"}
            else:
                UPLOAD_REQUESTS[rid] = {"ip": self.client_ip, "status": "PENDING"}
            return self._json({"success": True, "requestId": rid})

        if path == "/mock/approve" or path == "/mock/deny":
            # Host-simulation backdoor for browser tests: the real approval
            # happens on the phone's live card, which the mock has no UI for.
            rid = qs.get("requestId", [None])[0]
            if rid in UPLOAD_REQUESTS:
                UPLOAD_REQUESTS[rid]["status"] = "APPROVED" if path == "/mock/approve" else "DENIED"
                return self._json({"success": True, "status": UPLOAD_REQUESTS[rid]["status"]})
            return self._json({"success": False, "error": "unknown requestId"}, 404)

        if path == "/api/upload":
            if not ALLOW_UPLOADS:
                return self._json({"success": False, "error": "The host is not accepting files from guests"}, 403)
            rid = qs.get("requestId", [None])[0]
            approved = self.client_ip in TRUSTED_IPS or (
                rid and UPLOAD_REQUESTS.get(rid, {}).get("ip") == self.client_ip
                and UPLOAD_REQUESTS[rid]["status"] == "APPROVED")
            if not approved:
                return self._json({"success": False, "error": "Upload was not approved by the host"}, 403)
            length = int(self.headers.get("Content-Length", 0) or 0)
            self.rfile.read(length)
            if rid in UPLOAD_REQUESTS:
                del UPLOAD_REQUESTS[rid]  # one approval = one transfer (consumeIfApproved)
            return self._json({"success": True, "bytes": length})

        self._json({"success": False, "error": "not found"}, 404)

    def serve_asset(self, relpath):
        f = pathlib.Path(WEB) / relpath
        if not f.is_file():
            return self._json({"success": False, "error": "Asset missing"}, 404)
        ctype = mimetypes.guess_type(str(f))[0] or "application/octet-stream"
        if relpath.endswith((".js", ".css", ".html")):
            ctype += "; charset=UTF-8"
        body = f.read_bytes()
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.send_header("Cache-Control", "no-cache" if relpath.endswith((".html", ".js", ".css")) else "public, max-age=86400")
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        parsed = urlparse(self.path)
        path, qs = parsed.path, parse_qs(parsed.query)

        if path in ("/", "/index.html"):
            return self.serve_asset("index.html")
        if path == "/app.js":
            return self.serve_asset("app.js")
        if path == "/style.css":
            return self.serve_asset("style.css")
        if path == "/favicon.png":
            return self.serve_asset("favicon.png")
        if path == "/apple-touch-icon.png":
            return self.serve_asset("apple-touch-icon.png")
        if path == "/icon-192.png":
            return self.serve_asset("icon-192.png")
        if path == "/api/view":
            # Engine contract: session-gated, path resolved within the
            # storage boundary, the requested file's own bytes come back.
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            req = qs.get("path", [None])[0]
            if not req:
                return self._json({"success": False, "error": "Missing path"}, 404)
            entry = find_file(req)
            if entry is None:
                if not req.startswith(ROOT):
                    return self._json({"success": False, "error": "Requested path is outside the shared storage boundary"}, 403)
                return self._json({"success": False, "error": "File not found or unreadable"}, 404)
            body = media_bytes_for(req)
            if body is None:
                return self._json({"success": False, "error": "No media"}, 404)
            self.send_response(200)
            self.send_header("Content-Type", entry.get("mimeType") or "image/jpeg")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return

        if path == "/api/thumbnail":
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            req = qs.get("path", [None])[0]
            if req and find_file(req) is None and not req.startswith(ROOT):
                return self._json({"success": False, "error": "Requested path is outside the shared storage boundary"}, 403)
            body = media_bytes_for(req) if req else None
            if body is None:
                media = pathlib.Path(os.path.join(REPO, "scripts", "dev-tools", "mock_media"))
                imgs = sorted(media.glob("*.jpg")) or sorted(media.glob("*.png"))
                body = imgs[0].read_bytes() if imgs else None
            if body is None:
                return self._json({"success": False, "error": "No thumbnail"}, 404)
            self.send_response(200)
            self.send_header("Content-Type", "image/jpeg")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return

        if path == "/api/server-info":
            return self._json({
                "connectionMode": "WIFI_ROUTER", "deviceName": "SM-S918B",
                "requirePin": REQUIRE_PIN, "authenticated": True,
                "language": LANG, "isRtl": IS_RTL, "uploadAllowed": ALLOW_UPLOADS,
            })

        if path == "/auth/check-approval":
            if not REQUIRE_PIN:
                VALID_COOKIES.add(SESSION_TOKEN)
                return self._json({"status": "APPROVED", "requirePin": False}, set_cookie=True)
            rid = qs.get("requestId", [None])[0]
            st = UPLOAD_REQUESTS.get(rid, {}).get("status", "DENIED") if rid else "DENIED"
            if st == "APPROVED":
                VALID_COOKIES.add(SESSION_TOKEN)
                return self._json({"status": "APPROVED"}, set_cookie=True)
            return self._json({"status": st})

        if path == "/api/upload-status":
            rid = qs.get("requestId", [None])[0]
            st = UPLOAD_REQUESTS.get(rid, {}).get("status", "DENIED") if rid else "DENIED"
            return self._json({"status": st})

        if path == "/api/storage":
            if SIM_BLOCK:
                return self._json({
                    "success": False, "code": "DEVICE_BLOCKED",
                    "error": "This device has been blocked by the host",
                }, 403)
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            return self._json({"formattedFree": "20.4 GB", "formattedTotal": "64 GB", "usedPercentage": 68})

        if path == "/api/files":
            if SIM_BLOCK:
                return self._json({
                    "success": False, "code": "DEVICE_BLOCKED",
                    "error": "This device has been blocked by the host",
                }, 403)
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            p = qs.get("path", [None])[0]
            if p and p != ROOT and not p.startswith(ROOT + "/"):
                return self._json({"success": False, "error": "outside boundary"}, 403)
            if p in (None, "", ROOT):
                return self._ndjson([header_for(ROOT, len(FOLDERS))] + FOLDERS +
                                    [{"done": True, "totalItems": len(FOLDERS)}])
            if p == ROOT + "/EmptyFolder":
                return self._ndjson([header_for(p, 0, diag="empty")] + [{"done": True, "totalItems": 0}])
            matches = [f for f in FILES if f["path"].startswith(p + "/") and "/" not in f["path"][len(p) + 1:]]
            return self._ndjson([header_for(p, len(matches))] + matches +
                                [{"done": True, "totalItems": len(matches)}])

        if path == "/api/search":
            q = (qs.get("q", [""])[0] or "").lower()
            mtype = (qs.get("type", [""])[0] or "").lower()
            out = []
            for f in FILES:
                if q and q not in f["name"].lower():
                    continue
                if mtype == "video" and not f["isMediaVideo"]:
                    continue
                if mtype == "photo" and not f["isMediaImage"]:
                    continue
                # Search results carry dirPath (FileManager.itemToJson) —
                # the card renders the containing folder as a location line.
                hit = dict(f)
                hit["dirPath"] = f["path"].rsplit("/", 1)[0]
                out.append(hit)
            return self._ndjson([{"header": True, "query": q or None, "type": mtype or None, "basePath": ROOT}] +
                                out + [{"done": True, "scannedDirs": 3, "matched": len(out)}])

        if path.startswith("/api/thumbnail"):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return

        if path == "/api/clipboard/status":
            return self._json({"mode": "OFF", "latestId": None})

        if path == "/download-zip" or path == "/api/zip":
            # Batch/folder ZIP download (engine route /download-zip with a
            # legacy /api/zip alias). Session-gated, repeated `paths` params,
            # response is a real streamed ZIP attachment.
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            media = pathlib.Path(os.path.join(REPO, "scripts", "dev-tools", "mock_media"))
            imgs = sorted(media.glob("*.jpg")) or sorted(media.glob("*.png"))
            sample = imgs[0].read_bytes() if imgs else b"mock"
            buf = io.BytesIO()
            entries = 0
            wanted = qs.get("paths", [])
            with zipfile.ZipFile(buf, "w", zipfile.ZIP_STORED) as z:
                for p in wanted:
                    if not p.startswith(ROOT):
                        continue
                    rel = p[len(ROOT):].lstrip("/")
                    for f in FILES:
                        if f["path"] == p:
                            z.writestr(rel, sample)
                            entries += 1
                    for folder in FOLDERS:
                        if folder["path"] == p:
                            prefix = p + "/"
                            for f in FILES:
                                if f["path"].startswith(prefix):
                                    z.writestr(f["path"][len(ROOT):].lstrip("/"), sample)
                                    entries += 1
            data = buf.getvalue()
            self.send_response(200)
            self.send_header("Content-Type", "application/zip")
            self.send_header("Content-Disposition", 'attachment; filename="AirSlice.zip"')
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
            return

        if path == "/api/download":
            # Engine route: session-gated single-file download; boundary
            # escape => 403, unknown => 404, else real bytes as attachment.
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            req = qs.get("path", [None])[0]
            if not req:
                return self._json({"success": False, "error": "Missing path"}, 404)
            entry = find_file(req)
            if entry is None:
                if not req.startswith(ROOT):
                    return self._json({"success": False, "error": "Requested path is outside the shared storage boundary"}, 403)
                return self._json({"success": False, "error": "File not found or unreadable"}, 404)
            body = media_bytes_for(req)
            if body is None:
                body = ("mock-bytes-for-" + entry["name"]).encode()
            mime = entry.get("mimeType") or "application/octet-stream"
            # RFC 5987 dual form like the engine (zip + file responses):
            # ASCII fallback + UTF-8 percent-encoded filename*.
            ascii_name = entry["name"].encode("ascii", "ignore").decode().strip() or "download"
            self.send_response(200)
            self.send_header("Content-Type", mime)
            self.send_header("Content-Disposition", f'attachment; filename="{ascii_name}"; filename*=UTF-8\'\'{quote(entry["name"])}')
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return

        if path == "/api/stream":
            # Engine route: session-gated video streaming with byte-Range.
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            req = qs.get("path", [None])[0]
            if not req:
                return self._json({"success": False, "error": "Missing path"}, 404)
            entry = find_file(req)
            if entry is None:
                if not req.startswith(ROOT):
                    return self._json({"success": False, "error": "Requested path is outside the shared storage boundary"}, 403)
                return self._json({"success": False, "error": "Video file not found or unreadable"}, 404)
            body = video_bytes_for(req)
            if body is None:
                return self._json({"success": False, "error": "Video file not found or unreadable"}, 404)
            total = len(body)
            rng = self.headers.get("Range")
            if rng:
                m = re.match(r"bytes=(\d*)-(\d*)$", rng.strip())
                if not m or (m.group(1) == "" and m.group(2) == ""):
                    self.send_response(416)
                    self.send_header("Content-Range", f"bytes */{total}")
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                    return
                start_s, end_s = m.group(1), m.group(2)
                if start_s == "":
                    # suffix range: last N bytes
                    start = max(0, total - int(end_s))
                    end = total - 1
                else:
                    start = int(start_s)
                    end = min(int(end_s), total - 1) if end_s else total - 1
                if start > end or start >= total:
                    self.send_response(416)
                    self.send_header("Content-Range", f"bytes */{total}")
                    self.send_header("Content-Length", "0")
                    self.end_headers()
                    return
                chunk = body[start:end + 1]
                self.send_response(206)
                self.send_header("Accept-Ranges", "bytes")
                self.send_header("Content-Range", f"bytes {start}-{end}/{total}")
                self.send_header("Content-Length", str(len(chunk)))
                self.end_headers()
                self.wfile.write(chunk)
                return
            self.send_response(200)
            self.send_header("Accept-Ranges", "bytes")
            self.send_header("Content-Type", entry.get("mimeType") or "video/mp4")
            self.send_header("Content-Length", str(total))
            self.end_headers()
            self.wfile.write(body)
            return

        if path == "/api/media-info":
            # Engine route: byte-level MP4 analyzer output for MP4 files;
            # other containers fall back to {"container":"other"}.
            if not self.authenticated():
                return self._json({"success": False, "error": "Authentication required"}, 401)
            req = qs.get("path", [None])[0]
            entry = find_file(req) if req else None
            if entry is None:
                if req and not req.startswith(ROOT):
                    return self._json({"success": False, "error": "Requested path is outside the shared storage boundary"}, 403)
                return self._json({"success": False, "error": "File not found or unreadable"}, 404)
            if entry.get("isMediaVideo"):
                mp4 = pathlib.Path(os.path.join(REPO, "scripts", "dev-tools", "mock_media", "bunny.mp4"))
                if not mp4.exists():
                    return self._json({"container": "other"})
                return self._json({
                    "container": "mp4", "switchable": True,
                    "audioTracks": [
                        {"index": 0, "trackId": 1, "codec": "mp4a", "language": "und", "channels": 1},
                        {"index": 1, "trackId": 2, "codec": "mp4a", "language": "und", "channels": 1},
                    ],
                    "video": {"codec": "avc1", "width": 160, "height": 90},
                })
            return self._json({"container": "other"})

        # Static assets
        rel = path.lstrip("/") or "index.html"
        full = os.path.normpath(os.path.join(WEB, rel))
        if not full.startswith(WEB) or not os.path.isfile(full):
            self.send_response(404)
            self.send_header("Content-Length", "0")
            self.end_headers()
            return
        ctype = ("text/html" if full.endswith(".html") else
                 "application/javascript" if full.endswith(".js") else
                 "text/css" if full.endswith(".css") else "application/octet-stream")
        with open(full, "rb") as f:
            body = f.read()
        self.send_response(200)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    print(f"Mock AirSlice v2 on :{PORT} pin={REQUIRE_PIN} uploads={ALLOW_UPLOADS}")
    ThreadingHTTPServer((HOST, PORT), Handler).serve_forever()
