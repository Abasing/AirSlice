#!/usr/bin/env node
/** Byte-level simulation of KeepAliveHeaderPatcher vs the LF-only raw-string header
 *  used by sendFileNioChannelResponse, to prove thumbnails (<16KB) are swallowed. */

const CR = 13, LF = 10;
const MAX = 16 * 1024;

function findHeaderEnd(bytes) {
  for (let i = 0; i + 3 < bytes.length; i++) {
    if (bytes[i] === CR && bytes[i + 1] === LF && bytes[i + 2] === CR && bytes[i + 3] === LF) return i;
  }
  return -1;
}

// EXACT bytes the Kotlin raw-string template produces:
function kotlinRawStringHeader(mimeType, len, cacheControl) {
  const lines = [
    '',
    'HTTP/1.1 200 OK',
    `Content-Type: ${mimeType}`,
    `Content-Length: ${len}`,
    'Content-Disposition: inline; filename="x.webp"; filename*=UTF-8\'\'x.webp',
    `Cache-Control: ${cacheControl}`,
    'Connection: close',
    '',
  ];
  return lines.join('\n') + '\r\n';
}

function simulate(bodyLen) {
  let acc = Buffer.alloc(0);
  let buffering = true;
  let emitted = 0;
  const push = (buf) => {
    if (!buffering) { emitted += buf.length; return; }
    acc = Buffer.concat([acc, buf]);
    if (acc.length > MAX) {
      buffering = false;
      emitted += acc.length;
      acc = Buffer.alloc(0);
      return;
    }
    const end = findHeaderEnd(acc);
    if (end < 0) return; // still buffering — patcher never fires
    buffering = false;
    emitted += acc.length;
    acc = Buffer.alloc(0);
  };
  push(Buffer.from(kotlinRawStringHeader('image/webp', bodyLen, 'public, max-age=86400, immutable'), 'latin1'));
  if (buffering) push(Buffer.alloc(bodyLen, 0x77));
  return { emitted, swallowed: emitted === 0 };
}

for (const size of [4000, 12000, 16384, 20000, 400000, 800000]) {
  const r = simulate(size);
  console.log(`file body=${String(size).padStart(7)}B -> emitted=${String(r.emitted).padStart(7)}B ${r.swallowed ? '*** SWALLOWED (browser never receives a byte) ***' : 'delivered'}`);
}

const properHeader = 'HTTP/1.1 200 OK\r\nContent-Type: image/webp\r\nContent-Length: 4000\r\nCache-Control: public, max-age=86400, immutable\r\nConnection: close\r\n\r\n';
console.log('\nproper CRLF header findHeaderEnd:', findHeaderEnd(Buffer.from(properHeader, 'latin1')), '(>=0 = patcher catches it)');
const lfHeader = Buffer.from(kotlinRawStringHeader('image/webp', 4000, 'public'), 'latin1');
console.log('raw-string LF header findHeaderEnd:', findHeaderEnd(lfHeader), '(-1 = never found)');
console.log('raw-string header first bytes:', JSON.stringify(lfHeader.slice(0, 22).toString('latin1')));
