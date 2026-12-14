// Lokaler Test des Workers mit SQLite (D1-Ersatz) und einem Speicher-R2.
import { DatabaseSync } from 'node:sqlite';
import { readFileSync } from 'node:fs';
import assert from 'node:assert/strict';
import worker from '../src/index.js';

function makeD1() {
  const db = new DatabaseSync(':memory:');
  db.exec(readFileSync(new URL('../migrations/0001_init.sql', import.meta.url), 'utf8'));
  const wrap = (sql) => {
    const stmt = db.prepare(sql);
    const mk = (args) => ({
      bind: (...a) => mk(a.map((x) => (x === undefined ? null : x))),
      first: async () => stmt.get(...args) ?? null,
      all: async () => ({ results: stmt.all(...args) }),
      run: async () => ({ meta: { changes: stmt.run(...args).changes } }),
      _run: () => stmt.run(...args),
    });
    return mk([]);
  };
  return {
    prepare: wrap,
    async batch(list) {
      db.exec('BEGIN');
      try {
        for (const s of list) s._run();
        db.exec('COMMIT');
      } catch (e) {
        db.exec('ROLLBACK');
        throw e;
      }
      return [];
    },
  };
}

function makeR2() {
  const m = new Map();
  return {
    m,
    async put(k, body) { m.set(k, body instanceof ArrayBuffer ? body : await new Response(body).arrayBuffer()); },
    async get(k) { return m.has(k) ? { body: new Response(m.get(k)).body } : null; },
    async delete(k) { m.delete(k); },
  };
}

const env = {
  DB: makeD1(),
  FILES: makeR2(),
  ASSETS: { fetch: async () => new Response('static') },
  ADMIN_PASSWORD: 'geheim-123',
  SESSION_SECRET: 'x'.repeat(40),
};

const call = (method, path, { body, headers = {}, raw } = {}) =>
  worker.fetch(new Request('https://t.example' + path, {
    method,
    headers: { ...(body && !raw ? { 'content-type': 'application/json' } : {}), ...headers },
    body: raw ?? (body ? JSON.stringify(body) : undefined),
  }), env);
const j = async (r) => r.json();

let cookie = '';
const admin = (method, path, body) => call(method, path, { body, headers: { cookie, 'x-requested-with': 'nf' } });
const dev = (token, method, path, body, raw) =>
  call(method, path, { body, raw, headers: { authorization: 'Bearer ' + token } });

let passed = 0;
const ok = (name, fn) => fn().then(() => { passed++; console.log('  ✓', name); });

await ok('static fallback', async () => {
  const r = await call('GET', '/index.html');
  assert.equal(await r.text(), 'static');
});

await ok('login: falsches Passwort -> 401, richtiges -> Cookie', async () => {
  let r = await call('POST', '/api/login', { body: { password: 'nope' } });
  assert.equal(r.status, 401);
  r = await call('POST', '/api/login', { body: { password: 'geheim-123' } });
  assert.equal(r.status, 200);
  cookie = r.headers.get('set-cookie').split(';')[0];
  assert.match(cookie, /^nf_session=\d+\.[0-9a-f]{64}$/);
});

await ok('admin ohne Cookie -> 401; mit Cookie ok; ohne x-requested-with POST -> 403', async () => {
  assert.equal((await call('GET', '/api/admin/me')).status, 401);
  assert.equal((await admin('GET', '/api/admin/me')).status, 200);
  const r = await call('POST', '/api/admin/pair', { headers: { cookie } });
  assert.equal(r.status, 403);
});

await ok('login-Sperre nach 10 Fehlversuchen', async () => {
  for (let i = 0; i < 10; i++) await call('POST', '/api/login', { body: { password: 'x' + i } });
  const r = await call('POST', '/api/login', { body: { password: 'geheim-123' } });
  assert.equal(r.status, 429);
  await env.DB.prepare('DELETE FROM throttle').run();
});

let tokA, tokB, idA, idB;
await ok('Kopplung: Code -> Token (einmalig)', async () => {
  const c = await j(await admin('POST', '/api/admin/pair'));
  assert.match(c.code, /^[A-Z2-9]{8}$/);
  let r = await call('POST', '/api/pair', { body: { code: c.code.toLowerCase(), name: 'Tablet' } });
  assert.equal(r.status, 200);
  const a = await j(r);
  tokA = a.token; idA = a.deviceId;
  assert.match(tokA, /^[0-9a-f]{64}$/);
  r = await call('POST', '/api/pair', { body: { code: c.code, name: 'again' } });
  assert.equal(r.status, 400);
  const c2 = await j(await admin('POST', '/api/admin/pair'));
  const b = await j(await call('POST', '/api/pair', { body: { code: c2.code, name: 'Handy' } }));
  tokB = b.token; idB = b.deviceId;
});

