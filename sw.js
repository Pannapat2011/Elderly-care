/* FamilyCare service worker: เปิดได้แม้เน็ตหลุด + รับแจ้งเตือนฉุกเฉินแม้ปิดแอป */
const V = 'fc-v3.0.3', SHELL = ['./', 'manifest.webmanifest', 'icons/icon-192.png', 'icons/badge.png'];
const CDN = ['https://cdn.jsdelivr.net/npm/mqtt@5.18.1/dist/mqtt.min.js', 'https://cdn.jsdelivr.net/npm/@fortawesome/fontawesome-free@6.5.2/css/all.min.css',
  'https://cdn.jsdelivr.net/npm/@fortawesome/fontawesome-free@6.5.2/webfonts/fa-solid-900.woff2', 'https://cdn.jsdelivr.net/npm/@fortawesome/fontawesome-free@6.5.2/webfonts/fa-regular-400.woff2'];
const CACHE_HOSTS = ['cdn.jsdelivr.net', 'unpkg.com', 'cdnjs.cloudflare.com', 'fonts.googleapis.com', 'fonts.gstatic.com', 'images.unsplash.com'];

self.addEventListener('install', e => e.waitUntil((async () => {
  const c = await caches.open(V); await c.addAll(SHELL); await Promise.all(CDN.map(u => c.add(u).catch(() => {}))); self.skipWaiting();
})()));
self.addEventListener('activate', e => e.waitUntil((async () => {
  for (const k of await caches.keys()) if (k.startsWith('fc-v') && k !== V) await caches.delete(k); await self.clients.claim();
})()));
self.addEventListener('fetch', e => {
  const r = e.request, u = new URL(r.url); if (r.method !== 'GET') return;
  if (r.mode === 'navigate') {          // หน้าเว็บ: เอาตัวใหม่ก่อน ถ้าเน็ตช้าเกิน 4 วินาทีหรือหลุด ใช้ตัวที่เก็บไว้
    e.respondWith((async () => {
      const c = await caches.open(V), net = fetch(r).then(x => { if (x.ok) c.put('./', x.clone()); return x; });
      const old = await c.match('./'); if (!old) return net;
      return Promise.race([net.catch(() => old), new Promise(res => setTimeout(() => res(old), 4000))]).then(x => x.clone ? x.clone() : x);
    })()); return;
  }
  if (u.origin === location.origin || CACHE_HOSTS.includes(u.host)) e.respondWith((async () => {
    const c = await caches.open(V), hit = await c.match(r); if (hit) return hit;
    const x = await fetch(r); if (x.ok || x.type === 'opaque') c.put(r, x.clone()).catch(() => {}); return x;
  })());
});

