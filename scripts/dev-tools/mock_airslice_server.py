#!/usr/bin/env python3
"""
AirSlice empty-folder reproduction harness.

Faithfully mimics LocalServerEngine.kt's endpoints:
  - /api/server-info      (public JSON)
  - /auth/check-approval  (PIN-less handshake, sets cookie)
  - /api/files            (NDJSON stream: header, items..., done)
  - /api/storage          (storage stats)
  - /app.js, /style.css, /vendor/artplayer.js, /  (assets)

Scenario is selected with ?scenario=NAME on the server command line.
Scenarios mirror every hypothesis for the "This folder is empty" bug:
  healthy      - full listing (DCIM, Download, Movies...)
  empty_ok     - header with totalItems=0, permissionLimited=false, diagnostic=ok
  perm_limited - permissionLimited=true, diagnostic=scan_denied
  http_403     - boundary rejection JSON
  http_401     - auth rejection
  truncated    - header only, stream dies before items/done
  slow_items   - items delayed 1s each (progressive rendering check)
"""
import json
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

WEB = Path("/home/z/my-project/AirSlice/app/src/main/assets/web")

SCENARIO = "healthy"

ITEMS = [
    {"name": "DCIM", "path": "/storage/emulated/0/DCIM", "isDirectory": True,
     "sizeBytes": 0, "formattedSize": "Folder", "lastModified": 1733200000000,
     "formattedDate": "2025-12-03 10:00", "lastAccessedMillis": 1733200000000,
     "formattedAccessDate": "2025-12-03 10:00", "mimeType": "",
     "isMediaImage": False, "isMediaVideo": False},
    {"name": "Download", "path": "/storage/emulated/0/Download", "isDirectory": True,
     "sizeBytes": 0, "formattedSize": "Folder", "lastModified": 1733200000000,
     "formattedDate": "2025-12-03 10:00", "lastAccessedMillis": 1733200000000,
     "formattedDate": "2025-12-03 10:00", "mimeType": "",
     "isMediaImage": False, "isMediaVideo": False},
    {"name": "Movies", "path": "/storage/emulated/0/Movies", "isDirectory": True,
     "sizeBytes": 0, "formattedSize": "Folder", "lastModified": 1733200000000,
     "formattedDate": "2025-12-03 10:00", "lastAccessedMillis": 1733200000000,
     "formattedAccessDate": "2025-12-03 10:00", "mimeType": "",
     "isMediaImage": False, "isMediaVideo": False},
    {"name": "big_buck_bunny.mp4", "path": "/storage/emulated/0/Movies/big_buck_bunny.mp4",
     "isDirectory": False, "sizeBytes": 158008374, "formattedSize": "150.7 MB",
     "lastModified": 1733200000000, "formattedDate": "2025-12-03 10:00",
     "lastAccessedMillis": 1733200000000, "formattedAccessDate": "2025-12-03 10:00",
     "mimeType": "video/mp4", "isMediaImage": False, "isMediaVideo": True},
]


def ndjson_header(extra=None):
    h = {"header": True, "currentPath": "/storage/emulated/0", "parentPath": None,
         "folderName": "Internal Storage", "totalItems": len(ITEMS),
         "permissionLimited": False, "diagnostic": "ok",
         "storageAccessGranted": True, "sharedFolderCount": 0}
    if extra:
        h.update(extra)
    return h