await ok('sync ohne Token -> 401', async () => {
  assert.equal((await call('POST', '/api/sync', { body: {} })).status, 401);
  assert.equal((await dev('0'.repeat(64), 'POST', '/api/sync', {})).status, 401);
});

const E1 = '11111111-1111-4111-8111-111111111111';
const E2 = '22222222-2222-4222-8222-222222222222';
const entry = (id, over = {}) => ({ id, form: 'kuehl', t: 1_700_000_000_000, name: 'Anna', v: { 't.k1': '3' }, updatedAt: 1000, deleted: false, ...over });

let cursorB = 0;
await ok('Geraet A pusht Eintraege+Listen, B zieht sie', async () => {
  let r = await dev(tokA, 'POST', '/api/sync', {
    since: 0,
    entries: [entry(E1), entry(E2, { form: 'reinigung', v: { 'c.r1': '1' } }), { id: 'bad', form: 'x' }],
    items: [
      { list: 'cleaning', id: 'r1', name: 'Arbeitsflächen', attrs: { freq: 'täglich' }, active: true, deleted: false, updatedAt: 5 },
      { list: 'nope', id: 'z', name: 'x', updatedAt: 1 },
    ],
  });
  let a = await j(r);
  assert.equal(a.entries.length, 0, 'eigene Daten kommen nicht zurueck');
  r = await dev(tokB, 'POST', '/api/sync', { since: 0 });
  const b = await j(r);
  assert.equal(b.entries.length, 2);
  assert.equal(b.items.length, 1);
  assert.equal(b.items[0].attrs.freq, 'täglich');
  assert.equal(b.more, false);
  cursorB = b.cursor;
});

await ok('LWW: aelteres updatedAt wird ignoriert, neueres gewinnt', async () => {
  await dev(tokA, 'POST', '/api/sync', { since: 0, entries: [entry(E1, { updatedAt: 500, name: 'Alt' })] });
  await dev(tokA, 'POST', '/api/sync', { since: 0, entries: [entry(E1, { updatedAt: 2000, name: 'Neu', v: { 't.k1': '4', note: 'x' } })] });
  const b = await j(await dev(tokB, 'POST', '/api/sync', { since: cursorB - 10_000_000 }));
  const e = b.entries.find((x) => x.id === E1);
  assert.equal(e.name, 'Neu');
  assert.equal(e.v.note, 'x');
});

await ok('Loeschen (Tombstone) wird verteilt', async () => {
  await dev(tokB, 'POST', '/api/sync', { since: 0, entries: [entry(E2, { form: 'reinigung', updatedAt: 3000, deleted: true })] });
  const a = await j(await dev(tokA, 'POST', '/api/sync', { since: 0 }));
  const e = a.entries.find((x) => x.id === E2);
  assert.equal(e.deleted, true);
});

await ok('Unterschrift hochladen/abrufen (Geraet und Admin)', async () => {
  const png = new Uint8Array(120).fill(7);
  let r = await dev(tokA, 'PUT', '/api/sig/' + E1, null, png.buffer);
  assert.equal(r.status, 200);
  r = await dev(tokB, 'GET', '/api/sig/' + E1);
  assert.equal(r.status, 200);
  assert.equal((await r.arrayBuffer()).byteLength, 120);
  r = await call('GET', '/api/sig/' + E1, { headers: { cookie } });
  assert.equal(r.status, 200);
  assert.equal((await call('GET', '/api/sig/' + E1)).status, 401);
  const list = await j(await admin('GET', '/api/admin/entries?form=kuehl'));
  assert.equal(list.entries[0].hasSig, true);
});

await ok('Admin: Eintrag bearbeiten und loeschen -> Handy bekommt Aenderung', async () => {
  const before = await j(await dev(tokA, 'POST', '/api/sync', { since: 0 }));
  let r = await admin('PUT', '/api/admin/entries/' + E1, { v: { 't.k1': '2,5' }, name: 'Anna' });
  assert.equal(r.status, 200);
  const a = await j(await dev(tokA, 'POST', '/api/sync', { since: before.cursor - 10_000_000 }));
  const e = a.entries.find((x) => x.id === E1);
  assert.equal(e.v['t.k1'], '2,5');
  assert.equal(e.v._origSigner, 'Neu');
  assert.ok(Number(e.v._editedAt) > 0);
  r = await admin('DELETE', '/api/admin/entries/' + E1);
  assert.equal(r.status, 200);
  const a2 = await j(await dev(tokA, 'POST', '/api/sync', { since: 0 }));
  assert.equal(a2.entries.find((x) => x.id === E1).deleted, true);
  assert.equal((await j(await admin('GET', '/api/admin/entries'))).entries.length, 0);
});

