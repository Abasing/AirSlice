/**
 * Simulation test: exercises the REAL consumeNdjsonStream shipped inside
 * app/src/main/assets/web/app.js against the failure modes seen on real
 * devices (healthy stream, USB-tether truncation, garbage lines, empty
 * folder stream, header-only stream).
 *
 * The function source is extracted verbatim from app.js so the test runs
 * the exact code the guest browser runs.
 */
const fs = require('fs');
const path = require('path');

const appJsPath = path.join(__dirname, '..', '..', 'app', 'src', 'main', 'assets', 'web', 'app.js');
const source = fs.readFileSync(appJsPath, 'utf8');

// Extract the real function body
const fnStart = source.indexOf('async function consumeNdjsonStream(');
if (fnStart < 0) { console.error('FATAL: consumeNdjsonStream not found in app.js'); process.exit(1); }
const fnEnd = source.indexOf('\n    }', fnStart);
const fnSource = source.slice(fnStart, fnEnd + 6);

// Minimal i18n stub mirroring the keys the function touches
const t = {
  streamTruncated: 'The folder listing was cut off mid-transfer — refreshing automatically…'
};

// Build the function in a sandbox context. consumeNdjsonStream calls its
// closure sibling splitGluedRecords (glued-record recovery), so extract that
// helper too and declare it in the same sandbox scope.
const helperStart = source.indexOf('function splitGluedRecords(');
let helperSource = '';
if (helperStart >= 0) {
    const helperEnd = source.indexOf('\n    }', helperStart);
    helperSource = source.slice(helperStart, helperEnd + 6) + '\n';
}
const factory = new Function('t', `${helperSource}return (${fnSource});`);
const consumeNdjsonStream = factory(t);

function ndjsonResponse(lines, { truncateAfterBytes = null } = {}) {
  const payload = lines.join('\n') + '\n';
  const bytes = new TextEncoder().encode(payload);
  const cut = truncateAfterBytes != null ? Math.min(truncateAfterBytes, bytes.length) : bytes.length;
  let sent = 0;
  return {
    body: {
      getReader() {
        return {
          async read() {
            if (sent >= cut) return { done: true, value: undefined };
            const chunk = bytes.slice(sent, Math.min(sent + 7, cut)); // tiny chunks stress the buffer splitter
            sent += chunk.length;
            return { done: false, value: chunk };
          }
        };
      }
    }
  };
}

const results = [];
function check(name, cond, extra) {
  results.push({ name, pass: !!cond, extra });
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${extra ? '  → ' + extra : ''}`);
}

(async () => {
  // 1. Healthy stream with items
  {
    const header = [], items = [], done = [];
    const res = ndjsonResponse([
      '{"header":true,"currentPath":"/storage/emulated/0","parentPath":null,"folderName":"Internal Storage","totalItems":2,"permissionLimited":false,"diagnostic":"ok","storageAccessGranted":true,"sharedFolderCount":0}',
      '{"name":"DCIM","path":"/storage/emulated/0/DCIM","isDirectory":true,"sizeBytes":0,"formattedSize":"Folder","lastModified":1,"formattedDate":"x","lastAccessedMillis":1,"formattedAccessDate":"x","mimeType":"folder","isMediaImage":false,"isMediaVideo":false}',
      '{"name":"movie.mp4","path":"/storage/emulated/0/movie.mp4","isDirectory":false,"sizeBytes":10,"formattedSize":"10 B","lastModified":1,"formattedDate":"x","lastAccessedMillis":1,"formattedAccessDate":"x","mimeType":"video/mp4","isMediaImage":false,"isMediaVideo":true}',
      '{"done":true,"totalItems":2}'
    ]);
    await consumeNdjsonStream(res, {
      onHeader: r => header.push(r),
      onItem: r => items.push(r),
      onDone: r => done.push(r)
    });
    check('healthy stream: header parsed', header.length === 1 && header[0].diagnostic === 'ok');
    check('healthy stream: 2 items parsed', items.length === 2);
    check('healthy stream: done parsed', done.length === 1 && done[0].done === true);
  }

  // 2. Truncated stream (USB tether cut mid-transfer): must THROW now
  {
    let threw = false;
    try {
      const res = ndjsonResponse([
        '{"header":true,"currentPath":"/storage/emulated/0","parentPath":null,"folderName":"Internal Storage","totalItems":2,"permissionLimited":false,"diagnostic":"ok","storageAccessGranted":true,"sharedFolderCount":0}',
        '{"name":"DCIM","path":"/storage/emulated/0/DCIM","isDirectory":true'
      ]);
      await consumeNdjsonStream(res, { onHeader: () => {}, onItem: () => {}, onDone: () => {} });
    } catch (err) { threw = err.truncated === true; }
    check('truncated stream: throws truncated error (was: silent empty)', threw);
  }

  // 3. Header-only stream that never sends done (server died after header)
  {
    let threw = false;
    try {
      const res = ndjsonResponse([
        '{"header":true,"currentPath":"/storage/emulated/0","parentPath":null,"folderName":"Internal Storage","totalItems":0,"permissionLimited":true,"diagnostic":"scan_denied","storageAccessGranted":true,"sharedFolderCount":0}'
      ]);
      await consumeNdjsonStream(res, { onHeader: () => {}, onItem: () => {}, onDone: () => {} });
    } catch (err) { threw = err.truncated === true; }
    check('header-only stream: throws truncated error (was: silent empty)', threw);
  }

  // 4. Garbage lines interleaved: skipped with counters, stream completes
  {
    const items = [], done = [];
    const res = ndjsonResponse([
      '<<<GARBAGE FROM PROXY>>>',
      '{"header":true,"currentPath":"/x","parentPath":null,"folderName":"F","totalItems":1,"permissionLimited":false,"diagnostic":"ok","storageAccessGranted":true,"sharedFolderCount":0}',
      'not json at all',
      '{"name":"a.txt","path":"/x/a.txt","isDirectory":false,"sizeBytes":1,"formattedSize":"1 B","lastModified":1,"formattedDate":"x","lastAccessedMillis":1,"formattedAccessDate":"x","mimeType":"text/plain","isMediaImage":false,"isMediaVideo":false}',
      '{"done":true,"totalItems":1}'
    ]);
    await consumeNdjsonStream(res, {
      onHeader: () => {}, onItem: r => items.push(r), onDone: r => done.push(r)
    });
    check('garbage lines: items still parsed', items.length === 1);
    check('garbage lines: stream completes with done', done.length === 1);
  }

  // 5. The historically poisoned case: server sends empty root WITH scan_denied flag
  {
    const header = [], items = [];
    const res = ndjsonResponse([
      '{"header":true,"currentPath":"/storage/emulated/0","parentPath":null,"folderName":"Internal Storage","totalItems":0,"permissionLimited":true,"diagnostic":"scan_denied","storageAccessGranted":true,"sharedFolderCount":0}',
      '{"done":true,"totalItems":0}'
    ]);
    await consumeNdjsonStream(res, {
      onHeader: r => header.push(r),
      onItem: r => items.push(r),
      onDone: () => {}
    });
    check('empty+diagnostic stream: header carries diagnostic for honest card', header.length === 1 && header[0].permissionLimited === true && header[0].diagnostic === 'scan_denied');
    check('empty+diagnostic stream: zero items (guest will see explainer, not bare empty)', items.length === 0);
  }

  const failed = results.filter(r => !r.pass).length;
  console.log(`\nNDJSON client simulation: ${results.length - failed}/${results.length} passed`);
  process.exit(failed > 0 ? 1 : 0);
})();
