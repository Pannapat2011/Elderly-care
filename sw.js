/* FamilyCare service worker: เปิดได้แม้เน็ตหลุด + รับแจ้งเตือนฉุกเฉินแม้ปิดแอป */
const V = 'fc-v4.2.0', SHELL = ['./', 'manifest.webmanifest', 'icons/icon-192.png', 'icons/badge.png'];
const CDN = ['https://cdn.jsdelivr.net/npm/mqtt@5.18.1/dist/mqtt.min.js', 'https://cdn.jsdelivr.net/npm/@fortawesome/fontawesome-free@6.5.2/css/all.min.css',
  'https://cdn.jsdelivr.net/npm/@fortawesome/fontawesome-free@6.5.2/webfonts/fa-solid-900.woff2', 'https://cdn.jsdelivr.net/npm/@fortawesome/fontawesome-free@6.5.2/webfonts/fa-regular-400.woff2'];
const IMG = ['art', 'phone', 'water', 'heart', 'more', 'pill', 'sun', 'ok', 'home-w-d', 'home-w-n', 'home-m-d', 'home-m-n', 'home-p-d', 'home-p-n'].map(k => 'img/' + k + '.webp');   // ภาพหน้าจอ เก็บไว้ให้เห็นตอนเน็ตหลุด
const CACHE_HOSTS = ['cdn.jsdelivr.net', 'unpkg.com', 'cdnjs.cloudflare.com', 'fonts.googleapis.com', 'fonts.gstatic.com', 'images.unsplash.com'];

