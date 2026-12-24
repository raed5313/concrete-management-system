const CACHE_NAME = "atlas-shell-live-20261224-v18";
const APP_SHELL = [
  "./index.html",
  "./manifest.webmanifest",
  "./icons/atlas.svg",
  "./assets/atlas-logo.svg"
];
const INDEX_URL = new URL("./index.html", self.registration.scope).href;

self.addEventListener("message", event => {
  if (event.data && event.data.type === "SKIP_WAITING") self.skipWaiting();
});

// لا نفعّل النسخة الجديدة إلا بعد تخزين صفحة النظام الأساسية بنجاح.
self.addEventListener("install", event => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE_NAME);
    const response = await fetch(new Request(INDEX_URL, { cache: "no-store" }));
    if (!response || !response.ok) throw new Error("ATLAS_APP_SHELL_FETCH_FAILED");
    await cache.put(INDEX_URL, response.clone());
    await Promise.allSettled(APP_SHELL.filter(path => path !== "./index.html").map(async path => {
      const assetUrl = new URL(path, self.registration.scope).href;
      const assetResponse = await fetch(new Request(assetUrl, { cache: "reload" }));
      if (assetResponse && assetResponse.ok) await cache.put(assetUrl, assetResponse);
    }));
    await self.skipWaiting();
  })());
});

self.addEventListener("activate", event => {
  event.waitUntil((async () => {
    const current = await caches.open(CACHE_NAME);
    const currentIndex = await current.match(INDEX_URL);
    // حماية إضافية: لا تمسح أي نسخة سابقة إذا لم تكن الصفحة الجديدة مكتملة.
    if (!currentIndex) return;
    const keys = await caches.keys();
    await Promise.all(keys
      .filter(key => key.startsWith("atlas-shell-") && key !== CACHE_NAME)
      .map(key => caches.delete(key)));
    await self.clients.claim();
  })());
});

self.addEventListener("fetch", event => {
  const request = event.request;
  if (request.method !== "GET") return;
  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;

  if (request.mode === "navigate") {
    event.respondWith((async () => {
      const cache = await caches.open(CACHE_NAME);
      let cached = await cache.match(INDEX_URL);

      // إذا لم تكتمل النسخة الحالية، استرجع آخر صفحة محفوظة من أي إصدار سابق.
      if (!cached) {
        const keys = await caches.keys();
        for (const key of keys.filter(name => name.startsWith("atlas-shell-") && name !== CACHE_NAME).reverse()) {
          const previous = await caches.open(key);
          cached = await previous.match(INDEX_URL);
          if (cached) break;
        }
      }

      const networkUpdate = fetch(new Request(request, { cache: "no-store" }))
        .then(async response => {
          if (response && response.ok) await cache.put(INDEX_URL, response.clone());
          return response;
        });

      if (cached) {
        event.waitUntil(networkUpdate.then(() => undefined).catch(() => undefined));
        return cached;
      }

      try {
        const response = await networkUpdate;
        if (response && response.ok) return response;
      } catch (_) {}

      // آخر مسار احتياطي: لا نرجع Response.error ما دامت نسخة محفوظة موجودة.
      const keys = await caches.keys();
      for (const key of keys.filter(name => name.startsWith("atlas-shell-")).reverse()) {
        const previous = await caches.open(key);
        const fallback = await previous.match(INDEX_URL);
        if (fallback) return fallback;
      }
      return new Response("تعذر تحميل نظام أطلس. تحقق من اتصال الإنترنت ثم أعد المحاولة.", {
        status: 503,
        headers: { "Content-Type": "text/plain; charset=utf-8", "Cache-Control": "no-store" }
      });
    })());
  }
});
