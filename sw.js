// Lets the app open instantly and without internet. It only keeps copies of the app's own files;
// photos and voices are in IndexedDB (js/store.js) and are never touched here.
const CACHE = 'app';
const FILES = ['./', 'styles.css', 'manifest.webmanifest', 'icons/icon-192.png',
  ...['app', 'camera', 'film', 'gallery', 'hear', 'keep', 'pen', 'settings', 'store', 'toast', 'voice', 'warm'].map(f => `js/${f}.js`),
  ...[400, 500, 600].map(w => `fonts/inter-latin-${w}-normal.woff2`),
  ...[500, 600].map(w => `fonts/barlow-condensed-latin-${w}-normal.woff2`),
  ...['handwriting', 'instrument-sans-500', 'instrument-sans-600'].map(f => `fonts/${f}.woff2`)];

self.addEventListener('install', e => {
  self.skipWaiting();
  e.waitUntil(caches.open(CACHE).then(c => c.addAll(FILES.map(f => new Request(f, { cache: 'no-cache' })))));
});
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));

// answer from the copy, and refresh the copy for next time
self.addEventListener('fetch', e => {
  const r = e.request;
  if (r.method !== 'GET' || !r.url.startsWith(self.registration.scope)) return;
  const key = r.mode === 'navigate' ? self.registration.scope : r.url;
  const fresh = fetch(key, { cache: 'no-cache' }).then(async a => {
    if (a.ok) await (await caches.open(CACHE)).put(key, a.clone());
    return a;
  });
  e.waitUntil(fresh.catch(() => {}));
  e.respondWith(caches.match(key).then(a => a || fresh));
});
