const CACHE = 'n3-munchas-v14';
// Caminhos relativos funcionam tanto em http://localhost:3000/ quanto em GitHub Pages (/N3-Munchas/)
const INDEX = './index.html';
const ASSETS = [
  './',
  './index.html',
  './manifest.json',
  './icons/icon-192.png',
  './icons/icon-512.png',
  './fonts/bree-serif-400.woff2',
  './fonts/nunito-var.woff2',
  './vendor/jsQR.min.js',
];
const SPRITE_MANIFEST = './sprites/sprites.json';

// Pré-cache tolerante dos sprites: usa a lista `files` publicada em sprites.json.
// Se algum PNG faltar, o restante continua disponível offline e o app cai no glifo.
async function precacheSprites(cache) {
  try {
    const res = await fetch(SPRITE_MANIFEST, { cache: 'reload' });
    if (!res.ok) return;
    const data = await res.json();
    const files = Array.isArray(data.files) ? data.files : [];
    const urls = [SPRITE_MANIFEST, ...files.map((f) => `./sprites/${String(f).replace(/^\/+/, '')}`)];
    await Promise.allSettled(urls.map(async (url) => {
      try {
        const response = await fetch(url, { cache: 'reload' });
        if (response && response.ok) await cache.put(url, response);
      } catch (err) { /* arquivo opcional: o fetch em tempo de execução tenta de novo */ }
    }));
  } catch (err) { /* sem manifesto agora: o fetch em tempo de execução continua funcionando */ }
}

self.addEventListener('install', (e) => {
  e.waitUntil(
    caches.open(CACHE)
      .then(async (c) => {
        await c.addAll(ASSETS);
        await precacheSprites(c);
      })
      .then(() => self.skipWaiting())
  );
});

self.addEventListener('activate', (e) => {
  e.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((k) => k !== CACHE).map((k) => caches.delete(k))))
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (e) => {
  const req = e.request;
  if (req.method !== 'GET') return;

  const url = new URL(req.url);
  if (url.origin !== self.location.origin) return;

  // Navegação: rede primeiro para pegar sempre o HTML mais recente publicado;
  // sem rede, cai para o index.html guardado no cache (funciona offline).
  if (req.mode === 'navigate') {
    e.respondWith(
      fetch(req)
        .then(async (res) => {
          if (res && res.ok) {
            try {
              const copy = res.clone();
              const cache = await caches.open(CACHE);
              await cache.put(INDEX, copy);
            } catch (err) { /* cache opcional */ }
          }
          return res;
        })
        .catch(async () => (await caches.match(INDEX)) || (await caches.match('./')) || Response.error())
    );
    return;
  }

  // server-config.json é sempre buscado na rede (nunca do cache do SW),
  // para que a troca de servidor publicada no repositório valha na próxima abertura.
  if (url.pathname.endsWith('/server-config.json')) return;

  // /health do monitor de conexão: sempre rede, sem passar pelo cache do SW.
  if (url.pathname.endsWith('/health')) return;

  e.respondWith(
    caches.match(req).then((cached) => {
      if (cached) return cached;

      return fetch(req)
        .then((res) => {
          if (res && res.ok) {
            const copy = res.clone();
            caches.open(CACHE).then((c) => c.put(req, copy));
          }
          return res;
        })
        .catch(() => {
          if (req.mode === 'navigate') return caches.match('./index.html');
          return Response.error();
        });
    })
  );
});