self.addEventListener('install', e => e.waitUntil((async () => {
  const c = await caches.open(V); await c.addAll(SHELL); await Promise.all(CDN.concat(IMG).map(u => c.add(u).catch(() => {}))); self.skipWaiting();
})()));
self.addEventListener('activate', e => e.waitUntil((async () => {
  for (const k of await caches.keys()) if (k.startsWith('fc-v') && k !== V) await caches.delete(k); await self.clients.claim();
})()));
self.addEventListener('fetch', e => {
  const r = e.request, u = new URL(r.url); if (r.method !== 'GET' || u.pathname.endsWith('/sw.js')) return;   // ให้หน้าเว็บถามรุ่นล่าสุดได้จริง
  if (r.mode === 'navigate' && !/\/(index\.html)?$/.test(u.pathname)) return;      // หน้าอื่น เช่น หน้าแนะนำแอป ไม่ใช่ตัวแอป ห้ามเอาไปทับหน้าที่เก็บไว้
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
  appoint: (n, d) => ['นัดหมอของ' + n, d.text || ''], pill_low: (n, d) => ['ยาของ' + n + ' ใกล้หมด', d.text || ''], no_checkin: (n, d) => [n + ' ยังไม่ได้กดว่าสบายดี', 'ลองโทรไปถามดู'], battery_low: (n, d) => ['แบตหน้าจอของ' + n + ' ใกล้หมด', (d.text || '') + ' บอกให้เสียบสายชาร์จ'],
  scam: n => ['มีคนโทรหา' + n + ' น่าสงสัย', 'โทรหาเดี๋ยวนี้ ก่อนมีการโอนเงิน'], sos_ack: (n, d) => [(d.text || 'ครอบครัว') + ' รับเรื่อง SOS แล้ว', 'SOS ของ' + n], sos_ok: n => [n + ' กดจากนาฬิกาว่าไม่เป็นไรแล้ว', 'โทรถามอีกครั้งเพื่อความแน่ใจ'], health_trend: (n, d) => ['ค่าสุขภาพของ' + n + ' ผิดปกติหลายวัน', d.text || ''], calendar: (n, d) => [d.text || 'วันนี้มีวันสำคัญ', n],
  air: (n, d) => ['อากาศที่บ้าน' + n + ' วันนี้ต้องระวัง', d.text || ''], weekly: (n, d) => ['สรุปสัปดาห์นี้ของ' + n, d.text || ''], group_call: (n, d) => [(d.text || 'ครอบครัว') + ' ชวนคุยสายกลุ่ม', 'แตะเพื่อเข้าร่วม'], pay_ok: (n, d) => ['ต่ออายุเรียบร้อยแล้ว', d.text || ''], pay_no: () => ['สลิปยังไม่ผ่านการตรวจ', 'แตะเพื่อดูรายละเอียด'],
  geo_out: (n, d) => [n + ' ออกนอกระยะบ้าน', d.text || 'แตะเพื่อดูตำแหน่ง'], geo_in: n => [n + ' กลับเข้าเขตบ้านแล้ว', ''], lost: n => ['ฉุกเฉิน: ' + n + ' หลงทาง', 'แตะเพื่อดูตำแหน่ง'], bed_miss: n => [n + ' ยังไม่ได้ยืนยันปิดแก๊สและล็อกประตู', 'ลองโทรไปถามดู'],
  pain_bad: (n, d) => [n + ' บอกว่าปวดมาก', d.text || ''], sad: n => [n + ' อาจกำลังรู้สึกแย่', 'โทรไปคุยสักหน่อยไหม'], out_late: (n, d) => [n + ' ยังไม่กลับบ้าน', d.text || ''], turn_due: (n, d) => ['ถึงเวลาพลิกตัว' + n, d.text || ''], weight: (n, d) => ['น้ำหนักของ' + n + ' ลดเร็ว', d.text || ''],
  pill_exp: (n, d) => ['ยาของ' + n + ' ใกล้หมดอายุ', d.text || ''], vac_due: (n, d) => ['ใกล้วันฉีดวัคซีนของ' + n, d.text || ''], no_stool: (n, d) => [n + ' ท้องผูกหลายวัน', d.text || ''], joined: (n, d) => [(d.text || 'มีคน') + ' เข้าร่วมแล้ว', 'ช่วยดูแล' + n], ref: (n, d) => ['ได้วันใช้ฟรีเพิ่ม', d.text || ''],
  test: () => ['แจ้งเตือนใช้งานได้แล้ว', 'ถ้ามี SOS จะเด้งขึ้นมาแบบนี้']
};
self.addEventListener('push', e => e.waitUntil((async () => {
  const c = await conf(), base = { icon: 'icons/icon-192.png', badge: 'icons/badge.png', renotify: true, lang: 'th' }; let shown = 0;
  try {
    if (!c) throw 0;
    if (c.elder) {          // เครื่องของผู้สูงอายุ: หลังบ้านปลุกเฉพาะเวลายา
      await self.registration.showNotification('ถึงเวลากินยาแล้ว', Object.assign({}, base, { body: 'แตะเพื่อดูว่ากินตัวไหน', tag: 'fc-pill', requireInteraction: true, vibrate: [600, 250, 600, 250, 900], data: { type: 'pill_due' } }));
      for (const w of await self.clients.matchAll({ type: 'window' })) w.postMessage('pill'); return;
    }
    let last = (await kv('readonly', s => s.get('pushLast')).catch(() => 0)) || 0; if (typeof last !== 'object') last = { [c.id]: last };
    const accts = c.accts && c.accts.length ? c.accts : [{ id: c.id, token: c.token, name: c.name }];          // ดูแลหลายคนในเครื่องเดียว
    for (const k of accts) try {
      const r = await api({ url: c.url, token: k.token }, { action: 'alerts' }), since = last[k.id] || 0, now = r.now || Date.now(), al = r.alerts || [];
      const list = al.filter(a => now - a.ts < 864e5 && (a.ts > since || (a.type === 'SOS' && !a.ackBy && now - a.ts < 3600e3))).slice(0, 4);
      for (const a of list.reverse()) {
        if (a.ackBy) continue; const t = (TEXT[a.type] || TEXT.test)(k.name || 'ผู้สูงอายุ', a.data || {}), hot = a.type === 'SOS' || a.type === 'INACTIVITY' || a.type === 'lost', body = t[1] + (hot && r.duty ? ' เวรวันนี้: ' + r.duty : '');
        await self.registration.showNotification(t[0], Object.assign({}, base, { body: body, tag: 'fc-' + a.aid, timestamp: a.ts, requireInteraction: hot, vibrate: hot ? [500, 200, 500, 200, 500, 200, 900] : [200], data: { aid: a.aid, type: a.type, id: k.id }, actions: hot ? [{ action: 'ack', title: 'รับทราบ กำลังไป' }, { action: 'open', title: 'เปิดดู' }] : [] })); shown++;
      }
      if (al.length) last[k.id] = Math.max(since, ...al.map(a => a.ts));
    } catch (e) { console.warn('alerts', k.id, e); }
    await kv('readwrite', s => s.put(last, 'pushLast'));
  } catch (err) { /* เน็ตไม่ดี: แจ้งแบบทั่วไปแทน อย่าเงียบ */ }
  if (!shown) await self.registration.showNotification('มีการแจ้งเตือนจาก FamilyCare', Object.assign({}, base, { body: 'แตะเพื่อเปิดดู', tag: 'fc-generic', data: {} }));
  for (const w of await self.clients.matchAll({ type: 'window' })) w.postMessage('alert');
})()));
self.addEventListener('notificationclick', e => {
  const d = e.notification.data || {}; e.notification.close();
  e.waitUntil((async () => {
    if (e.action === 'ack' && d.aid) { const c = await conf(), k = (c.accts || []).find(x => x.id === d.id) || c; try { const r = await api({ url: c.url, token: k.token }, { action: 'ackAlert', aid: d.aid, by: 'ลูกหลาน' }); if (r.status === 'success') { for (const w of await self.clients.matchAll({ type: 'window' })) w.postMessage('alert'); return; } } catch (err) {} }
    const ws = await self.clients.matchAll({ type: 'window', includeUncontrolled: true }), w = ws.find(x => x.url.startsWith(self.registration.scope));
    if (w) { await w.focus(); w.postMessage(d.type === 'pill_due' ? 'pill' : 'alert'); if (d.id) w.postMessage({ go: d.id }); } else if (d.type === 'pill_due') await self.clients.openWindow('./'); else await self.clients.openWindow('./?mode=family' + (d.id ? '&eid=' + encodeURIComponent(d.id) : ''));
  })());
});
self.addEventListener('pushsubscriptionchange', e => e.waitUntil((async () => {
  const c = await conf(); if (!c) return; const k = Uint8Array.from(atob(c.vapid.replace(/-/g, '+').replace(/_/g, '/')), x => x.charCodeAt(0));
  const s = await self.registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: k }); for (const k of c.accts && c.accts.length ? c.accts : [c]) await api({ url: c.url, token: k.token }, { action: 'pushSub', endpoint: s.endpoint, device: 'ต่ออายุอัตโนมัติ', elder: c.elder ? 1 : 0 });
})()));
