#!/usr/bin/env node
/**
 * RAW-socket byte-faithful harness.
 *
 * Writes the EXACT bytes LocalServerEngine writes over the TCP socket:
 * HTTP/1.1 200 OK, Connection: close, NO Content-Length, NO chunked
 * framing — the body is close-delimited, one NDJSON line per flush.
 * Runs the REAL app.js in jsdom against it.
 *
 * Usage: node harness_raw_socket.js [port] [mode: ok|empty|slow]
 */
'use strict';

const net = require('net');
const fs = require('fs');
const path = require('path');

const port = Number(process.argv[2] || 8894);
const mode = process.argv[3] || 'ok';
const WEB = '/home/z/my-project/AirSlice/app/src/main/assets/web';
const html = fs.readFileSync(path.join(WEB, 'index.html'), 'utf8');
const appJs = fs.readFileSync(path.join(WEB, 'app.js'), 'utf8');
const css = fs.readFileSync(path.join(WEB, 'style.css'), 'utf8');

const { JSDOM } = require('jsdom');

function sendRaw(socket, statusLine, headers, bodyLines, closeAfterMs) {
    const head = [statusLine, ...headers, '', ''].join('\r\n');
    socket.write(head);
    for (const line of bodyLines) {
        socket.write(line + '\n');
    }
    if (closeAfterMs) {
        setTimeout(() => socket.end(), closeAfterMs);
    } else {
        socket.end();
    }
}

const server = net.createServer((socket) => {
    let buf = '';
    socket.on('data', (chunk) => {
        buf += chunk.toString('utf8');
        if (!buf.includes('\r\n\r\n')) return; // headers not finished
        const reqHead = buf.split('\r\n\r\n')[0];
        const reqLine = reqHead.split('\r\n')[0];
        const [method, fullUrl] = reqLine.split(' ');
        const url = new URL(fullUrl, `http://127.0.0.1:${port}`);
        console.log('[MOCK IN]', method, fullUrl);

        const jsonHeaders = ['HTTP/1.1 200 OK', 'Content-Type: application/json; charset=UTF-8', 'Connection: close'];
        const replyJson = (obj) => sendRaw(socket, jsonHeaders[0], jsonHeaders.slice(1), [JSON.stringify(obj)]);

        if (url.pathname === '/api/server-info') {
            replyJson({ connectionMode: 'WIFI', deviceName: 'SM-S908U1', requirePin: false, authenticated: true, language: 'en', isRtl: false, uploadAllowed: false, uploadTrusted: false });
            return;
        }
        if (url.pathname === '/auth/check-approval') {
            replyJson({ status: 'APPROVED', requirePin: false });
            return;
        }
        if (url.pathname === '/api/storage') {
            replyJson({ total: '128 GB', free: '60 GB', usedPercentage: 53, formattedTotal: '128 GB', formattedFree: '60 GB', formattedUsed: '68 GB' });
            return;
        }
        if (url.pathname === '/api/files') {
            const header = '{"header":true,"currentPath":"/storage/emulated/0","parentPath":null,"folderName":"Internal","totalItems":' + (mode === 'ok' ? 3 : 0) + ',"permissionLimited":false,"diagnostic":"scope_ok","storageAccessGranted":true,"sharedFolderCount":3,"deviceName":"SM-S908U1","hostScanHealthy":true,"sharedFolderProbes":[{"path":"/storage/emulated/0/Download","probe":"ok"},{"path":"/storage/emulated/0/DCIM","probe":"ok"},{"path":"/storage/emulated/0/Movies","probe":"ok"}]}';
            const item = (name) => JSON.stringify({
                name, path: `/storage/emulated/0/${name}`, isDirectory: true,
                sizeBytes: 0, formattedSize: 'Folder', lastModified: 1764800400000,
                formattedDate: '2026-12-04 02:00', lastAccessedMillis: 1764800400000,
                formattedAccessDate: '2026-12-04 02:00', mimeType: 'folder',
                isMediaImage: false, isMediaVideo: false,
            });
            const lines = [header];
            if (mode === 'ok' || mode === 'mismatch') {
                if (mode === 'ok') lines.push(item('Download'), item('DCIM'), item('Movies'));
            }
            const doneObj = mode === 'mismatch'
                ? '{"done":true,"totalItems":3,"sentItems":0}'
                : '{"done":true,"totalItems":' + (mode === 'ok' ? 3 : 0) + ',"sentItems":' + (mode === 'ok' ? 3 : 0) + '}';
            lines.push(doneObj);
            // NEW engine framing: RFC 7230 chunked (writeNdjsonLine + finishNdjsonStream).
            socket.write('HTTP/1.1 200 OK\r\nContent-Type: application/x-ndjson; charset=UTF-8\r\nTransfer-Encoding: chunked\r\nCache-Control: no-cache, no-store, must-revalidate, max-age=0\r\nPragma: no-cache\r\nExpires: 0\r\nAccess-Control-Allow-Origin: *\r\nX-Accel-Buffering: no\r\nConnection: close\r\n\r\n');
            for (const line of lines) {
                const payload = Buffer.from(line + '\n', 'utf8');
                socket.write(Buffer.from(payload.length.toString(16) + '\r\n', 'ascii'));
                socket.write(payload);
                socket.write('\r\n');
            }
            socket.write('0\r\n\r\n');
            socket.end();
            console.log('[MOCK OUT] /api/files mode=' + mode + ' lines=' + lines.length);
            return;
        }
        if (url.pathname === '/' || url.pathname === '/index.html') {
            const body = html.replace(/<script[^>]*src=["'][^"']*["'][^>]*><\/script>/gi, '');
            socket.write(['HTTP/1.1 200 OK', 'Content-Type: text/html; charset=UTF-8', 'Content-Length: ' + Buffer.byteLength(body), 'Connection: close', '', ''].join('\r\n') + body);
            socket.end();
            return;
        }
        if (url.pathname === '/style.css') {
            socket.write(['HTTP/1.1 200 OK', 'Content-Type: text/css', 'Content-Length: ' + Buffer.byteLength(css), 'Connection: close', '', ''].join('\r\n') + css);
            socket.end();
            return;
        }
        sendRaw(socket, 'HTTP/1.1 404 Not Found', ['Content-Type: application/json'], ['{"success":false,"error":"nope"}']);
    });
    socket.on('error', () => {});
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
    window.eval(appJs);
    console.log('[HARNESS] app.js evaluated (raw-socket server)');

    const deadline = Date.now() + 12000;
    let lastReport = '';
    while (Date.now() < deadline) {
        await new Promise(r => setTimeout(r, 700));
        const cards = window.document.querySelectorAll('.item-card').length;
        const gridText = (window.document.getElementById('grid')?.textContent || '').trim().replace(/\s+/g, ' ').slice(0, 160);
        const badge = window.document.getElementById('item-count')?.textContent || '';
        const report = `cards=${cards} badge=${badge} grid="${gridText}"`;
        if (report !== lastReport) { console.log('[PAINT]', report); lastReport = report; }
        if (cards > 0) break;
    }
    const cards = window.document.querySelectorAll('.item-card').length;
    console.log('[RESULT] mode=' + mode + ' item-cards=' + cards);
    server.close();
    process.exit(0);
});
