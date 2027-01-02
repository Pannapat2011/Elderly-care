// สั่งหน้าเว็บจริงในแอปผ่านช่องตรวจของเครื่องจำลอง (เฉพาะรุ่นทดสอบ)
(async () => {
  const t = (await (await fetch('http://127.0.0.1:9222/json')).json()).find(x => x.type === 'page'); const w = new WebSocket(t.webSocketDebuggerUrl); await new Promise(r => w.onopen = r);
  const ev = x => new Promise(r => { const id = Math.random() * 1e6 | 0; const f = m => { const d = JSON.parse(m.data); if (d.id === id) { w.removeEventListener('message', f); r(d.result.result ? (d.result.result.value ?? d.result.exceptionDetails?.text ?? null) : d); } }; w.addEventListener('message', f); w.send(JSON.stringify({ id, method: 'Runtime.evaluate', params: { expression: x, awaitPromise: true, returnByValue: true } })); });
  for (const [n, x] of eval(process.argv[2])) console.log(n, '=>', JSON.stringify(await ev(x))); process.exit(0);
})().catch(e => { console.log('cdp error', e.message); process.exit(0); });
