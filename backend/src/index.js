// NF Checkliste – Backend (Cloudflare Worker + D1 + R2)
// - Handy-App synchronisiert ueber /api/sync (Geraete-Token)
// - Web-Verwaltung (public/) nutzt /api/admin/* (Passwort + Session-Cookie)

const enc = new TextEncoder();

const FORMS = [
  'kuehl', 'wareneingang', 'reinigung', 'getraenke',
  'schaedlinge', 'massnahme', 'notlicht', 'notlicht_jahr',
];
const LISTS = ['cleaning', 'drinks', 'devices', 'lights'];
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const ARCHIVE_RE = /^\d{4}-\d{2}_[a-z_]{3,40}\.pdf$/;
const ITEM_ID_RE = /^[A-Za-z0-9_-]{1,40}$/;
const PAIR_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';

// ---------- Helfer ----------

const toHex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, '0')).join('');
const sha256Hex = async (s) => toHex(await crypto.subtle.digest('SHA-256', enc.encode(s)));
const randomHex = (n) => {
  const a = new Uint8Array(n);
  crypto.getRandomValues(a);
  return toHex(a);
};

function timingSafeEqual(a, b) {
  if (a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

async function hmacHex(secret, msg) {
  const key = await crypto.subtle.importKey('raw', enc.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  return toHex(await crypto.subtle.sign('HMAC', key, enc.encode(msg)));
}

function json(data, status = 200, extra = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store', ...extra },
  });
}
const fail = (status, message) => json({ error: message }, status);

async function readJson(request, maxBytes = 5_000_000) {
  const text = await request.text();
  if (text.length > maxBytes) throw new HttpError(413, 'Anfrage zu gross');
  try {
    return JSON.parse(text || '{}');
  } catch (e) {
    throw new HttpError(400, 'Ungueltiges JSON');
  }
}

class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

const clientIp = (request) => request.headers.get('cf-connecting-ip') || 'unknown';

// ---------- Sperre gegen Raten ----------

async function isThrottled(env, key, limit = 10, windowMs = 15 * 60 * 1000) {
  const row = await env.DB.prepare('SELECT n, ts FROM throttle WHERE k = ?').bind(key).first();
  return !!row && row.n >= limit && Date.now() - row.ts < windowMs;
}

async function noteFailure(env, key, windowMs = 15 * 60 * 1000) {
  const now = Date.now();
  await env.DB.prepare(
    `INSERT INTO throttle (k, n, ts) VALUES (?, 1, ?)
     ON CONFLICT(k) DO UPDATE SET n = CASE WHEN ? - ts > ? THEN 1 ELSE n + 1 END, ts = ?`,
  ).bind(key, now, now, windowMs, now).run();
}

const clearFailures = (env, key) => env.DB.prepare('DELETE FROM throttle WHERE k = ?').bind(key).run();

// ---------- Anmeldung (Verwaltung) ----------

function requireConfigured(env) {
  if (!env.ADMIN_PASSWORD || !env.SESSION_SECRET) throw new HttpError(500, 'Server nicht konfiguriert (ADMIN_PASSWORD / SESSION_SECRET fehlen)');
}

async function login(request, env) {
  requireConfigured(env);
  const key = 'login:' + clientIp(request);
  if (await isThrottled(env, key)) return fail(429, 'Zu viele Versuche. Bitte spaeter erneut versuchen.');
  const body = await readJson(request, 10_000);
  const given = await sha256Hex(String(body.password || ''));
  const real = await sha256Hex(env.ADMIN_PASSWORD);
  if (!timingSafeEqual(given, real)) {
    await noteFailure(env, key);
    await new Promise((r) => setTimeout(r, 400));
    return fail(401, 'Passwort falsch');
  }
  await clearFailures(env, key);
  const exp = Date.now() + 12 * 3600 * 1000;
  const sig = await hmacHex(env.SESSION_SECRET, 'sess:' + exp);
  const cookie = `nf_session=${exp}.${sig}; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=${12 * 3600}`;
  return json({ ok: true }, 200, { 'set-cookie': cookie });
}

function logout() {
  return json({ ok: true }, 200, { 'set-cookie': 'nf_session=; Path=/; HttpOnly; Secure; SameSite=Strict; Max-Age=0' });
}

async function hasSession(request, env) {
  if (!env.SESSION_SECRET) return false;
  const m = (request.headers.get('cookie') || '').match(/(?:^|;\s*)nf_session=([^;]+)/);
  if (!m) return false;
  const [expStr, sig] = m[1].split('.');
  const exp = Number(expStr);
  if (!exp || exp < Date.now() || !sig) return false;
  return timingSafeEqual(await hmacHex(env.SESSION_SECRET, 'sess:' + exp), sig);
}

async function requireAdmin(request, env) {
  if (!(await hasSession(request, env))) throw new HttpError(401, 'Nicht angemeldet');
  if (request.method !== 'GET' && request.headers.get('x-requested-with') !== 'nf') {
    throw new HttpError(403, 'Ungueltige Anfrage');
  }
}

// ---------- Geraete ----------

async function authDevice(request, env) {
  const m = (request.headers.get('authorization') || '').match(/^Bearer\s+([0-9a-f]{64})$/i);
  if (!m) return null;
  const hash = await sha256Hex(m[1].toLowerCase());
  const row = await env.DB.prepare('SELECT id, name, last_seen FROM devices WHERE token_hash = ? AND revoked = 0').bind(hash).first();
  if (!row) return null;
  const now = Date.now();
  if (!row.last_seen || now - row.last_seen > 60_000) {
    await env.DB.prepare('UPDATE devices SET last_seen = ? WHERE id = ?').bind(now, row.id).run();
  }
  return row;
}

async function createPairCode(env) {
  const now = Date.now();
  await env.DB.prepare('DELETE FROM pair_codes WHERE expires_at < ?').bind(now).run();
  let code = '';
  const a = new Uint8Array(8);
  crypto.getRandomValues(a);
  for (const b of a) code += PAIR_ALPHABET[b % PAIR_ALPHABET.length];
  await env.DB.prepare('INSERT INTO pair_codes (code, expires_at) VALUES (?, ?)').bind(code, now + 10 * 60 * 1000).run();
  return { code, expiresAt: now + 10 * 60 * 1000 };
}

async function pairDevice(request, env) {
  const key = 'pair:' + clientIp(request);
  if (await isThrottled(env, key, 10)) return fail(429, 'Zu viele Versuche. Bitte spaeter erneut versuchen.');
  const body = await readJson(request, 10_000);
  const code = String(body.code || '').toUpperCase().replace(/[^A-Z0-9]/g, '');
  const name = String(body.name || 'Geraet').slice(0, 60);
  const row = await env.DB.prepare('SELECT code FROM pair_codes WHERE code = ? AND expires_at > ?').bind(code, Date.now()).first();
  if (!row) {
    await noteFailure(env, key);
    return fail(400, 'Code ungueltig oder abgelaufen');
  }
  await env.DB.prepare('DELETE FROM pair_codes WHERE code = ?').bind(code).run();
  await clearFailures(env, key);
  const token = randomHex(32);
  const id = crypto.randomUUID();
  await env.DB.prepare('INSERT INTO devices (id, name, token_hash, created_at) VALUES (?, ?, ?, ?)')
    .bind(id, name, await sha256Hex(token), Date.now()).run();
  return json({ token, deviceId: id });
}

// ---------- Datenpruefung ----------

function cleanStringMap(obj, maxEntries, maxValueLen) {
  const out = {};
  if (!obj || typeof obj !== 'object') return out;
  let n = 0;
  for (const [k, v] of Object.entries(obj)) {
    if (n++ >= maxEntries) break;
    if (typeof k !== 'string' || k.length > 60) continue;
    out[k] = String(v ?? '').slice(0, maxValueLen);
  }
  return out;
}

function sanitizeEntry(e) {
  if (!e || typeof e !== 'object') return null;
  if (!UUID_RE.test(String(e.id || ''))) return null;
  if (!FORMS.includes(e.form)) return null;
  const t = Number(e.t);
  const updatedAt = Number(e.updatedAt);
  if (!Number.isFinite(t) || !Number.isFinite(updatedAt)) return null;
  return {
    id: String(e.id).toLowerCase(),
    form: e.form,
    t: Math.trunc(t),
    name: String(e.name || '').slice(0, 200),
    v: cleanStringMap(e.v, 400, 4000),
    updatedAt: Math.trunc(updatedAt),
    deleted: e.deleted ? 1 : 0,
  };
}

function sanitizeItem(it) {
  if (!it || typeof it !== 'object') return null;
  if (!LISTS.includes(it.list)) return null;
  if (!ITEM_ID_RE.test(String(it.id || ''))) return null;
  const updatedAt = Number(it.updatedAt);
  if (!Number.isFinite(updatedAt)) return null;
  const name = String(it.name || '').slice(0, 200);
  if (!name) return null;
  return {
    list: it.list,
    id: String(it.id),
    name,
    attrs: cleanStringMap(it.attrs, 30, 1000),
    active: it.active === false || it.active === 0 ? 0 : 1,
    deleted: it.deleted ? 1 : 0,
    updatedAt: Math.trunc(updatedAt),
  };
}

function upsertEntryStmt(env, e, srvTs, deviceId) {
  return env.DB.prepare(
    `INSERT INTO entries (id, form, t, name, v, updated_at, deleted, srv_ts, device)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
     ON CONFLICT(id) DO UPDATE SET form = excluded.form, t = excluded.t, name = excluded.name, v = excluded.v,
       updated_at = excluded.updated_at, deleted = excluded.deleted, srv_ts = excluded.srv_ts, device = excluded.device
     WHERE excluded.updated_at > entries.updated_at`,
  ).bind(e.id, e.form, e.t, e.name, JSON.stringify(e.v), e.updatedAt, e.deleted, srvTs, deviceId);
}

function upsertItemStmt(env, it, srvTs, deviceId) {
  return env.DB.prepare(
    `INSERT INTO items (list_key, id, name, attrs, active, deleted, updated_at, srv_ts, device)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
     ON CONFLICT(list_key, id) DO UPDATE SET name = excluded.name, attrs = excluded.attrs, active = excluded.active,
       deleted = excluded.deleted, updated_at = excluded.updated_at, srv_ts = excluded.srv_ts, device = excluded.device
     WHERE excluded.updated_at > items.updated_at`,
  ).bind(it.list, it.id, it.name, JSON.stringify(it.attrs), it.active, it.deleted, it.updatedAt, srvTs, deviceId);
}

async function runBatches(env, stmts) {
  for (let i = 0; i < stmts.length; i += 50) await env.DB.batch(stmts.slice(i, i + 50));
}

const entryOut = (r) => ({
  id: r.id, form: r.form, t: r.t, name: r.name, v: JSON.parse(r.v),
  updatedAt: r.updated_at, deleted: !!r.deleted, hasSig: !!r.has_sig,
});
const itemOut = (r) => ({
  list: r.list_key, id: r.id, name: r.name, attrs: JSON.parse(r.attrs),
  active: !!r.active, deleted: !!r.deleted, updatedAt: r.updated_at,
});

// ---------- Sync (Handy) ----------

async function sync(request, env, dev) {
  const body = await readJson(request);
  const now = Date.now();
  const base = now * 1000;
  let counter = 0;
  const since = Number(body.since) || 0;

  const stmts = [];
  for (const raw of (Array.isArray(body.entries) ? body.entries : []).slice(0, 500)) {
    const e = sanitizeEntry(raw);
    if (e) stmts.push(upsertEntryStmt(env, e, base + counter++, dev.id));
  }
  for (const raw of (Array.isArray(body.items) ? body.items : []).slice(0, 500)) {
    const it = sanitizeItem(raw);
    if (it) stmts.push(upsertItemStmt(env, it, base + counter++, dev.id));
  }
  await runBatches(env, stmts);

  const entRows = (await env.DB.prepare(
    `SELECT id, form, t, name, v, updated_at, deleted, has_sig, srv_ts FROM entries
     WHERE srv_ts > ? AND (device IS NULL OR device != ?) ORDER BY srv_ts LIMIT 501`,
  ).bind(since, dev.id).all()).results;
  const itemRows = (await env.DB.prepare(
    `SELECT list_key, id, name, attrs, active, deleted, updated_at, srv_ts FROM items
     WHERE srv_ts > ? AND (device IS NULL OR device != ?) ORDER BY srv_ts LIMIT 501`,
  ).bind(since, dev.id).all()).results;

  let more = false;
  let cursor = base + 999;
  let ents = entRows;
  let its = itemRows;
  if (ents.length > 500) {
    more = true;
    ents = ents.slice(0, 500);
    cursor = Math.min(cursor, ents[499].srv_ts);
  }
  if (its.length > 500) {
    more = true;
    its = its.slice(0, 500);
    cursor = Math.min(cursor, its[499].srv_ts);
  }

  const deletedArchive = (await env.DB.prepare('SELECT name FROM archive WHERE deleted = 1').all()).results.map((r) => r.name);

  return json({
    now,
    cursor,
    more,
    entries: ents.map(entryOut),
    items: its.map(itemOut),
    deletedArchive,
  });
}

// ---------- Unterschriften & Archiv ----------

async function putSignature(request, env, id) {
  const buf = await request.arrayBuffer();
  if (buf.byteLength < 50 || buf.byteLength > 400_000) return fail(400, 'Bild ungueltig');
  await env.FILES.put(`sig/${id}.png`, buf, { httpMetadata: { contentType: 'image/png' } });
  await env.DB.prepare('UPDATE entries SET has_sig = 1 WHERE id = ?').bind(id).run();
  return json({ ok: true });
}

async function getSignature(env, id) {
  const obj = await env.FILES.get(`sig/${id}.png`);
  if (!obj) return fail(404, 'Keine Unterschrift');
  return new Response(obj.body, { headers: { 'content-type': 'image/png', 'cache-control': 'private, max-age=3600' } });
}

async function uploadArchive(request, env, name) {
  if (!ARCHIVE_RE.test(name)) return fail(400, 'Dateiname ungueltig');
  const row = await env.DB.prepare('SELECT deleted FROM archive WHERE name = ?').bind(name).first();
  if (row && row.deleted) return fail(410, 'Wurde im Backend geloescht');
  if (row) return json({ ok: true, existing: true });
  const buf = await request.arrayBuffer();
  if (buf.byteLength < 200 || buf.byteLength > 30_000_000) return fail(400, 'PDF ungueltig');
  const head = new TextDecoder().decode(buf.slice(0, 5));
  if (head !== '%PDF-') return fail(400, 'Keine PDF-Datei');
  await env.FILES.put(`archive/${name}`, buf, { httpMetadata: { contentType: 'application/pdf' } });
  await env.DB.prepare('INSERT INTO archive (name, size, uploaded_at) VALUES (?, ?, ?)').bind(name, buf.byteLength, Date.now()).run();
  return json({ ok: true });
}

// ---------- Verwaltung (Web) ----------

async function adminRoutes(request, env, url, path, method) {
  await requireAdmin(request, env);
  let m;

  if (path === '/api/admin/me') return json({ ok: true });

  if (path === '/api/admin/pair' && method === 'POST') return json(await createPairCode(env));

  if (path === '/api/admin/devices' && method === 'GET') {
    const rows = (await env.DB.prepare('SELECT id, name, created_at, last_seen, revoked FROM devices ORDER BY created_at DESC').all()).results;
    return json({ devices: rows });
  }
  if ((m = path.match(/^\/api\/admin\/devices\/([0-9a-f-]{36})\/revoke$/)) && method === 'POST') {
    await env.DB.prepare('UPDATE devices SET revoked = 1 WHERE id = ?').bind(m[1]).run();
    return json({ ok: true });
  }

  if (path === '/api/admin/entries' && method === 'GET') {
    const form = url.searchParams.get('form');
    const from = Number(url.searchParams.get('from')) || 0;
    const to = Number(url.searchParams.get('to')) || 9_999_999_999_999;
    const limit = Math.min(Number(url.searchParams.get('limit')) || 300, 1000);
    const binds = [from, to];
    let sql = 'SELECT id, form, t, name, v, updated_at, deleted, has_sig FROM entries WHERE deleted = 0 AND t >= ? AND t < ?';
    if (form && FORMS.includes(form)) {
      sql += ' AND form = ?';
      binds.push(form);
    }
    sql += ' ORDER BY t DESC LIMIT ?';
    binds.push(limit);
    const rows = (await env.DB.prepare(sql).bind(...binds).all()).results;
    return json({ entries: rows.map(entryOut) });
  }

  if ((m = path.match(/^\/api\/admin\/entries\/([0-9a-f-]{36})$/i))) {
    const id = m[1].toLowerCase();
    const row = await env.DB.prepare('SELECT * FROM entries WHERE id = ?').bind(id).first();
    if (!row) return fail(404, 'Eintrag nicht gefunden');
    const base = Date.now() * 1000;
    const newUpdated = Math.max(Date.now(), row.updated_at + 1);
    if (method === 'DELETE') {
      await env.DB.prepare('UPDATE entries SET deleted = 1, updated_at = ?, srv_ts = ?, device = NULL WHERE id = ?')
        .bind(newUpdated, base, id).run();
      await env.FILES.delete(`sig/${id}.png`);
      return json({ ok: true });
    }
    if (method === 'PUT') {
      const body = await readJson(request, 200_000);
      const v = cleanStringMap(body.v, 400, 4000);
      const old = JSON.parse(row.v);
      v._origSigner = old._origSigner || row.name;
      v._editedAt = String(Date.now());
      await env.DB.prepare('UPDATE entries SET v = ?, name = ?, updated_at = ?, srv_ts = ?, device = NULL WHERE id = ?')
        .bind(JSON.stringify(v), String(body.name ?? row.name).slice(0, 200), newUpdated, base, id).run();
      return json({ ok: true });
    }
    return fail(405, 'Methode nicht erlaubt');
  }

  if (path === '/api/admin/items' && method === 'GET') {
    const list = url.searchParams.get('list');
    const withDeleted = url.searchParams.get('all') === '1';
    const useList = !!list && LISTS.includes(list);
    const sql = 'SELECT list_key, id, name, attrs, active, deleted, updated_at, srv_ts FROM items WHERE 1 = 1'
      + (withDeleted ? '' : ' AND deleted = 0') + (useList ? ' AND list_key = ?' : '') + ' ORDER BY rowid';
    const stmt = env.DB.prepare(sql);
    const rows = (await (useList ? stmt.bind(list) : stmt).all()).results;
    return json({ items: rows.map(itemOut) });
  }

  if ((m = path.match(/^\/api\/admin\/items\/([a-z]+)(?:\/([A-Za-z0-9_-]{1,40}))?$/))) {
    const list = m[1];
    if (!LISTS.includes(list)) return fail(404, 'Liste unbekannt');
    const base = Date.now() * 1000;
    if (method === 'POST' && !m[2]) {
      const body = await readJson(request, 50_000);
      const id = list.slice(0, 3) + randomHex(4);
      const it = sanitizeItem({ ...body, list, id, updatedAt: Date.now(), deleted: false });
      if (!it) return fail(400, 'Ungueltige Daten');
      await upsertItemStmt(env, it, base, null).run();
      return json({ ok: true, id });
    }
    if (m[2]) {
      const id = m[2];
      const row = await env.DB.prepare('SELECT updated_at FROM items WHERE list_key = ? AND id = ?').bind(list, id).first();
      if (!row) return fail(404, 'Eintrag nicht gefunden');
      const upd = Math.max(Date.now(), row.updated_at + 1);
      if (method === 'PUT') {
        const body = await readJson(request, 50_000);
        const it = sanitizeItem({ ...body, list, id, updatedAt: upd, deleted: false });
        if (!it) return fail(400, 'Ungueltige Daten');
        await upsertItemStmt(env, it, base, null).run();
        return json({ ok: true });
      }
      if (method === 'DELETE') {
        const cur = await env.DB.prepare('SELECT name, attrs FROM items WHERE list_key = ? AND id = ?').bind(list, id).first();
        const attrs = JSON.parse(cur.attrs);
        attrs.deleted = '1';
        const it = sanitizeItem({ list, id, name: cur.name, attrs, active: false, deleted: true, updatedAt: upd });
        await upsertItemStmt(env, it, base, null).run();
        return json({ ok: true });
      }
    }
    return fail(405, 'Methode nicht erlaubt');
  }

  if (path === '/api/admin/archive' && method === 'GET') {
    const rows = (await env.DB.prepare('SELECT name, size, uploaded_at FROM archive WHERE deleted = 0 ORDER BY name DESC').all()).results;
    return json({ files: rows });
  }
  if ((m = path.match(/^\/api\/admin\/archive\/([^/]+)$/))) {
    const name = decodeURIComponent(m[1]);
    if (!ARCHIVE_RE.test(name)) return fail(400, 'Dateiname ungueltig');
    if (method === 'GET') {
      const obj = await env.FILES.get(`archive/${name}`);
      if (!obj) return fail(404, 'Datei nicht gefunden');
      return new Response(obj.body, {
        headers: { 'content-type': 'application/pdf', 'content-disposition': `inline; filename="${name}"`, 'cache-control': 'private, no-store' },
      });
    }
    if (method === 'DELETE') {
      await env.FILES.delete(`archive/${name}`);
      await env.DB.prepare(
        `INSERT INTO archive (name, size, uploaded_at, deleted, deleted_at) VALUES (?, 0, ?, 1, ?)
         ON CONFLICT(name) DO UPDATE SET deleted = 1, deleted_at = excluded.deleted_at`,
      ).bind(name, Date.now(), Date.now()).run();
      return json({ ok: true });
    }
  }

  return fail(404, 'Nicht gefunden');
}

// ---------- Einstieg ----------

async function handleApi(request, env, url) {
  const path = url.pathname;
  const method = request.method;
  let m;

  if (path === '/api/health') return json({ ok: true });
  if (path === '/api/login' && method === 'POST') return login(request, env);
  if (path === '/api/logout' && method === 'POST') return logout();
  if (path === '/api/pair' && method === 'POST') return pairDevice(request, env);

  if (path === '/api/sync' && method === 'POST') {
    const dev = await authDevice(request, env);
    if (!dev) return fail(401, 'Geraet nicht gekoppelt');
    return sync(request, env, dev);
  }

  if ((m = path.match(/^\/api\/sig\/([0-9a-f-]{36})$/i))) {
    const id = m[1].toLowerCase();
    if (method === 'PUT') {
      const dev = await authDevice(request, env);
      if (!dev) return fail(401, 'Geraet nicht gekoppelt');
      return putSignature(request, env, id);
    }
    if (method === 'GET') {
      const ok = (await authDevice(request, env)) || (await hasSession(request, env));
      if (!ok) return fail(401, 'Nicht angemeldet');
      return getSignature(env, id);
    }
  }

  if ((m = path.match(/^\/api\/archive\/([^/]+)$/)) && method === 'POST') {
    const dev = await authDevice(request, env);
    if (!dev) return fail(401, 'Geraet nicht gekoppelt');
    return uploadArchive(request, env, decodeURIComponent(m[1]));
  }

  if (path.startsWith('/api/admin/')) return adminRoutes(request, env, url, path, method);

  return fail(404, 'Nicht gefunden');
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (!url.pathname.startsWith('/api/')) return env.ASSETS.fetch(request);
    try {
      return await handleApi(request, env, url);
    } catch (e) {
      if (e instanceof HttpError) return fail(e.status, e.message);
      console.error(e);
      return fail(500, 'Serverfehler');
    }
  },
};
