/*
 * Opens /wholesale/salesman-orders/ without a connection (MOB-02). Scope: that page only. It keeps the page and the app's static
 * files, whose names change with every release. It never touches /api: business data is kept by the page itself, with an expiry.
 */
const CACHE = "meno-field-v1";
const PAGE = "/wholesale/salesman-orders/";
const isStatic = (url) => url.origin === self.location.origin && url.pathname.startsWith("/_next/static/");

self.addEventListener("install", (e) => {
  e.waitUntil(caches.open(CACHE).then((c) => c.add(PAGE)).then(() => self.skipWaiting()));
});
self.addEventListener("activate", (e) => e.waitUntil(self.clients.claim()));

// The files the page loaded before this worker was there. Files of earlier releases go.
self.addEventListener("message", (e) => {
  const files = (e.data?.keep ?? []).filter((u) => isStatic(new URL(u)));
  if (!files.length) return;
  e.waitUntil(
    caches.open(CACHE).then(async (c) => {
      const wanted = new Set(files);
      for (const r of await c.keys()) if (isStatic(new URL(r.url)) && !wanted.has(r.url)) await c.delete(r);
      await Promise.all(files.map(async (u) => (await c.match(u)) ?? c.add(u)));
    }),
  );
});

self.addEventListener("fetch", (e) => {
  const url = new URL(e.request.url);
  if (e.request.method !== "GET") return;
  if (e.request.mode === "navigate" && url.pathname === PAGE) {
    e.respondWith(
      fetch(e.request)
        .then((res) => {
          if (res.ok) {
            const copy = res.clone();
            e.waitUntil(caches.open(CACHE).then((c) => c.put(PAGE, copy)));
          }
          return res;
        })
        .catch(() => caches.match(PAGE).then((kept) => kept ?? Response.error())),
    );
  } else if (isStatic(url)) {
    e.respondWith(
      caches.match(e.request).then(
        (kept) =>
          kept ??
          fetch(e.request).then((res) => {
            if (res.ok) {
              const copy = res.clone();
              e.waitUntil(caches.open(CACHE).then((c) => c.put(e.request, copy)));
            }
            return res;
          }),
      ),
    );
  }
});