/* ---- push ---- */
function kv(mode, fn) { return new Promise((res, rej) => { const o = indexedDB.open('familycare', 1); o.onupgradeneeded = () => o.result.createObjectStore('kv'); o.onerror = () => rej(o.error); o.onsuccess = () => { const q = fn(o.result.transaction('kv', mode).objectStore('kv')); q.onsuccess = () => res(q.result); q.onerror = () => rej(q.error); }; }); }
const conf = () => kv('readonly', s => s.get('push')).catch(() => null);
async function api(c, p) { const b = new URLSearchParams(); b.append('data', JSON.stringify(Object.assign({ token: c.token }, p))); const r = await fetch(c.url, { method: 'POST', body: b }); return r.json(); }
const TEXT = {
  SOS: n => ['ฉุกเฉิน: ' + n + ' กดขอความช่วยเหลือ', 'แตะเพื่อดูตำแหน่งและวิดีโอคอล'], INACTIVITY: n => [n + ' ไม่ได้ใช้หน้าจอนานผิดปกติ', 'ลองโทรหรือวิดีโอคอลไปดู'],
  offline: n => ['หน้าจอของ' + n + ' ขาดการติดต่อ', 'ตรวจสอบไฟและอินเทอร์เน็ตที่บ้าน'], call_request: n => [n + ' อยากให้โทรกลับ', 'แตะเพื่อโทรหา'],
  pill_missed: (n, d) => [n + ' ยังไม่ได้ทานยา', d.text || ''], health_flag: (n, d) => ['ค่าสุขภาพของ' + n + ' ต้องระวัง', d.text || ''], mood_low: (n, d) => [n + ' รู้สึก' + (d.text || 'ไม่ค่อยดี'), 'โทรไปคุยสักหน่อยไหม'],
  test: () => ['แจ้งเตือนใช้งานได้แล้ว', 'ถ้ามี SOS จะเด้งขึ้นมาแบบนี้']
};
self.addEventListener('push', e => e.waitUntil((async () => {
  const c = await conf(), base = { icon: 'icons/icon-192.png', badge: 'icons/badge.png', renotify: true, lang: 'th' }; let shown = 0;
  try {
    if (!c) throw 0;
    const r = await api(c, { action: 'alerts' }), last = (await kv('readonly', s => s.get('pushLast')).catch(() => 0)) || 0, now = r.now || Date.now();
    const list = (r.alerts || []).filter(a => now - a.ts < 864e5 && (a.ts > last || (a.type === 'SOS' && !a.ackBy && now - a.ts < 3600e3))).slice(0, 4);
    for (const a of list.reverse()) {
      if (a.ackBy) continue; const t = (TEXT[a.type] || TEXT.test)(c.name || 'ผู้สูงอายุ', a.data || {}), hot = a.type === 'SOS' || a.type === 'INACTIVITY';
      await self.registration.showNotification(t[0], Object.assign({}, base, { body: t[1], tag: 'fc-' + a.aid, timestamp: a.ts, requireInteraction: hot, vibrate: hot ? [500, 200, 500, 200, 500, 200, 900] : [200], data: { aid: a.aid, type: a.type }, actions: hot ? [{ action: 'ack', title: 'รับทราบ กำลังไป' }, { action: 'open', title: 'เปิดดู' }] : [] })); shown++;
    }
    if ((r.alerts || []).length) await kv('readwrite', s => s.put(Math.max(last, ...r.alerts.map(a => a.ts)), 'pushLast'));
  } catch (err) { /* เน็ตไม่ดี: แจ้งแบบทั่วไปแทน อย่าเงียบ */ }
  if (!shown) await self.registration.showNotification('มีการแจ้งเตือนจาก FamilyCare', Object.assign({}, base, { body: 'แตะเพื่อเปิดดู', tag: 'fc-generic', data: {} }));
  for (const w of await self.clients.matchAll({ type: 'window' })) w.postMessage('alert');
})()));
self.addEventListener('notificationclick', e => {
  const d = e.notification.data || {}; e.notification.close();
  e.waitUntil((async () => {
    if (e.action === 'ack' && d.aid) { const c = await conf(); try { const r = await api(c, { action: 'ackAlert', aid: d.aid, by: 'ลูกหลาน' }); if (r.status === 'success') { for (const w of await self.clients.matchAll({ type: 'window' })) w.postMessage('alert'); return; } } catch (err) {} }
    const ws = await self.clients.matchAll({ type: 'window', includeUncontrolled: true }), w = ws.find(x => x.url.startsWith(self.registration.scope));
    if (w) { await w.focus(); w.postMessage('alert'); } else await self.clients.openWindow('./?mode=family');
  })());
});
self.addEventListener('pushsubscriptionchange', e => e.waitUntil((async () => {
  const c = await conf(); if (!c) return; const k = Uint8Array.from(atob(c.vapid.replace(/-/g, '+').replace(/_/g, '/')), x => x.charCodeAt(0));
  const s = await self.registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: k }); await api(c, { action: 'pushSub', endpoint: s.endpoint, device: 'ต่ออายุอัตโนมัติ' });
})()));
