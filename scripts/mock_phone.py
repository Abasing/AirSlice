#!/usr/bin/env python3
"""Mock AirSlice phone server: serves the guest web UI assets plus the API
endpoints the guest app.js consumes, so reference screenshots can be taken
in a browser without an Android device.

Run:  python3 scripts/mock_phone.py <repo-root> [port]
Then: http://127.0.0.1:<port>/
"""
import io
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import urlparse, parse_qs, unquote

REPO = Path(sys.argv[1]).resolve() if len(sys.argv) > 1 else Path.cwd()
WEB = REPO / "app" / "src/main/assets/web"
PORT = int(sys.argv[2]) if len(sys.argv) > 2 else 8099

# Fake device storage tree.
FOLDERS = [
    {"name": "DCIM/Camera", "label": "Camera", "images": 12, "videos": 4},
    {"name": "Movies", "label": "Movies", "videos": 6, "images": 0},
    {"name": "Music", "label": "Music", "audio": 18},
    {"name": "Pictures/Screenshots", "label": "Screenshots", "images": 9, "videos": 0},
    {"name": "Download", "label": "Download", "files": 7},
    {"name": "Documents", "label": "Documents", "files": 5},
]


def items_for(path: str):
    """Directory listing for /api/files (NDJSON records)."""
    if path in ("", "/"):
        entries = []
        for f in FOLDERS:
            entries.append({
                "name": f["label"],
                "path": "/" + f["name"],
                "isDirectory": True,
                "sizeBytes": 0,
                "formattedSize": "",
                "formattedDate": "2026-12-31 09:14",
                "mimeType": "directory",
                "isMediaImage": False,
                "isMediaVideo": False,
                "dirPath": "/" + f["name"],
            })
        return entries
    # A folder with mixed media children.
    base = path.rstrip("/")
    entries = []
    for i in range(6):
        is_vid = i % 3 == 2
        name = f"{ 'Video' if is_vid else 'Photo' }_{i+1:02d}.{ 'mp4' if is_vid else 'jpg' }"
        entries.append({
            "name": name,
            "path": f"{base}/{name}",
            "isDirectory": False,
            "sizeBytes": (24 if is_vid else 4) * 1024 * 1024 + i * 1337,
            "formattedSize": f"{24 if is_vid else 4}.{i} MB",
            "formattedDate": f"2026-12-30 1{i}:2{i%9}",
            "mimeType": "video/mp4" if is_vid else "image/jpeg",
            "isMediaImage": not is_vid,
            "isMediaVideo": is_vid,
            "dirPath": base,
        })
    for sub in ("Alarms", "com.android.settings"):
        entries.append({
            "name": sub,
            "path": f"{base}/{sub}",
            "isDirectory": True,
            "sizeBytes": 0,
            "formattedSize": "",
            "formattedDate": "2026-12-28 08:00",
            "mimeType": "directory",
            "isMediaImage": False,
            "isMediaVideo": False,
            "dirPath": f"{base}/{sub}",
        })
    return entries


def folder_header(path: str):
    header = {
        "header": True,
        "folderName": "Device storage" if path in ("", "/") else Path(path).name,
        "currentPath": path,
        "parentPath": None if path in ("", "/") else str(Path(path).parent if Path(path).parent != Path("/") else "/"),
        "totalItems": len(items_for(path)),
    }
    return header


def thumbnail_png():
    try:
        from PIL import Image, ImageDraw
        img = Image.new("RGB", (320, 180), (28, 44, 60))
        d = ImageDraw.Draw(img)
        d.ellipse((110, 50, 210, 130), fill=(90, 160, 220))
        buf = io.BytesIO()
        img.save(buf, "PNG")
        return buf.getvalue()
    except Exception:
        # 1x1 png fallback.
        return bytes.fromhex(
            "89504e470d0a1a0a0000000d4948445200000001000000010806000000"
            "1f15c4890000000d49444154789c626001000000ffff03000006000557"
            "bfabd40000000049454e44ae426082"
        )


import threading
MOCK_STATE = {"camera": "front", "mirror": False, "streaming": False, "torch": False}

