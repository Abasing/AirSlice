#!/usr/bin/env node
/**
 * AirSlice guest-UI reproduction harness.
 * Runs the REAL app/src/main/assets/web/app.js inside jsdom against the REAL
 * mock server (scripts/mock_airslice_server.py) and reports what the grid
 * renders for each scenario.
 *
 * Usage: node test_guest_ui.js <scenario> [port]
 */
'use strict';

const fs = require('fs');
const path = require('path');
const { JSDOM, ResourceLoader } = require('jsdom');

const scenario = process.argv[2] || 'healthy';
const port = Number(process.argv[3] || 8899);
const base = `http://127.0.0.1:${port}`;

const WEB = path.join(__dirname, '..', '..', 'app', 'src', 'main', 'assets', 'web');
const html = fs.readFileSync(path.join(WEB, 'index.html'), 'utf8');
const appJs = fs.readFileSync(path.join(WEB, 'app.js'), 'utf8');

// Keep only local asset/script tags; strip external CDN deps for offline run.
const dom = new JSDOM(html.replace(/<script[^>]*src=["'][^"']*["'][^>]*><\/script>/gi, ''), {
    url: `${base}/`,
    runScripts: 'outside-only',
    pretendToBeVisual: true,
    resources: undefined,
});

const { window } = dom;

// --- Polyfills the real app.js relies on -----------------------------------
// fetch -> Node 18+ undici, piped through jsdom window
window.fetch = async (input, init) => {
    const url = typeof input === 'string' ? new URL(input, base).href : input.url;
    const res = await fetch(url, init);
    // Re-wrap into a Response-like object that ALSO works with res.json() etc.
    return res;
};
window.AbortController = AbortController;
window.TextDecoder = TextDecoder;
if (!window.navigator.onLine) Object.defineProperty(window.navigator, 'onLine', { value: true });
window.scrollTo = () => {};
window.matchMedia = window.matchMedia || (() => ({ matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {} }));
// localStorage exists in jsdom already.

// --- Run the REAL app.js -----------------------------------------------------
try {
    window.eval(appJs);
} catch (e) {
    console.error('APP CRASH AT EVAL:', e.message);
    process.exit(2);
}

// Fire DOMContentLoaded listeners jsdom already queued? We used outside-only,
// scripts run after DOM ready, so trigger init manually if the app listens.
function text(el) {
    const n = window.document.querySelector(el);
    return n ? n.textContent.trim() : null;
}

(async () => {
    // give boot sequence (server-info, check-approval, storage, files) time
    const deadline = Date.now() + 15000;
    let lastGrid = '';
    while (Date.now() < deadline) {
        await new Promise(r => setTimeout(r, 500));
        lastGrid = text('#grid') || '';
        const cards = window.document.querySelectorAll('.item-card').length;
        // Stop early once a stable terminal state is visible
        if (/empty|Retry|retry|cut off|Storage|storage|folder|No /i.test(lastGrid) && cards === 0) {
            // wait a bit more to see if it resolves
            await new Promise(r => setTimeout(r, 1500));
            break;
        }
        if (cards > 0) { await new Promise(r => setTimeout(r, 1000)); break; }
    }

    const cards = window.document.querySelectorAll('.item-card').length;
    console.log('=== SCENARIO:', scenario, '===');
    console.log('item cards rendered :', cards);
    console.log('item-count badge    :', text('#item-count'));
    console.log('grid text           :', JSON.stringify((lastGrid || '').slice(0, 300)));
    console.log('login modal hidden  :', window.document.querySelector('#login-modal')?.classList.contains('hidden'));
    console.log('breadcrumbs         :', text('#breadcrumbs') || text('#breadcrumb-container') || '(n/a)');
    const live = text('#live-status');
    console.log('live-status         :', live ? JSON.stringify(live) : '(hidden)');
    // surface console errors from the app
    process.exit(0);
})().catch(e => { console.error('HARNESS FAIL:', e); process.exit(1); });