await ok('Admin: Listen anlegen, aendern, loeschen -> Handy', async () => {
  let r = await admin('POST', '/api/admin/items/drinks', { name: 'Cola Zero 0.33 L', attrs: {}, active: true });
  assert.equal(r.status, 200);
  const { id } = await j(r);
  r = await admin('PUT', `/api/admin/items/drinks/${id}`, { name: 'Cola Zero 0.5 L', attrs: {}, active: true });
  assert.equal(r.status, 200);
  let a = await j(await dev(tokA, 'POST', '/api/sync', { since: 0 }));
  assert.equal(a.items.find((x) => x.id === id).name, 'Cola Zero 0.5 L');
  r = await admin('DELETE', `/api/admin/items/drinks/${id}`);
  assert.equal(r.status, 200);
  a = await j(await dev(tokA, 'POST', '/api/sync', { since: 0 }));
  const it = a.items.find((x) => x.id === id);
  assert.equal(it.deleted, true);
  assert.equal(it.attrs.deleted, '1');
  const list = await j(await admin('GET', '/api/admin/items?list=drinks'));
  assert.equal(list.items.find((x) => x.id === id), undefined);
});

await ok('Archiv: hochladen, Admin sieht/loescht, Geraet bekommt 410 + Loeschliste', async () => {
  const pdf = new TextEncoder().encode('%PDF-1.4\n' + 'x'.repeat(400)).buffer;
  const name = '2026-11_kuehl.pdf';
  let r = await dev(tokA, 'POST', '/api/archive/' + name, null, pdf);
  assert.equal(r.status, 200);
  r = await dev(tokA, 'POST', '/api/archive/' + name, null, pdf);
  assert.equal((await j(r)).existing, true);
  assert.equal((await dev(tokA, 'POST', '/api/archive/..%2Fevil.pdf', null, pdf)).status, 400);
  assert.equal((await dev(tokA, 'POST', '/api/archive/2026-11_x.pdf', null, new Uint8Array(300).buffer)).status, 400);
  let list = await j(await admin('GET', '/api/admin/archive'));
  assert.equal(list.files.length, 1);
  r = await admin('GET', '/api/admin/archive/' + name);
  assert.equal(r.headers.get('content-type'), 'application/pdf');
  r = await admin('DELETE', '/api/admin/archive/' + name);
  assert.equal(r.status, 200);
  assert.equal((await dev(tokA, 'POST', '/api/archive/' + name, null, pdf)).status, 410);
  const s = await j(await dev(tokA, 'POST', '/api/sync', { since: 0 }));
  assert.deepEqual(s.deletedArchive, [name]);
  list = await j(await admin('GET', '/api/admin/archive'));
  assert.equal(list.files.length, 0);
});

await ok('Geraet sperren -> 401', async () => {
  assert.equal((await dev(tokB, 'POST', '/api/sync', { since: 0 })).status, 200);
  assert.equal((await admin('POST', `/api/admin/devices/${idB}/revoke`)).status, 200);
  assert.equal((await dev(tokB, 'POST', '/api/sync', { since: 0 })).status, 401);
  const d = await j(await admin('GET', '/api/admin/devices'));
  assert.equal(d.devices.length, 2);
});

await ok('Paginierung: mehr als 500 Zeilen', async () => {
  const many = [];
  for (let i = 0; i < 500; i++) many.push(entry(`aaaaaaaa-0000-4000-8000-${String(i).padStart(12, '0')}`, { updatedAt: 10 + i }));
  const c = await j(await admin('POST', '/api/admin/pair'));
  const p = await j(await call('POST', '/api/pair', { body: { code: c.code, name: 'C' } }));
  await dev(p.token, 'POST', '/api/sync', { since: 0, entries: many });
  const many2 = [];
  for (let i = 500; i < 700; i++) many2.push(entry(`aaaaaaaa-0000-4000-8000-${String(i).padStart(12, '0')}`, { updatedAt: 10 + i }));
  await dev(p.token, 'POST', '/api/sync', { since: 0, entries: many2 });
  let since = 0, got = new Set(), rounds = 0, more = true;
  while (more && rounds++ < 10) {
    const r = await j(await dev(tokA, 'POST', '/api/sync', { since }));
    r.entries.forEach((e) => got.add(e.id));
    more = r.more;
    since = r.cursor;
  }
  for (let i = 0; i < 700; i++) assert.ok(got.has(`aaaaaaaa-0000-4000-8000-${String(i).padStart(12, '0')}`), 'fehlt ' + i);
});

await ok('logout loescht Cookie', async () => {
  const r = await call('POST', '/api/logout');
  assert.match(r.headers.get('set-cookie'), /Max-Age=0/);
});

console.log(`\n${passed} Tests bestanden`);