def frame_jpeg(index: int, mirror: bool) -> bytes:
    """Rotating test-pattern frame so the guest preview visibly moves."""
    from PIL import Image, ImageDraw
    img = Image.new("RGB", (640, 480), (12, 14, 18))
    d = ImageDraw.Draw(img)
    colors = [(230, 60, 60), (60, 200, 90), (70, 110, 230)]
    c = colors[(index // 15) % 3]
    band = (index % 15) * 640 // 15
    d.rectangle((0, 0, 640, 480), fill=(20, 22, 30))
    for y in range(0, 480, 40):
        d.line((0, y, 640, y), fill=(34, 38, 50))
    d.ellipse((band % 700 - 60, 140, band % 700 + 100, 340), fill=c)
    d.text((16, 16), f"MOCK CAM {index}", fill=(240, 240, 240))
    if mirror:
        img = img.transpose(Image.FLIP_LEFT_RIGHT)
    buf = io.BytesIO()
    img.save(buf, "JPEG", quality=72)
    return buf.getvalue()


class Handler(BaseHTTPRequestHandler):
    def log_message(self, *a):  # keep CI/sandbox output tidy
        pass

    def _send(self, status, ctype, body, extra=None):
        self.send_response(status)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        for k, v in (extra or {}).items():
            self.send_header(k, v)
        self.end_headers()
        self.wfile.write(body)

    def _json(self, obj, status=200):
        self._send(status, "application/json", json.dumps(obj).encode())

    def do_GET(self):
        parsed = urlparse(self.path)
        route = parsed.path
        qs = parse_qs(parsed.query)
        if route == "/api/server-info":
            self._json({
                "connectionMode": "WIFI_ROUTER",
                "deviceName": "SM-S908U1",
                "requirePin": False,
                "authenticated": True,
                "language": "en",
                "isRtl": False,
                "uploadAllowed": True,
                "uploadTrusted": True,
                "cameraAvailable": True,
                "platform": "android",
            })
        elif route == "/api/files":
            path = unquote(qs.get("path", ["/"])[0])
            out = [json.dumps(folder_header(path))]
            for item in items_for(path):
                out.append(json.dumps(item))
            out.append(json.dumps({"done": True}))
            self._send(200, "application/x-ndjson", ("\n".join(out) + "\n").encode())
        elif route == "/api/storage":
            self._json({
                "formattedFree": "81.6GB",
                "formattedTotal": "461.6GB",
                "usedPercentage": 82.0,
            })
        elif route == "/api/camera/info":
            self._json({
                "active": True,
                "deviceName": "SM-S908U1",
                "cameras": ["front", "back"],
                "camera": MOCK_STATE["camera"],
                "torchAvailable": True,
                "torch": MOCK_STATE["torch"],
                "guestMirror": MOCK_STATE["mirror"],
                "streamingToGuest": MOCK_STATE["streaming"],
                "rotation": 0,
                "profiles": [{"id": "480p30", "label": "480p", "width": 640, "height": 480, "fps": 30}],
                "qualities": [{"id": "balanced", "label": "Balanced"}],
            })
        elif route == "/api/camera/stream":
            self._send_mjpeg()
        elif route == "/api/camera/switch" and self.command == "POST":
            MOCK_STATE["camera"] = "back" if MOCK_STATE["camera"] == "front" else "front"
            self._json({"success": True, "camera": MOCK_STATE["camera"]})
        elif route == "/api/camera/guest-mirror" and self.command == "POST":
            MOCK_STATE["mirror"] = parse_qs(parsed.query).get("mirror", ["true"])[0].lower() == "true"
            self._json({"success": True, "mirror": MOCK_STATE["mirror"]})
        elif route == "/api/camera/torch" and self.command == "POST":
            MOCK_STATE["torch"] = parse_qs(parsed.query).get("on", ["false"])[0].lower() == "true"
            self._json({"success": True, "torch": MOCK_STATE["torch"]})
        elif route == "/api/thumbnail":
            self._send(200, "image/png", thumbnail_png())
        elif route in ("/api/download", "/api/stream", "/api/view"):
            self._send(200, "application/octet-stream", b"\x00" * 64)
        elif route == "/api/media-info":
            self._json({"durationMs": 125000, "positionMs": 0, "playing": False,
                        "tracks": [], "subtitles": []})
        elif route.startswith("/api/"):
            self._json({"error": "not implemented"}, 404)
        else:
            # Static assets from the guest web directory.
            rel = route.lstrip("/") or "index.html"
            file = WEB / rel
            if not file.is_file():
                file = WEB / "index.html"
            ctype = {
                ".html": "text/html", ".css": "text/css", ".js": "application/javascript",
                ".png": "image/png", ".svg": "image/svg+xml", ".ico": "image/x-icon",
            }.get(file.suffix, "application/octet-stream")
            self._send(200, ctype, file.read_bytes())

    def _send_mjpeg(self):
        self.send_response(200)
        self.send_header("Content-Type", "multipart/x-mixed-replace; boundary=airslicecam")
        self.send_header("Cache-Control", "no-cache, no-store")
        self.send_header("Connection", "close")
        self.end_headers()
        MOCK_STATE["streaming"] = True
        boundary = b"--airslicecam\r\nContent-Type: image/jpeg\r\nContent-Length: "
        try:
            i = 0
            while True:
                frame = frame_jpeg(i, MOCK_STATE["mirror"])
                self.wfile.write(boundary + str(len(frame)).encode() + b"\r\n\r\n")
                self.wfile.write(frame)
                self.wfile.write(b"\r\n")
                self.wfile.flush()
                i += 1
                time.sleep(1 / 15)
        except (BrokenPipeError, ConnectionResetError, OSError):
            MOCK_STATE["streaming"] = False

    def do_POST(self):
        parsed = urlparse(self.path)
        route = parsed.path
        query = parse_qs(parsed.query)
        if route == "/api/login":
            self._json({"success": True}, 200)
        elif route == "/api/upload-request":
            self._json({"uploadId": "mock-1", "accepted": True})
        elif route == "/api/camera/switch":
            MOCK_STATE["camera"] = "back" if MOCK_STATE["camera"] == "front" else "front"
            self._json({"success": True, "camera": MOCK_STATE["camera"]})
        elif route == "/api/camera/guest-mirror":
            MOCK_STATE["mirror"] = query.get("mirror", ["true"])[0].lower() == "true"
            self._json({"success": True, "mirror": MOCK_STATE["mirror"]})
        elif route == "/api/camera/torch":
            MOCK_STATE["torch"] = query.get("on", ["false"])[0].lower() == "true"
            self._json({"success": True, "torch": MOCK_STATE["torch"]})
        else:
            self._json({"ok": True})


if __name__ == "__main__":
    server = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    print(f"mock phone at http://127.0.0.1:{PORT}/")
    server.serve_forever()
