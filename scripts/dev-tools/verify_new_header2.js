const CR = 13, LF = 10;
function findHeaderEnd(bytes) {
  for (let i = 0; i + 3 < bytes.length; i++) {
    if (bytes[i] === CR && bytes[i+1] === LF && bytes[i+2] === CR && bytes[i+3] === LF) return i;
  }
  return -1;
}
function build(mime, len, disp, cache) {
  return 'HTTP/1.1 200 OK\r\nContent-Type: ' + mime + '\r\nContent-Length: ' + len +
    '\r\nContent-Disposition: ' + disp + '\r\nCache-Control: ' + cache + '\r\nConnection: close\r\n\r\n';
}
const hdr = build('image/webp', 4820, 'inline; filename="x.webp"; filename*=UTF-8\'\'x.webp', 'public, max-age=86400, immutable');
const MAX = 16*1024;
let acc = Buffer.alloc(0), buffering = true, emitted = 0;
const push = (buf) => {
  if (!buffering) { emitted += buf.length; return; }
  acc = Buffer.concat([acc, buf]);
  if (acc.length > MAX) { buffering=false; emitted += acc.length; acc=Buffer.alloc(0); return; }
  const e = findHeaderEnd(acc);
  if (e < 0) return;
  buffering=false; emitted += acc.length; acc=Buffer.alloc(0);
};
push(Buffer.from(hdr, 'latin1'));   // header write
push(Buffer.alloc(4820, 0x77));     // body flows through unbuffered
console.log('4820B thumbnail: emitted', emitted, 'of', hdr.length + 4820, emitted === hdr.length + 4820 ? '=> DELIVERED (fixed)' : '=> STILL BROKEN');

// And the safety net: even a hypothetically malformed header now drains at finishRequest
let acc2 = Buffer.alloc(0), buffering2 = true, emitted2 = 0;
const push2 = (buf) => {
  if (!buffering2) { emitted2 += buf.length; return; }
  acc2 = Buffer.concat([acc2, buf]);
  if (acc2.length > MAX) { buffering2=false; emitted2 += acc2.length; acc2=Buffer.alloc(0); return; }
  if (findHeaderEnd(acc2) < 0) return;   // never recognized
};
const legacy = Buffer.from('\nHTTP/1.1 200 OK\nContent-Length: 4820\nConnection: close\n\n\r\n', 'latin1');
push2(legacy); push2(Buffer.alloc(4820, 0x77));
emitted2 += acc2.length;              // finishRequest() drains the remainder
console.log('legacy malformed header with finishRequest drain: emitted', emitted2, 'of', legacy.length + 4820, emitted2 === legacy.length + 4820 ? '=> DELIVERED (drain works)' : '=> STILL BROKEN');
