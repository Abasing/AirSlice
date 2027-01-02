#!/usr/bin/env node
/**
 * Mock AirSlice server: faithfully implements the Android host's HTTP contract
 * so the REAL web guest assets (index.html/app.js/style.css) can be exercised
 * in a browser. Same endpoints, same shapes, same auth/cookie flow.
 *
 * Usage: node mock_airslice_server.js [port] [failMode]
 *   failMode: "ok" (default) | "404" (thumbnails 404) | "slow" (2.5s delay)
 */
const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const PORT = parseInt(process.argv[2] || '8082', 10);
const FAIL_MODE = process.argv[3] || 'ok';
const WEB_DIR = '/home/z/my-project/AirSlice/app/src/main/assets/web';
const MEDIA_DIR = '/home/z/my-project/scripts/mock_media';

const COOKIE_NAME = 'airslice_session';
const SESSION_TOKEN = crypto.randomBytes(16).toString('hex');

// ---- Fake host filesystem -------------------------------------------------
// Mirrors a scoped share: /storage/emulated/0 with Pictures, Download, Videos.
const FOLDERS = ['Pictures', 'Download', 'Videos'];
const ITEMS = [];
function addItem(folder, name, isDir, sizeBytes, mtimeMs, kind) {
  ITEMS.push({
    name, isDirectory: isDir, sizeBytes,
    path: `/storage/emulated/0/${folder}/${name}`,
    lastModified: mtimeMs,
    formattedSize: isDir ? '' : formatBytes(sizeBytes),
    formattedDate: new Date(mtimeMs).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' }),
    lastAccessedMillis: mtimeMs,
    formattedAccessDate: new Date(mtimeMs).toLocaleDateString('en-US'),
    mimeType: isDir ? '' : mimeOf(name),
    isMediaImage: kind === 'image',
    isMediaVideo: kind === 'video',
    dirPath: `/storage/emulated/0/${folder}`,
  });
}
function mimeOf(name) {
  const ext = path.extname(name).toLowerCase();
  return { '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.png': 'image/png', '.webp': 'image/webp',
           '.mp4': 'video/mp4', '.mkv': 'video/x-matroska', '.webm': 'video/webm',
           '.mp3': 'audio/mpeg', '.flac': 'audio/flac', '.pdf': 'application/pdf', '.txt': 'text/plain' }[ext] || 'application/octet-stream';
}
function formatBytes(n) {
  if (n <= 0) return '0 B';
  const u = ['B', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(n) / Math.log(1024));
  return (n / Math.pow(1024, i)).toFixed(1) + ' ' + u[i];
}
// Populate: 8 images + 3 videos + 2 audio + 1 pdf + 2 subfolders in Pictures
const base = Date.now();
[['IMG_20260101_0930.jpg', 3400000], ['IMG_20260102_1015.jpg', 5200000], ['IMG_20260103_1400.jpg', 4800000],
 ['IMG_20260104_0900.png', 2100000], ['IMG_20260105_1830.jpg', 6100000], ['IMG_20260106_1210.jpg', 3900000],
 ['Screenshot_20260107.png', 870000], ['wallpaper.webp', 1500000]]
  .forEach(([n, s], i) => addItem('Pictures', n, false, s, base - i * 3600e3, 'image'));
[['clip_beach.mp4', 734003200], ['clip_birthday.mp4', 412000000], ['drone_flight.mkv', 1900000000]]
  .forEach(([n, s], i) => addItem('Videos', n, false, s, base - i * 86400e3, 'video'));
[['song_one.mp3', 8200000], ['song_two.flac', 31000000]].forEach(([n, s], i) => addItem('Download', n, false, s, base - i * 7200e3, 'audio'));
addItem('Download', 'manual.pdf', false, 1200000, base - 7200e3, 'doc');
addItem('Download', 'notes.txt', false, 2400, base - 7200e3, 'doc');
addItem('Pictures', 'Holiday', true, 0, base - 3600e3, null);
addItem('Videos', 'Clips', true, 0, base - 7200e3, null);

// ---- Helpers --------------------------------------------------------------
function sendNdjson(res, records) {
  res.writeHead(200, { 'Content-Type': 'application/x-ndjson; charset=UTF-8', 'Transfer-Encoding': 'chunked', 'Cache-Control': 'no-cache' });
  const write = (r) => res.write(JSON.stringify(r) + '\r\n');
  write({ header: true, query: null, type: null, basePath: '/storage/emulated/0', currentPath: currentPath, permissionLimited: false });
  for (const it of records) write(it);
  write({ done: true, scannedDirs: 1, matched: records.length });
  res.end();
}
let currentPath = '/storage/emulated/0';

