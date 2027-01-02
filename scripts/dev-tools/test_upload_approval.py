#!/usr/bin/env python3
"""End-to-end guest upload approval, browser-driven against the mock host.

Drives the REAL web app (app.js) in headless Chromium: pair via PIN, push a
file through the picker, watch the approval gate, approve/deny from the
mock's host stand-in (/mock/approve, /mock/deny — the phone's live card),
and assert every UI state matches the engine's contract:

  upload-request POST      -> PENDING, no bytes may flow yet
  upload-status polling    -> flips on host decision
  upload POST + rid        -> one approval consumed by one transfer
  unknown/consumed rid     -> status DENIED, upload refused

Run:  MOCK_PORT=8778 MOCK_PIN=on MOCK_UPLOADS=on python3 mock_airslice_v2.py &
      python3 test_upload_approval.py
"""
import json
import os
import sys
import urllib.request
from playwright.sync_api import sync_playwright

BASE = f"http://127.0.0.1:{os.environ.get('MOCK_PORT', '8778')}"


def mock_post(path):
    """Host-side stand-in call (approve/deny) outside the guest page.
    Host actions are POSTs on the real engine too."""
    req = urllib.request.Request(BASE + path, data=b"", method="POST")
    with urllib.request.urlopen(req, timeout=5) as r:
        return json.loads(r.read().decode())


def main():
    failures = []
    request_ids = []

    def capture_request(response):
        try:
            data = response.json()
            if data.get("requestId"):
                request_ids.append(data["requestId"])
        except Exception:
            pass

    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(viewport={"width": 1280, "height": 800})
        errors = []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.on("response", lambda r: capture_request(r) if "/api/upload-request" in r.url else None)
        page.goto(BASE, wait_until="networkidle")
        page.wait_for_timeout(600)

        # ---- Pair via PIN ---------------------------------------------------
        page.wait_for_selector("#login-modal:not(.hidden)", timeout=4000)
        page.fill("#pin-input", "1234")
        page.click("#btn-login")
        page.wait_for_timeout(1200)
        locked = page.evaluate("document.getElementById('login-modal').classList.contains('hidden')")
        if not locked:
            failures.append("PIN login did not close the pairing sheet")

        # ---- Upload 1: pending gate ----------------------------------------
        page.evaluate("""() => {
            const dt = new DataTransfer();
            dt.items.add(new File(['guest note payload'], 'guest-note.txt', {type: 'text/plain'}));
            const input = document.getElementById('file-picker');
            input.files = dt.files;
            input.dispatchEvent(new Event('change', {bubbles: true}));
        }""")
        page.wait_for_selector("#upload-toast:not(.hidden)", timeout=4000)
        fname = page.evaluate("document.getElementById('upload-filename').innerText")
        if fname != "guest-note.txt":
            failures.append(f"upload toast shows wrong filename: {fname!r}")
        page.wait_for_timeout(1200)
        asking = page.evaluate("document.getElementById('upload-speed').innerText")
        if "Asking the host" not in asking:
            failures.append(f"pending state text mismatch: {asking!r}")

        # No requestId captured => the gate never even asked the host.
        if not request_ids:
            failures.append("guest never POSTed /api/upload-request (gate bypassed?)")

        # The bytes must NOT be flowing while pending: poll status directly.
        if request_ids:
            st = page.evaluate(
                "rid => fetch('/api/upload-status?requestId=' + rid).then(r => r.json())",
                request_ids[0])
            if st.get("status") != "PENDING":
                failures.append(f"approval should be PENDING before host acts, got {st}")

        # ---- Host approves (phone's live card stand-in) ---------------------
        if request_ids:
            ack = mock_post(f"/mock/approve?requestId={request_ids[0]}")
            if not ack.get("success"):
                failures.append(f"mock approve failed: {ack}")
            page.wait_for_timeout(1500)
            approved = page.evaluate("document.getElementById('upload-speed').innerText")
            # A tiny payload over LAN can complete inside the wait window, so
            # the intermediate 'Host approved — uploading…' may already read
            # 'Upload complete' — both prove the gate opened.
            if "approved" not in approved.lower() and approved != "Upload complete":
                failures.append(f"no 'Host approved'/'Upload complete' transition: {approved!r}")
            done = page.evaluate("document.getElementById('upload-speed').innerText")
            if done != "Upload complete":
                # Wait for the XHR to land (small file, LAN speed).
                page.wait_for_timeout(2000)
                done = page.evaluate("document.getElementById('upload-speed').innerText")
            if done != "Upload complete":
                failures.append(f"upload did not complete: {done!r}")

            # One approval = one transfer: the rid is consumed now.
            st2 = page.evaluate(
                "rid => fetch('/api/upload-status?requestId=' + rid).then(r => r.json())",
                request_ids[0])
            if st2.get("status") != "DENIED":
                failures.append(f"consumed approval must read DENIED (engine consumeIfApproved), got {st2}")

        page.wait_for_timeout(1600)  # toast auto-hide
        toast_gone = page.evaluate("document.getElementById('upload-toast').classList.contains('hidden')")
        if not toast_gone:
            failures.append("upload toast did not auto-hide after completion")

        # ---- Upload 2: denial path ------------------------------------------
        request_ids.clear()
        page.evaluate("""() => {
            const dt = new DataTransfer();
            dt.items.add(new File(['refused payload'], 'refused.txt', {type: 'text/plain'}));
            const input = document.getElementById('file-picker');
            input.files = dt.files;
            input.dispatchEvent(new Event('change', {bubbles: true}));
        }""")
        page.wait_for_timeout(1400)
        if not request_ids:
            failures.append("second upload never reached the approval gate")
        else:
            ack = mock_post(f"/mock/deny?requestId={request_ids[0]}")
            if not ack.get("success"):
                failures.append(f"mock deny failed: {ack}")
            page.wait_for_timeout(1500)
            denied = page.evaluate("document.getElementById('upload-speed').innerText")
            if denied != "The host declined this file":
                failures.append(f"denial text mismatch: {denied!r}")

        if errors:
            failures.append(f"page errors: {errors[:3]}")

        page.screenshot(path="/tmp/render/upload-approval.png")
        browser.close()

    print("PASS" if not failures else "FAIL")
    for f in failures:
        print(" -", f)
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    os.makedirs("/tmp/render", exist_ok=True)
    main()
