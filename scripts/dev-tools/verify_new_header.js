const CR = 13, LF = 10;
function findHeaderEnd(bytes) {
  for (let i = 0; i + 3 < bytes.length; i++) {
    if (bytes[i] === CR && bytes[i+1] === LF && bytes[i+2] === CR && bytes[i+3] === LF) return i;
  }
  return -1;
}
// Mirror of HttpHeaderFraming.buildFileResponseHeaders
function build(mime, len, disp, cache) {
  return 'HTTP/1.1 200 OK\r\nContent-Type: ' + mime + '\r\nContent-Length: ' + len +
    '\r\nContent-Disposition: ' + disp + '\r\nCache-Control: ' + cache + '\r\nConnection: close\r\n\r\n';
}
const hdr = build('image/webp', 4820, 'inline; filename="IMG_1.webp"; filename*=UTF-8\'\'IMG_1.webp', 'public, max-age=86400, immutable');
const bytes = Buffer.from(hdr, 'latin1');
console.log('starts with status line:', hdr.startsWith('HTTP/1.1 200 OK\r\n'));
console.log('findHeaderEnd:', findHeaderEnd(bytes), '== terminator index:', hdr.indexOf('\r\n\r\n'));
// small thumbnail body <16KB must now be emitted by the patcher
const MAX = 16*1024;
let acc = Buffer.alloc(0), buffering = true, emitted = 0;
const push = (buf) => { acc = Buffer.concat([acc, buf]); if (acc.length > MAX) { buffering=false; emitted += acc.length; acc=Buffer.alloc(0); return; } const e = findHeaderEnd(acc); if (e < 0) return; buffering=false; emitted += acc.length; acc = Buffer.alloc(0); };
push(bytes);
if (buffering) push(Buffer.alloc(4820, 0x77));
console.log('4820B thumbnail emitted bytes:', emitted, emitted === 4820 + bytes.length ? '=> DELIVERED (fixed)' : '=> STILL BROKEN');