const server = http.createServer((req, res) => {
  const u = new URL(req.url, 'http://x');
  const p = u.pathname;
  const cookies = req.headers.cookie || '';
  const authed = cookies.includes(COOKIE_NAME + '=');

  // Static assets (no auth, like the real server). The real server hands the
  // session out on the initial page load (redirect-with-cookie after QR/PIN,
  // or pinless auto-session), so mirror that: Set-Cookie on first HTML load.
  if (p === '/' || p === '/index.html') {
    fs.readFile(path.join(WEB_DIR, 'index.html'), (err, buf) => {
      if (err) { res.writeHead(404); res.end(); return; }
      res.setHeader('Set-Cookie', `${COOKIE_NAME}=${SESSION_TOKEN}; Path=/; SameSite=Lax; HttpOnly`);
      res.writeHead(200, { 'Content-Type': 'text/html', 'Cache-Control': 'no-cache' });
      res.end(buf);
    });
    return;
  }
  if (p === '/app.js') { streamFile(res, path.join(WEB_DIR, 'app.js'), 'application/javascript'); return; }
  if (p === '/style.css') { streamFile(res, path.join(WEB_DIR, 'style.css'), 'text/css'); return; }
  if (p === '/vendor/artplayer.js') { streamFile(res, path.join(WEB_DIR, 'vendor/artplayer.js'), 'application/javascript'); return; }
  if (p === '/favicon.png' || p === '/apple-touch-icon.png' || p === '/icon-192.png') { streamFile(res, path.join(WEB_DIR, p.slice(1)), 'image/png'); return; }
  if (p === '/favicon.ico') { res.writeHead(302, { Location: '/favicon.png' }); res.end(); return; }

  // Auth endpoints
  if (p === '/api/server-info') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ connectionMode: 'WIFI_ROUTER', deviceName: 'Galaxy S22 Ultra', requirePin: false, authenticated: true, language: 'en', isRtl: false, uploadAllowed: true, uploadTrusted: false }));
    return;
  }
  if (p === '/auth/check-approval') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ status: 'APPROVED', requirePin: false }));
    return;
  }
  if (p === '/api/login' && req.method === 'POST') {
    res.setHeader('Set-Cookie', `${COOKIE_NAME}=${SESSION_TOKEN}; Path=/; SameSite=Lax; HttpOnly`);
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ status: 'APPROVED' }));
    return;
  }
  if (p === '/api/storage') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ totalBytes: 128e9, freeBytes: 42e9, usedBytes: 86e9, formattedFree: '42.0 GB', formattedTotal: '128 GB', formattedUsed: '86.0 GB', usedPercentage: 67 }));
    return;
  }

  // Everything below requires the session cookie (like the real server gate)
  if (!authed) { res.writeHead(401, { 'Content-Type': 'application/json' }); res.end('{"success":false,"error":"Authentication required"}'); return; }

  if (p === '/api/files') {
    const target = u.searchParams.get('path');
    currentPath = target || '/storage/emulated/0';
    let records;
    if (!target) {
      records = FOLDERS.map((f) => ({ name: f, isDirectory: true, sizeBytes: 0, path: `/storage/emulated/0/${f}`, lastModified: base, formattedSize: '', formattedDate: 'Dec 9, 2026', lastAccessedMillis: base, formattedAccessDate: 'Dec 9, 2026', mimeType: '', isMediaImage: false, isMediaVideo: false }));
    } else {
      records = ITEMS.filter((it) => it.dirPath === target);
    }
    sendNdjson(res, records);
    return;
  }
  if (p === '/api/thumbnail') {
    const target = u.searchParams.get('path') || '';
    const item = ITEMS.find((it) => it.path === target);
    if (FAIL_MODE === '404') { res.writeHead(404); res.end('Thumbnail not available'); return; }
    setTimeout(() => {
      if (FAIL_MODE === 'slow') { /* 2.5s stall applied by outer setTimeout */ }
      if (!item || (!item.isMediaImage && !item.isMediaVideo)) { res.writeHead(404); res.end(); return; }
      const imgPath = item.isMediaImage
        ? path.join(MEDIA_DIR, 'img_' + Math.abs(hashCode(item.name)) % 6 + '.jpg')
        : path.join(MEDIA_DIR, 'img_' + (Math.abs(hashCode(item.name)) % 6) + '.jpg');
      fs.readFile(imgPath, (err, buf) => {
        if (err) { res.writeHead(404); res.end(); return; }
        res.writeHead(200, { 'Content-Type': 'image/webp', 'Cache-Control': 'public, max-age=86400, immutable' });
        res.end(buf);
      });
    }, FAIL_MODE === 'slow' ? 2500 : 0);
    return;
  }
  if (p === '/api/view') {
    const target = u.searchParams.get('path') || '';
    const item = ITEMS.find((it) => it.path === target);
    if (item && item.isMediaImage) {
      fs.readFile(path.join(MEDIA_DIR, 'full_' + Math.abs(hashCode(item.name)) % 6 + '.jpg'), (err, buf) => {
        if (err) { res.writeHead(404); res.end(); return; }
        res.writeHead(200, { 'Content-Type': 'image/jpeg' });
        res.end(buf);
      });
    } else { res.writeHead(404); res.end(); }
    return;
  }
  if (p === '/api/download') { res.writeHead(200, { 'Content-Type': 'application/octet-stream' }); res.end('DATA'); return; }

  res.writeHead(404); res.end('Not found');
});

function hashCode(s) { let h = 0; for (let i = 0; i < s.length; i++) { h = (h << 5) - h + s.charCodeAt(i); h |= 0; } return h; }
function streamFile(res, file, type) {
  fs.readFile(file, (err, buf) => {
    if (err) { res.writeHead(404); res.end(); return; }
    res.writeHead(200, { 'Content-Type': type, 'Cache-Control': 'no-cache' });
    res.end(buf);
  });
}

server.listen(PORT, () => console.log(`Mock AirSlice server on http://127.0.0.1:${PORT} (failMode=${FAIL_MODE})`));
