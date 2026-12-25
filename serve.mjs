// A tiny static server for trying the app on this computer: node serve.mjs [port]
import { createServer } from 'node:http';
import { readFile } from 'node:fs/promises';
import { extname, join, normalize, sep } from 'node:path';
import { fileURLToPath } from 'node:url';
const root = fileURLToPath(new URL('.', import.meta.url));
const TYPES = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.webmanifest': 'application/manifest+json', '.png': 'image/png', '.woff2': 'font/woff2' };
export const serve = port => new Promise(ok => {
  const s = createServer(async (q, a) => {
    try {
      let p = normalize(join(root, decodeURIComponent(new URL(q.url, 'http://x').pathname)));
      if (!(p + sep).startsWith(root)) throw 0;
      if (p.endsWith(sep)) p += 'index.html';
      const body = await readFile(p);
      a.writeHead(200, { 'content-type': TYPES[extname(p)] ?? 'application/octet-stream' }).end(body);
    } catch { a.writeHead(404).end('Not found') }
  }).listen(port, '127.0.0.1', () => ok(s));
});
if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const port = Number(process.argv[2]) || 8080;
  await serve(port);
  console.log(`http://localhost:${port}`);
}
