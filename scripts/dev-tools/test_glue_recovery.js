// Recovery test: the NEW consumeNdjsonStream (develop, post-glue-fix) must
// recover listings from lines whose separators were stripped in transit.
// The reader functions are copied verbatim from app/src/main/assets/web/app.js.
'use strict';
const fs = require('fs');

// --- extract the real functions from app.js to avoid drift ---
const appjs = fs.readFileSync('/home/z/my-project/AirSlice/app/src/main/assets/web/app.js', 'utf8');
function extract(name, prefix) {
  const kw = (prefix || '') + 'function ' + name;
  const start = appjs.indexOf(kw);
  if (start < 0) throw new Error('function not found: ' + name);
  let depth = 0, i = appjs.indexOf('{', start);
  let j = i;
  for (; j < appjs.length; j++) {
    if (appjs[j] === '{') depth++;
    else if (appjs[j] === '}') { depth--; if (depth === 0) break; }
  }
  return appjs.slice(start, j + 1);
}
const splitGluedRecords = new Function('return ' + extract('splitGluedRecords'))();
const t = { streamTruncated: 'truncated' };
// Extracted verbatim (async fn). t is provided via parameter injection below.
const consumeNdjsonStreamSrc = extract('consumeNdjsonStream', 'async ');
const consumeNdjsonStream = new Function('t', 'splitGluedRecords', 'return ' + consumeNdjsonStreamSrc)(t, splitGluedRecords);

function buildLines(nItems) {
  const lines = [];
  lines.push(JSON.stringify({ header: true, currentPath: '/storage/emulated/0', parentPath: null, folderName: '0', totalItems: nItems, permissionLimited: false, diagnostic: 'ok', storageAccessGranted: true, sharedFolderCount: 2, deviceName: 'SM-S908U1', hostScanHealthy: true }));
  for (let i = 0; i < nItems; i++) {
    lines.push(JSON.stringify({
      name: i === 0 ? 'Ai' : 'Folder' + i,
      path: '/storage/emulated/0/' + (i === 0 ? 'Ai' : 'Folder' + i),
      isDirectory: true, sizeBytes: 0, formattedSize: 'Folder',
      lastModified: 1791465710609 + i, formattedDate: '2026-10-08 14:41',
      lastAccessedMillis: 1791465710609 + i, formattedAccessDate: '2026-10-08 14:41',
      mimeType: null, isMediaImage: false, isMediaVideo: false,
    }));
  }
  lines.push(JSON.stringify({ done: true, totalItems: nItems, sentItems: nItems }));
  return lines;
}

function streamFromChunks(chunks) {
  const enc = new TextEncoder();
  let i = 0;
  return { body: { getReader() { return { async read() { if (i < chunks.length) return { done: false, value: enc.encode(chunks[i++]) }; return { done: true, value: undefined }; } }; } } };
}

async function run(label, chunks, expect) {
  const items = [];
  const stats = { parseErrors: 0, glueRecovered: 0, firstMalformed: '', firstMalformedLength: 0 };
  let outcome;
  try {
    await consumeNdjsonStream(streamFromChunks(chunks), {
      onHeader() {}, onDone() {}, onItem(i) { items.push(i); },
    }, stats);
    outcome = 'completed';
  } catch (e) {
    outcome = e.truncated ? 'truncated-throw' : 'throw';
  }
  const ok = items.length === expect.items && outcome === expect.outcome && stats.parseErrors === expect.bad;
  console.log(`${ok ? 'PASS' : 'FAIL'} [${label}] got=${items.length} bad=${stats.parseErrors} recovered=${stats.glueRecovered} outcome=${outcome}`);
  if (!ok) console.log(`   expected got=${expect.items} bad=${expect.bad} outcome=${expect.outcome}`);
  return ok;
}

(async () => {
  const lines = buildLines(31);
  const header = lines[0], done = lines[lines.length - 1], items = lines.slice(1, -1);
  let allPass = true;

  // The exact field-observed corruption: items glued, header + done intact
  allPass &= await run('A items-glued (field case)', [header + '\n' + items.join('') + '\n' + done + '\n'], { items: 31, bad: 0, outcome: 'completed' });
  // Whole body glued incl. header (worst-case middlebox)
  allPass &= await run('G all-glued', [lines.join('') + '\n'], { items: 31, bad: 0, outcome: 'completed' });
  // Glued items with trailing hex chunk-glue after each record
  allPass &= await run('H1 glued-with-trailing-hex', [header + '\n' + items.map(i => i + (Buffer.byteLength(i) + 2).toString(16)).join('') + done + '\n'], { items: 31, bad: 0, outcome: 'completed' });
  // Realistic chunk-heads-visible (TE header stripped, framing stays, read-until-close):
  // the listing must still render even though the hex heads pollute the console.
  const framed = `${(Buffer.byteLength(header) + 2).toString(16)}\r\n${header}\r\n\r\n`
    + items.map(i => `${(Buffer.byteLength(i) + 2).toString(16)}\r\n${i}\r\n\r\n`).join('')
    + `${(Buffer.byteLength(done) + 2).toString(16)}\r\n${done}\r\n\r\n0\r\n\r\n`;
  allPass &= await run('H2 chunk-heads-visible', [framed], { items: 31, bad: 0, outcome: 'completed' });
  // Intact CRLF-terminated stream (new server framing)
  allPass &= await run('CRLF intact', [lines.join('\r\n') + '\r\n'], { items: 31, bad: 0, outcome: 'completed' });
  // Intact LF stream — unchanged behavior
  allPass &= await run('B intact LF', [lines.join('\n') + '\n'], { items: 31, bad: 0, outcome: 'completed' });
  // Names with braces/escapes inside strings must not confuse the scanner
  const tricky = lines.map(l => l.replace('"name":"Ai"', '"name":"Ai {weird} \\"braces\\""'));
  allPass &= await run('I braces-in-strings', [tricky.join('\n') + '\n'], { items: 31, bad: 0, outcome: 'completed' });
  // Truly cut mid-record (partial JSON, nothing recoverable) → old card path
  allPass &= await run('J hard-mid-record-cut', [header + '\n' + items[0].slice(0, 120) + '\n' + done + '\n'], { items: 0, bad: 1, outcome: 'completed' });
  // Tail without trailing newline (develop already flushed the tail)
  allPass &= await run('K no-trailing-newline', [lines.join('\n')], { items: 31, bad: 0, outcome: 'completed' });
  // Arabic/emoji folder names glued across a chunk boundary
  const uni = lines.map(l => l.replace('"name":"Ai"', '"name":"صور 📷 {x}"'));
  allPass &= await run('L unicode-glued', [uni.slice(0, 16).join('\n') + '\n' + uni.slice(16).join('') + '\n' + done + '\n'], { items: 31, bad: 0, outcome: 'completed' });

  console.log(allPass ? 'ALL PASS' : 'SOME FAILED');
  process.exit(allPass ? 0 : 1);
})();
