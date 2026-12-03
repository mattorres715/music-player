// App-shell cache. Ship the next release as music-v7 (and js/version.js) so
// activate() drops this cache instead of mixing old and new files.
const CACHE_NAME = 'music-v6';

const ASSETS = [
  './',
  './index.html',
  './manifest.json',
  './css/app.css',
  './js/version.js',
  './js/id3.js',
  './js/db.js',
  './js/library.js',
  './js/files.js',
  './js/titles.js',
  './js/opfs.js',
  './js/deadline.js',
  './js/virtual.js',
  './js/player.js',
  './js/app.js',
  './icons/icon-192.png',
  './icons/icon-512.png',
  './icons/icon-maskable-192.png',
  './icons/icon-maskable-512.png',
];

let importInProgress = false;

self.addEventListener('install', (event) => {
  // Do not skipWaiting here. Activating a new worker mid-import can change
  // which files the page receives. The page asks us to take over only when idle.
  event.waitUntil(caches.open(CACHE_NAME).then((cache) => cache.addAll(ASSETS)));
});

self.addEventListener('message', (event) => {
  const data = event.data;
  if (data && data.type === 'importing') {
    importInProgress = !!data.value;
    return;
  }
  if (data === 'SKIP_WAITING' && !importInProgress) self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((key) => key !== CACHE_NAME).map((key) => caches.delete(key))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;
  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;

  event.respondWith((async () => {
    if (req.mode === 'navigate') {
      try {
        const fresh = await fetch(req);
        const cache = await caches.open(CACHE_NAME);
        cache.put('./index.html', fresh.clone());
        return fresh;
      } catch {
        return (await caches.match('./index.html')) || (await caches.match('./'));
      }
    }

    const cached = await caches.match(req);
    if (cached) return cached;
    try {
      const fresh = await fetch(req);
      if (fresh.ok) {
        const cache = await caches.open(CACHE_NAME);
        cache.put(req, fresh.clone());
      }
      return fresh;
    } catch (err) {
      const fallback = await caches.match(req);
      if (fallback) return fallback;
      throw err;
    }
  })());
});
