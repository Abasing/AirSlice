#!/usr/bin/env python3
"""Verify the guest-web dialog a11y layer against the mock server.

Run: python3 test_a11y_dialogs.py  (mock_airslice_v2.py must be serving
the real web assets on MOCK_PORT, default 8778, MOCK_PIN=on).
"""
import os
import sys
from playwright.sync_api import sync_playwright

BASE = f"http://127.0.0.1:{os.environ.get('MOCK_PORT', '8778')}"
REPO = os.environ.get(
    "AIRSLICE_REPO",
    os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", ".."),
)
JS = os.path.join(REPO, "app", "src", "main", "assets", "web", "app.js")


def main():
    failures = []

    with sync_playwright() as p:
        browser = p.chromium.launch()
        page = browser.new_page(viewport={"width": 1280, "height": 800})
        errors = []
        page.on("pageerror", lambda e: errors.append(str(e)))
        page.goto(BASE, wait_until="networkidle")
        page.wait_for_timeout(600)

        # 1. Pairing modal should auto-open (requirePin) and carry dialog semantics.
        page.wait_for_selector("#login-modal:not(.hidden)", timeout=4000)
        sem = page.evaluate("""() => {
            const el = document.getElementById('login-modal');
            return { role: el.getAttribute('role'), modal: el.getAttribute('aria-modal') };
        }""")
        if sem.get("role") != "dialog" or sem.get("modal") != "true":
            failures.append(f"dialog semantics missing: {sem}")

        # 2. Focus must be inside the modal now.
        inside = page.evaluate("""() => {
            const el = document.getElementById('login-modal');
            return el.contains(document.activeElement);
        }""")
        if not inside:
            failures.append("focus did not move inside the open modal")

        # 3. Tab cycles stay inside the modal (10 forward tabs, then 10 shifted).
        escape_count = 0
        for _ in range(10):
            page.keyboard.press("Tab")
            page.wait_for_timeout(40)
            if not page.evaluate("document.getElementById('login-modal').contains(document.activeElement)"):
                escape_count += 1
        for _ in range(10):
            page.keyboard.press("Shift+Tab")
            page.wait_for_timeout(40)
            if not page.evaluate("document.getElementById('login-modal').contains(document.activeElement)"):
                escape_count += 1
        if escape_count:
            failures.append(f"focus escaped the modal {escape_count}/20 times")

        # 4. Escape closes and focus is restored to the previously focused
        #    control (open the modal from a focused trigger, as a user would).
        page.evaluate("document.getElementById('btn-pairing') && document.getElementById('btn-pairing').focus()")
        page.evaluate("""() => {
            const m = document.getElementById('login-modal');
            m.classList.remove('hidden');
        }""")
        page.wait_for_timeout(200)
        inside2 = page.evaluate("document.getElementById('login-modal').contains(document.activeElement)")
        if not inside2:
            failures.append("reopened modal did not take focus")
        page.keyboard.press("Escape")
        page.wait_for_timeout(300)
        closed = page.evaluate("document.getElementById('login-modal').classList.contains('hidden')")
        if not closed:
            failures.append("Escape did not close the pairing modal")
        restored = page.evaluate("document.activeElement && document.activeElement.id === 'btn-pairing'")
        if not restored:
            failures.append("focus was not restored after close (fell back to body)")

        # 5. Live regions exist.
        live = page.evaluate("""() => ({
            toast: !!document.querySelector('#info-toast[aria-live="polite"]'),
            subtitle: !!document.querySelector('#login-modal-subtitle[aria-live="polite"]'),
            alert: !!document.querySelector('#lb-codec-warning[role="alert"]'),
        })""")
        if not all(live.values()):
            failures.append(f"live regions missing: {live}")

        # 6. Thumbnail alt text carries the filename (needs auth first: mock PIN flow).
        # Log in via the mock's idempotent re-pairing: enter PIN 1234 if asked.
        page.evaluate("""() => {
            const m = document.getElementById('login-modal');
            m.classList.remove('hidden');
        }""")
        page.wait_for_timeout(200)
        pin_field = page.query_selector("#pin-input, input[type='tel'], input[inputmode]")
        if pin_field:
            pin_field.fill("1234")
            submit = page.query_selector("#btn-pin-submit, #btn-pin-login, #login-modal button.btn-primary-ios:not(.btn-approval)")
            if submit:
                submit.click()
                page.wait_for_timeout(800)
        # Browse rows: any grid image alt must not be the generic 'thumb'.
        alts = page.evaluate("""() => Array.from(document.querySelectorAll('img.thumb-img')).slice(0, 8).map(i => i.getAttribute('alt'))""")
        if alts and all(a in ("thumb", "", None) for a in alts):
            failures.append(f"thumbnail alt text still generic: {alts[:4]}")

        if errors:
            failures.append(f"page errors: {errors[:3]}")

        page.screenshot(path="/tmp/render/a11y-login.png")
        browser.close()

    print("PASS" if not failures else "FAIL")
    for f in failures:
        print(" -", f)
    sys.exit(1 if failures else 0)


if __name__ == "__main__":
    os.makedirs("/tmp/render", exist_ok=True)
    main()
