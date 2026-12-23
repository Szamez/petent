// Pliki strony: najpierw sieć (żeby poprawki docierały od razu), a bez internetu ostatnia zapisana kopia. Danymi zajmuje się app.js.
const N = 'petent-strona';
const PLIKI = ['./', 'app.js', 'logika.js', 'styl.css', 'ikona.svg', 'manifest.webmanifest', 'czcionki/barlow_regular.woff2', 'czcionki/barlow_medium.woff2', 'czcionki/barlow_semibold.woff2', 'czcionki/barlowcondensed_semibold.woff2'];
self.addEventListener('install', e => { self.skipWaiting(); e.waitUntil(caches.open(N).then(c => c.addAll(PLIKI))); });
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', e => {
  const u = new URL(e.request.url);
  if (e.request.method !== 'GET' || u.origin !== location.origin || !u.href.startsWith(self.registration.scope) || u.pathname.includes('/dane/')) return;
  e.respondWith((async () => {
    const c = await caches.open(N);
    try { const r = await fetch(e.request, {cache: 'no-cache'}); if (r.ok) c.put(e.request, r.clone()); return r; }
    catch (b) { const z = await c.match(e.request, {ignoreSearch: true}); if (z) return z; throw b; }
  })());
});