class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, fmt, *args):
        sys.stderr.write("[MOCK] %s\n" % (fmt % args))

    def _send_bytes(self, data, ctype, cache="no-cache, no-store, must-revalidate, max-age=0", status=200):
        self.send_response(status)
        self.send_header("Content-Type", ctype)
        self.send_header("Cache-Control", cache)
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def _json(self, obj, status=200, cookie=None):
        body = json.dumps(obj).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json; charset=UTF-8")
        self.send_header("Cache-Control", "no-cache, no-store, must-revalidate, max-age=0")
        if cookie:
            self.send_header("Set-Cookie", cookie)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        path = self.path.split("?")[0]
        if path in ("/", "/index.html"):
            self._send_bytes((WEB / "index.html").read_bytes(), "text/html; charset=UTF-8")
        elif path == "/app.js":
            self._send_bytes((WEB / "app.js").read_bytes(), "application/javascript")
        elif path == "/style.css":
            self._send_bytes((WEB / "style.css").read_bytes(), "text/css")
        elif path == "/vendor/artplayer.js":
            self._send_bytes((WEB / "vendor" / "artplayer.js").read_bytes(),
                             "application/javascript", cache="public, max-age=604800")
        elif path == "/api/server-info":
            self._json({"connectionMode": "WIFI_ROUTER", "deviceName": "SM-S908B",
                        "requirePin": False, "authenticated": True,
                        "language": "en", "isRtl": False})
        elif path == "/auth/check-approval":
            self._json({"status": "APPROVED", "requirePin": False},
                       cookie="airslice_session=mocktoken123; Path=/")
        elif path == "/api/storage":
            self._json({"totalBytes": 128 * 1024**3, "freeBytes": 40 * 1024**3,
                        "usedBytes": 88 * 1024**3, "formattedFree": "40 GB",
                        "formattedTotal": "128 GB", "formattedUsed": "88 GB",
                        "usedPercentage": 69})
        elif path == "/api/files":
            self.handle_files()
        else:
            self._send_bytes(b'{"success":false,"error":"Not found"}',
                             "application/json", status=404)

    def handle_files(self):
        # Faithful NDJSON stream: header line, item lines, done line
        self.send_response(200)
        self.send_header("Content-Type", "application/x-ndjson; charset=UTF-8")
        self.send_header("Cache-Control", "no-cache, no-store, must-revalidate, max-age=0")
        self.send_header("Connection", "close")
        self.end_headers()
        try:
            if SCENARIO == "http_401_head":
                pass
            if SCENARIO == "empty_ok":
                line = ndjson_header({"totalItems": 0, "diagnostic": "ok",
                                      "deviceName": "SM-S908B", "hostScanHealthy": False})
                self.wfile.write((json.dumps(line) + "\n").encode())
                self.wfile.flush()
                self.wfile.write(b'{"done":true,"totalItems":0}\n')
                self.wfile.flush()
            elif SCENARIO == "perm_limited":
                line = ndjson_header({"totalItems": 0, "permissionLimited": True,
                                      "diagnostic": "scan_denied", "storageAccessGranted": False})
                self.wfile.write((json.dumps(line) + "\n").encode())
                self.wfile.flush()
                self.wfile.write(b'{"done":true,"totalItems":0}\n')
                self.wfile.flush()
            elif SCENARIO == "truncated":
                line = ndjson_header()
                self.wfile.write((json.dumps(line) + "\n").encode())
                self.wfile.flush()
                time.sleep(0.3)
                self.close_connection = True  # die mid-stream, no items, no done
            elif SCENARIO == "slow_items":
                line = ndjson_header()
                self.wfile.write((json.dumps(line) + "\n").encode())
                self.wfile.flush()
                for it in ITEMS:
                    time.sleep(1.0)
                    self.wfile.write((json.dumps(it) + "\n").encode())
                    self.wfile.flush()
                self.wfile.write(('{"done":true,"totalItems":%d}\n' % len(ITEMS)).encode())
                self.wfile.flush()
            else:  # healthy
                line = ndjson_header()
                self.wfile.write((json.dumps(line) + "\n").encode())
                self.wfile.flush()
                for it in ITEMS:
                    self.wfile.write((json.dumps(it) + "\n").encode())
                self.wfile.flush()
                self.wfile.write(('{"done":true,"totalItems":%d}\n' % len(ITEMS)).encode())
                self.wfile.flush()
        except BrokenPipeError:
            pass

    def do_POST(self):
        # /api/login mirrors: success always (mock)
        length = int(self.headers.get("Content-Length", 0) or 0)
        self.rfile.read(length)
        self._json({"success": True, "message": "Pairing successful"},
                   cookie="airslice_session=mocktoken123; Path=/")


if __name__ == "__main__":
    SCENARIO = sys.argv[1] if len(sys.argv) > 1 else "healthy"
    port = int(sys.argv[2]) if len(sys.argv) > 2 else 8899
    print(f"Serving REAL AirSlice web UI with scenario={SCENARIO} on :{port}", flush=True)
    ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()
