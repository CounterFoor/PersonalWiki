// 羽记 · Plume Web — service worker (offline app shell).
// Rules:
//  - cache ONLY the static app shell (same-origin GET outside /api/);
//  - NEVER cache /api/ responses — sync data is always read from the network;
//  - navigations are network-first so a fresh deploy shows up immediately,
//    falling back to the cached shell when offline.

const CACHE_NAME = 'plume-web-shell-v1';
const SHELL = [
  './',
  './index.html',
  './styles.css',
  './app.js',
  './manifest.webmanifest',
  './icons/icon.svg',
  './icons/icon-192.png',
  './icons/icon-512.png',
  './src/records.js',
  './src/storage.js',
  './src/idb-store.js',
  './src/store.js',
  './src/format.js',
  './src/markdown.js',
  './src/api.js',
  './src/sync-engine.js',
  './src/scheduler.js',
  './src/ui.js',
];

self.addEventListener('install', (event) => {
  event.waitUntil(
    (async () => {
      const cache = await caches.open(CACHE_NAME);
      // Pre-cache everything we can; a single missing file must not block install.
      await Promise.all(
        SHELL.map((url) =>
          cache.add(new Request(url, { cache: 'reload' })).catch(() => undefined)
        )
      );
      await self.skipWaiting();
    })()
  );
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    (async () => {
      const keys = await caches.keys();
      await Promise.all(
        keys.filter((k) => k.startsWith('plume-web-') && k !== CACHE_NAME).map((k) => caches.delete(k))
      );
      await self.clients.claim();
    })()
  );
});

self.addEventListener('fetch', (event) => {
  const req = event.request;
  if (req.method !== 'GET') return;
  let url;
  try {
    url = new URL(req.url);
  } catch {
    return;
  }
  if (url.origin !== self.location.origin) return; // never touch cross-origin traffic
  if (url.pathname.startsWith('/api/')) return; // never cache API responses

  // Navigations: network first, cached shell as offline fallback.
  if (req.mode === 'navigate') {
    event.respondWith(
      (async () => {
        try {
          const fresh = await fetch(req);
          if (fresh && fresh.ok) {
            const cache = await caches.open(CACHE_NAME);
            cache.put('./index.html', fresh.clone()).catch(() => undefined);
          }
          return fresh;
        } catch {
          const cache = await caches.open(CACHE_NAME);
          return (
            (await cache.match('./index.html')) ||
            (await cache.match('./')) ||
            new Response('<h1>羽记 · 离线</h1><p>当前没有网络，且应用外壳尚未缓存。</p>', {
              status: 503,
              headers: { 'Content-Type': 'text/html; charset=utf-8' },
            })
          );
        }
      })()
    );
    return;
  }

  // Static assets: stale-while-revalidate, cache only successful same-origin responses.
  event.respondWith(
    (async () => {
      const cache = await caches.open(CACHE_NAME);
      const cached = await cache.match(req, { ignoreSearch: true });
      const network = fetch(req)
        .then((res) => {
          if (res && res.ok && res.type === 'basic') {
            cache.put(req, res.clone()).catch(() => undefined);
          }
          return res;
        })
        .catch(() => undefined);
      if (cached) {
        event.waitUntil(network.catch(() => undefined));
        return cached;
      }
      const fresh = await network;
      if (fresh) return fresh;
      return new Response('', { status: 504, statusText: 'Offline and not cached' });
    })()
  );
});
