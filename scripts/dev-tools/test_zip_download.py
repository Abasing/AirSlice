#!/usr/bin/env python3
"""End-to-end ZIP batch download, browser-driven against the mock host.

Drives the REAL web app: PIN pairing, select-all, batch bar, confirm modal,
then the actual download navigation — the received bytes are unpacked and
checked against the mock's media tree. Also verifies the engine's auth gate
(a session-less /download-zip request must be refused).

Run:  MOCK_PORT=8778 MOCK_PIN=on MOCK_UPLOADS=on python3 mock_airslice_v2.py &
      python3 test_zip_download.py
"""
import io
import json
import os
import sys
import tempfile
import urllib.request
import zipfile
from playwright.sync_api import sync_playwright

BASE = f"http://127.0.0.1:{os.environ.get('MOCK_PORT', '8778')}"


def main():
    failures = []

    # Engine parity: no session cookie -> the ZIP route must refuse.
    try:
        with urllib.request.urlopen(BASE + "/download-zip?paths=/storage/emulated/0/Movies", timeout=5) as r:
            body = json.loads(r.read().decode())
            failures.append(f"unauthenticated ZIP request returned {r.status}: {body}")
    except urllib.error.HTTPError as e:
        if e.code != 401:
            failures.append(f"unauthenticated ZIP request expected 401, got {e.code}")

    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(viewport={"width": 1280, "height": 800}, accept_downloads=True)
        errors = []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.goto(BASE, wait_until="networkidle")
        page.wait_for_timeout(600)

        # ---- Pair via PIN ---------------------------------------------------
        page.wait_for_selector("#login-modal:not(.hidden)", timeout=4000)
        page.fill("#pin-input", "1234")
        page.click("#btn-login")
        page.wait_for_timeout(1200)

        # ---- Select everything on the root view ------------------------------
        page.wait_for_selector(".item-card", timeout=4000)
        page.click("#btn-toggle-select-all")
        page.wait_for_timeout(300)
        badge = page.evaluate(
            "document.getElementById('batch-count') ? document.getElementById('batch-count').innerText : (document.querySelector('.batch-count, #batch-size') || {innerText:'NO-EL'}).innerText")
        if badge == "NO-EL" or badge.strip() == "":
            failures.append("batch bar did not show a selection badge after select-all")

        # ---- Confirm modal, then the real download ---------------------------
        page.click("#btn-batch-download-zip")
        page.wait_for_selector("#confirm-zip-modal:not(.hidden)", timeout=3000)
        with page.expect_download(timeout=10000) as dl_info:
            page.click("#btn-confirm-zip-proceed")
        download = dl_info.value
        tmpdir = tempfile.mkdtemp()
        target = os.path.join(tmpdir, download.suggested_filename or "got.zip")
        download.save_as(target)

        if not download.suggested_filename.lower().endswith(".zip"):
            failures.append(f"suggested filename not a zip: {download.suggested_filename!r}")

        with zipfile.ZipFile(target) as z:
            names = z.namelist()
            if len(names) == 0:
                failures.append("ZIP archive is empty")
            else:
                # Every selected root folder contributes its files: Movies
                # carries Big Buck Bunny in the mock corpus.
                if not any("Big Buck Bunny" in n for n in names):
                    failures.append(f"ZIP lacks the Movies payload: {names[:6]}")
                bad = z.testzip()
                if bad is not None:
                    failures.append(f"ZIP integrity check failed at {bad!r}")

        if errors:
            failures.append(f"page errors: {errors[:3]}")

        page.screenshot(path="/tmp/render/zip-download.png")
        browser.close()

    print("PASS" if not failures else "FAIL")
    for f in failures:
        print(" -", f)
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    os.makedirs("/tmp/render", exist_ok=True)
    main()
