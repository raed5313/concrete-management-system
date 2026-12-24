const CACHE_NAME = "atlas-shell-live-20261224-v15";
const APP_SHELL = [
  "./index.html",
  "./manifest.webmanifest",
  "./icons/atlas.svg",
  "./assets/atlas-logo.svg"
];

self.addEventListener("message", event => {
  if (event.data && event.data.type === "SKIP_WAITING") self.skipWaiting();
});

self.addEventListener("install", event => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE_NAME);
    await Promise.allSettled(APP_SHELL.map(path => cache.add(new Request(path, { cache: "reload" }))));
    await self.skipWaiting();
  })());
});

self.addEventListener("activate", event => {
  event.waitUntil((async () => {
    const keys = await caches.keys();
    await Promise.all(keys.filter(key => key.startsWith("atlas-shell-") && key !== CACHE_NAME).map(key => caches.delete(key)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", event => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;

  // Navigation: show the last complete app shell immediately, then refresh its cache.
  // This avoids a blank loading screen during manual refreshes while keeping role/hash
  // routing in the URL and ensuring the next open receives the newest deployed shell.
  if (request.mode === "navigate") {
    event.respondWith((async () => {
      const cache = await caches.open(CACHE_NAME);
      const cached = await cache.match("./index.html");
      const networkUpdate = fetch(new Request(request, { cache: "no-store" }))
        .then(async response => {
          if (response && response.ok) await cache.put("./index.html", response.clone());
          return response;
        });
      if (cached) {
        event.waitUntil(networkUpdate.then(() => undefined).catch(() => undefined));
        return cached;
      }
      try { return await networkUpdate; }
      catch (_) { return Response.error(); }
    })());
  }
});
