/*
 * The patient app's service worker, for the pages under /care/. It keeps the app's pages and files so that
 * it opens without a network, and nothing else: answers of the backend (appointments, messages, tokens) go
 * to another address and are never stored here, nor are pages of staff.
 */
const VERSION = "care-v1";
const OFFLINE = "/offline";

self.addEventListener("install", (event) => {
  event.waitUntil(
    caches
      .open(VERSION)
      .then((cache) => cache.add(new Request(OFFLINE, { cache: "reload" })))
      .then(() => self.skipWaiting()),
  );
});

self.addEventListener("activate", (event) => {
  event.waitUntil(
    caches
      .keys()
      .then((names) => Promise.all(names.filter((name) => name !== VERSION).map((name) => caches.delete(name))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener("fetch", (event) => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== "GET" || url.origin !== self.location.origin) {
    return; // the backend and everything else: straight to the network
  }
  if (url.pathname.startsWith("/_next/static/") || url.pathname.startsWith("/app-icon/")) {
    event.respondWith(cacheFirst(request)); // names change with their content
  } else if (request.mode === "navigate" && url.pathname.startsWith("/care/")) {
    event.respondWith(networkFirst(request, url));
  }
});

async function cacheFirst(request) {
  const cached = await caches.match(request);
  if (cached) {
    return cached;
  }
  const response = await fetch(request);
  if (response.ok) {
    const cache = await caches.open(VERSION);
    await cache.put(request, response.clone());
  }
  return response;
}

/** The page as it is now; without a network, as it was last time, or the hospital's start page, or a note. */
async function networkFirst(request, url) {
  const cache = await caches.open(VERSION);
  try {
    const response = await fetch(request);
    if (response.ok && response.type === "basic") {
      await cache.put(url.pathname, response.clone());
    }
    return response;
  } catch {
    const hospital = url.pathname.split("/").slice(0, 3).join("/");
    return (
      (await cache.match(url.pathname)) ??
      (await cache.match(hospital)) ??
      (await cache.match(OFFLINE)) ??
      Response.error()
    );
  }
}
