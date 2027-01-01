#!/usr/bin/env node
/**
 * Byte-faithful scope_ok reproduction harness.
 *
 * Emits EXACTLY what LocalServerEngine writes for the failing scenario
 * (root listing + 3 scoped shared folders, header diagnostic "scope_ok")
 * and runs the REAL app.js inside jsdom against it. Reports what paints.
 *
 * Usage: node harness_scope_root.js [port] [mode]
 *   mode "ok"      -> header(scope_ok) + 3 item lines + done   (engine-faithful)
 *   mode "empty"   -> header(scope_ok) + 0 item lines + done   (control)
 */
'use strict';

const http = require('http');
const fs = require('fs');
const path = require('path');

const port = Number(process.argv[2] || 8891);
const mode = process.argv[3] || 'ok';
const WEB = '/home/z/my-project/AirSlice/app/src/main/assets/web';
const html = fs.readFileSync(path.join(WEB, 'index.html'), 'utf8');
const appJs = fs.readFileSync(path.join(WEB, 'app.js'), 'utf8');
const css = fs.readFileSync(path.join(WEB, 'style.css'), 'utf8');

const { JSDOM } = require('/home/z/my-project/scripts/node_modules/jsdom');

const server = http.createServer((req, res) => {
    const url = new URL(req.url, `http://127.0.0.1:${port}`);
    console.log('[MOCK IN]', req.method, req.url);

    if (url.pathname === '/api/server-info') {
        res.writeHead(200, { 'Content-Type': 'application/json', 'Connection': 'close' });
        res.end('{"connectionMode":"WIFI","deviceName":"SM-S908U1","requirePin":false,"authenticated":true,"language":"en","isRtl":false,"uploadAllowed":false,"uploadTrusted":false}');
        return;
    }
    if (url.pathname === '/auth/check-approval') {
        res.writeHead(200, { 'Content-Type': 'application/json', 'Connection': 'close' });
        res.end('{"status":"APPROVED","requirePin":false}');
        return;
    }
    if (url.pathname === '/api/storage') {
        res.writeHead(200, { 'Content-Type': 'application/json', 'Connection': 'close' });
        res.end('{"total":"128 GB","free":"60 GB","usedPercentage":53,"formattedTotal":"128 GB","formattedFree":"60 GB","formattedUsed":"68 GB"}');
        return;
    }
    if (url.pathname === '/api/files') {
        // Byte-faithful NDJSON stream preamble (sendNdjsonStreamHeader).
        res.writeHead(200, {
            'Content-Type': 'application/x-ndjson; charset=UTF-8',
            'Cache-Control': 'no-cache, no-store, must-revalidate, max-age=0',
            'Pragma': 'no-cache',
            'Expires': '0',
            'Access-Control-Allow-Origin': '*',
            'X-Accel-Buffering': 'no',
            'Connection': 'close',
        });
        // Byte-faithful directoryHeaderJson for this scenario.
        const header = '{"header":true,"currentPath":"/storage/emulated/0","parentPath":null,"folderName":"Internal","totalItems":' + (mode === 'ok' ? 3 : 0) + ',"permissionLimited":false,"diagnostic":"scope_ok","storageAccessGranted":true,"sharedFolderCount":3,"deviceName":"SM-S908U1","hostScanHealthy":true,"sharedFolderProbes":[{"path":"/storage/emulated/0/Download","probe":"ok"},{"path":"/storage/emulated/0/DCIM","probe":"ok"},{"path":"/storage/emulated/0/Movies","probe":"ok"}]}';
        // Byte-faithful itemToJson for each scoped folder (getMimeType dir = "folder").
        const item = (name) => JSON.stringify({
            name, path: `/storage/emulated/0/${name}`, isDirectory: true,
            sizeBytes: 0, formattedSize: 'Folder', lastModified: 1764800400000,
            formattedDate: '2026-12-04 02:00', lastAccessedMillis: 1764800400000,
            formattedAccessDate: '2026-12-04 02:00', mimeType: 'folder',
            isMediaImage: false, isMediaVideo: false,
        });
        res.write(header + '\n');
        if (mode === 'ok') {
            res.write(item('Download') + '\n');
            res.write(item('DCIM') + '\n');
            res.write(item('Movies') + '\n');
        }
        res.write('{"done":true,"totalItems":' + (mode === 'ok' ? 3 : 0) + '}\n');
        res.end();
        console.log('[MOCK OUT] /api/files mode=' + mode);
        return;
    }
    if (url.pathname === '/' || url.pathname === '/index.html') {
        res.writeHead(200, { 'Content-Type': 'text/html; charset=UTF-8' });
        res.end(html.replace(/<script[^>]*src=["'][^"']*["'][^>]*><\/script>/gi, ''));
        return;
    }
    if (url.pathname === '/style.css') {
        res.writeHead(200, { 'Content-Type': 'text/css' });
        res.end(css);
        return;
    }
    res.writeHead(404, { 'Content-Type': 'application/json' });
    res.end('{"success":false,"error":"nope"}');
});

server.listen(port, '127.0.0.1', async () => {
    const base = `http://127.0.0.1:${port}`;
    const dom = new JSDOM(html.replace(/<script[^>]*src=["'][^"']*["'][^>]*><\/script>/gi, ''), {
        url: `${base}/`,
        runScripts: 'outside-only',
        pretendToBeVisual: true,
    });
    const { window } = dom;
    window.fetch = (input, init) => fetch(typeof input === 'string' ? new URL(input, base).href : input.url, init);
    window.AbortController = AbortController;
    window.TextDecoder = TextDecoder;
    Object.defineProperty(window.navigator, 'onLine', { value: true });
    window.scrollTo = () => {};
    window.matchMedia = window.matchMedia || (() => ({ matches: false, addListener() {}, removeListener() {}, addEventListener() {}, removeEventListener() {} }));
    window.console.warn = (...a) => console.log('[APP WARN]', ...a);
    window.console.error = (...a) => console.log('[APP ERR]', ...a);

    try {
        window.eval(appJs);
        console.log('[HARNESS] app.js evaluated');
    } catch (e) {
        console.error('[HARNESS] app.js eval crash:', e.message);
        process.exit(2);
    }

    // Let the boot sequence run and observe what paints.
    const deadline = Date.now() + 12000;
    let lastReport = '';
    while (Date.now() < deadline) {
        await new Promise(r => setTimeout(r, 700));
        const cards = window.document.querySelectorAll('.item-card').length;
        const gridText = (window.document.getElementById('grid')?.textContent || '').trim().replace(/\s+/g, ' ').slice(0, 200);
        const badge = window.document.getElementById('item-count')?.textContent || '';
        const report = `cards=${cards} badge=${badge} grid="${gridText}"`;
        if (report !== lastReport) {
            console.log('[PAINT]', report);
            lastReport = report;
        }
        if (cards > 0) break;
    }

    const cards = window.document.querySelectorAll('.item-card').length;
    const titles = [...window.document.querySelectorAll('.item-card .item-title')].map(n => n.textContent);
    console.log('[RESULT] mode=' + mode + ' item-cards=' + cards + ' titles=' + JSON.stringify(titles));
    server.close();
    process.exit(0);
});
