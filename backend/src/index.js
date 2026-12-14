const FROM = "lofla库存本 <noreply@ledger.lofla.at>";
const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-headers": "authorization,content-type",
  "access-control-allow-methods": "GET,POST,OPTIONS",
  "access-control-max-age": "86400",
};
const J = (o, s = 200) =>
  new Response(JSON.stringify(o), { status: s, headers: { ...CORS, "content-type": "application/json; charset=utf-8" } });
const enc = new TextEncoder();
const hex = (b) => [...new Uint8Array(b)].map((x) => x.toString(16).padStart(2, "0")).join("");
const sha = async (s) => hex(await crypto.subtle.digest("SHA-256", enc.encode(s)));
const rnd = (n) => { const a = new Uint8Array(n); crypto.getRandomValues(a); return hex(a); };
const code6 = () => { const a = new Uint32Array(1); crypto.getRandomValues(a); return String(a[0] % 1000000).padStart(6, "0"); };

async function limit(env, key, max, win) {
  const now = Date.now();
  const r = await env.DB.prepare("SELECT w,c FROM rl WHERE k=?").bind(key).first();
  if (!r || now - r.w >= win) {
    await env.DB.prepare("INSERT INTO rl(k,w,c) VALUES(?,?,1) ON CONFLICT(k) DO UPDATE SET w=excluded.w,c=1").bind(key, now).run();
    return true;
  }
  if (r.c >= max) return false;
  await env.DB.prepare("UPDATE rl SET c=c+1 WHERE k=?").bind(key).run();
  return true;
}

async function sendMail(env, to, code) {
  const res = await fetch(env.MAIL_URL || "https://api.resend.com/emails", {
    method: "POST",
    headers: { authorization: "Bearer " + env.RESEND_API_KEY, "content-type": "application/json" },
    body: JSON.stringify({
      from: FROM,
      to: [to],
      subject: "lofla库存本 / Lagerbuch – " + code,
      text: "你的 lofla库存本 登录验证码是 " + code + "，10 分钟内有效。\n如果不是你本人操作，请忽略这封邮件。\n\nIhr Anmeldecode für lofla Lagerbuch lautet " + code + " (10 Minuten gültig).\nFalls Sie das nicht angefordert haben, ignorieren Sie diese E-Mail.",
    }),
  });
  return res.ok;
}

async function authRequest(req, env) {
  const b = await req.json().catch(() => ({}));
  const email = String(b.email || "").trim().toLowerCase();
  if (email.length > 254 || !/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(email)) return J({ error: "邮箱格式不正确" }, 400);
  const ip = req.headers.get("cf-connecting-ip") || "?";
  if (!(await limit(env, "cd:" + email, 1, 60000))) return J({ error: "请 60 秒后再获取验证码" }, 429);
  if (!(await limit(env, "ip:" + ip, 20, 3600000)) || !(await limit(env, "em:" + email, 5, 3600000)))
    return J({ error: "请求太频繁，请稍后再试" }, 429);
  const code = code6(), salt = rnd(8);
  const hash = await sha(code + ":" + email + ":" + salt);
  await env.DB.prepare(
    "INSERT INTO otp(email,code_hash,salt,expires,attempts) VALUES(?,?,?,?,0) ON CONFLICT(email) DO UPDATE SET code_hash=excluded.code_hash,salt=excluded.salt,expires=excluded.expires,attempts=0"
  ).bind(email, hash, salt, Date.now() + 600000).run();
  if (!(await sendMail(env, email, code))) return J({ error: "邮件发送失败，请稍后重试" }, 502);
  return J({ ok: true });
}

async function authVerify(req, env) {
  const b = await req.json().catch(() => ({}));
  const email = String(b.email || "").trim().toLowerCase();
  const code = String(b.code || "").trim();
  if (!email || !/^\d{6}$/.test(code)) return J({ error: "验证码格式不正确" }, 400);
  if (!(await limit(env, "vf:" + email, 10, 600000))) return J({ error: "尝试次数过多，请稍后再试" }, 429);
  const r = await env.DB.prepare("SELECT * FROM otp WHERE email=?").bind(email).first();
  if (!r || r.expires < Date.now() || r.attempts >= 5) return J({ error: "验证码已失效，请重新获取" }, 400);
  if ((await sha(code + ":" + email + ":" + r.salt)) !== r.code_hash) {
    await env.DB.prepare("UPDATE otp SET attempts=attempts+1 WHERE email=?").bind(email).run();
    return J({ error: "验证码不正确" }, 400);
  }
  await env.DB.prepare("DELETE FROM otp WHERE email=?").bind(email).run();
  const now = Date.now();
  await env.DB.prepare("INSERT OR IGNORE INTO users(email,created_at) VALUES(?,?)").bind(email, now).run();
  const u = await env.DB.prepare("SELECT id FROM users WHERE email=?").bind(email).first();
  const token = rnd(32);
  await env.DB.prepare("INSERT INTO sessions(token_hash,user_id,created_at,expires) VALUES(?,?,?,?)")
    .bind(await sha(token), u.id, now, now + 400 * 864e5).run();
  return J({ token, email });
}

async function session(req, env) {
  const m = (req.headers.get("authorization") || "").match(/^Bearer ([0-9a-f]{64})$/);
  if (!m) return null;
  const h = await sha(m[1]);
  const s = await env.DB.prepare("SELECT user_id,expires FROM sessions WHERE token_hash=?").bind(h).first();
  if (!s || s.expires < Date.now()) return null;
  return { uid: s.user_id, hash: h };
}

const UPSERT =
  "INSERT INTO records(user_id,id,type,qty,unit,item,cust,date,note,status,pay,updated_at,deleted,srv_ts) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?) " +
  "ON CONFLICT(user_id,id) DO UPDATE SET type=excluded.type,qty=excluded.qty,unit=excluded.unit,item=excluded.item,cust=excluded.cust," +
  "date=excluded.date,note=excluded.note,status=excluded.status,pay=excluded.pay,updated_at=excluded.updated_at,deleted=excluded.deleted,srv_ts=excluded.srv_ts " +
  "WHERE excluded.updated_at>records.updated_at";

const str = (v, n) => String(v == null ? "" : v).slice(0, n);

async function sync(req, env, uid) {
  const b = await req.json().catch(() => null);
  if (!b || typeof b !== "object") return J({ error: "请求格式错误" }, 400);
  const now = Date.now();
  const stmts = [];
  let i = 0;
  for (const r of (Array.isArray(b.records) ? b.records : []).slice(0, 100)) {
    const id = String(r && r.id != null ? r.id : "");
    if (!/^\d{1,20}$/.test(id)) continue;
    let ut = Number(r.updated_at) || now;
    if (ut > now + 864e5) ut = now;
    const ts = now * 1000 + i++;
    if (r.deleted) {
      stmts.push(env.DB.prepare(UPSERT).bind(uid, id, null, null, null, null, null, null, null, null, null, ut, 1, ts));
      continue;
    }
    /* type: in / out（进出货）或 trip（行车记录：qty=公里，unit=公/私，item=路线，status=起点读数，pay=终点读数） */
    const isTrip = r.type === "trip";
    if (r.type !== "in" && r.type !== "out" && !isTrip) continue;
    const qty = Number(r.qty);
    if (!(qty < 1e12 && (isTrip ? qty >= 0 : qty > 0))) continue;
    if (!/^\d{4}-\d{2}-\d{2}$/.test(String(r.date))) continue;
    const item = str(r.item, 60).trim(), unit = str(r.unit, 12).trim();
    if (!isTrip && (!item || !unit)) continue;
    /* status：delivered / 已送数量，后面可带 @YYYY-MM-DDTHH:MM（送达时间）；行车记录里是起点读数 */
    const st = /^(?:delivered|\d{1,12}(?:\.\d{1,3})?)(?:@\d{4}-\d{2}-\d{2}T\d{2}:\d{2})?$/.test(String(r.status == null ? "" : r.status)) ? String(r.status) : "";
    const pay = isTrip ? (/^\d{1,12}(\.\d{1,3})?$/.test(String(r.pay == null ? "" : r.pay)) ? String(r.pay) : "") : str(r.pay, 60);
    stmts.push(env.DB.prepare(UPSERT).bind(uid, id, r.type, qty, unit, item, str(r.cust, 40), r.date, str(r.note, 200), st, pay, ut, 0, ts));
  }
  if (b.settings && typeof b.settings === "object") {
    const data = JSON.stringify(b.settings.data || {});
    const ut = Math.min(Number(b.settings.updated_at) || now, now + 864e5);
    if (data.length <= 300000)
      stmts.push(
        env.DB.prepare(
          "INSERT INTO settings(user_id,data,updated_at) VALUES(?,?,?) ON CONFLICT(user_id) DO UPDATE SET data=excluded.data,updated_at=excluded.updated_at WHERE excluded.updated_at>settings.updated_at"
        ).bind(uid, data, ut)
      );
  }
  if (stmts.length) await env.DB.batch(stmts);

  const out = { ok: true, now };
  if (b.since != null) {
    const since = Number(b.since) || 0;
    const { results } = await env.DB.prepare(
      "SELECT id,type,qty,unit,item,cust,date,note,status,pay,updated_at,deleted,srv_ts FROM records WHERE user_id=? AND srv_ts>? ORDER BY srv_ts LIMIT 500"
    ).bind(uid, since).all();
    out.records = results.map((x) => ({ ...x, deleted: !!x.deleted }));
    out.more = results.length === 500;
    out.cursor = results.length ? results[results.length - 1].srv_ts : since;
    const s = await env.DB.prepare("SELECT data,updated_at FROM settings WHERE user_id=?").bind(uid).first();
    out.settings = s ? { data: JSON.parse(s.data), updated_at: s.updated_at } : null;
  }
  return J(out);
}

/* 两个地址之间的开车距离：配置了 GOOGLE_MAPS_API_KEY（Routes API）就用 Google 地图，没有或失败就用 OpenStreetMap */
async function routeKm(req, env, uid) {
  const b = await req.json().catch(() => ({}));
  const from = str(b.from, 200).trim(), to = str(b.to, 200).trim();
  if (!from || !to) return J({ error: "缺少起点或终点地址" }, 400);
  if (!(await limit(env, "rt:" + uid, 200, 3600000))) return J({ error: "请求太频繁，请稍后再试" }, 429);
  let googleErr = "";
  let gk = "";
  try {
    const kr = await env.DB.prepare("SELECT gkey FROM user_keys WHERE user_id=?").bind(uid).first();
    gk = (kr && kr.gkey) || "";
  } catch (e) {}
  if (!gk) gk = env.GOOGLE_MAPS_API_KEY || "";
  if (gk) {
    try {
      const r = await fetch("https://routes.googleapis.com/directions/v2:computeRoutes", {
        method: "POST",
        headers: { "content-type": "application/json", "X-Goog-Api-Key": gk, "X-Goog-FieldMask": "routes.distanceMeters,routes.duration" },
        body: JSON.stringify({ origin: { address: from }, destination: { address: to }, travelMode: "DRIVE", routingPreference: "TRAFFIC_UNAWARE", units: "METRIC" }),
      });
      const j = await r.json().catch(() => ({}));
      const m = j.routes && j.routes[0] && j.routes[0].distanceMeters;
      if (r.ok && m > 0) return J({ km: Math.round(m / 100) / 10, source: "google", gkey: true });
      googleErr = (j.error && j.error.message) || "HTTP " + r.status;
    } catch (e) { googleErr = "network"; }
  }
  try {
    const geo1 = async (q) => {
      const r = await fetch("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&q=" + encodeURIComponent(q), { headers: { "user-agent": "lofla-inventory/1.0", "accept-language": "de" } });
      const a = await r.json().catch(() => []);
      return a && a[0] ? { lat: a[0].lat, lon: a[0].lon } : null;
    };
    /* 整条地址找不到时，依次试：去掉括号里的备注、去掉第一段（常常是店名） */
    const geo = async (q) => {
      const c1 = q.replace(/\([^)]*\)/g, " ").replace(/\s+/g, " ").trim();
      const parts = c1.split(",").map((x) => x.trim()).filter(Boolean);
      const cands = [q];
      if (c1 && c1 !== q) cands.push(c1);
      if (parts.length >= 3) cands.push(parts.slice(1).join(", "));
      for (const c of cands) {
        const g = await geo1(c);
        if (g) return g;
      }
      return null;
    };
    const gkey = !!gk;
    const p1 = await geo(from);
    if (!p1) return J({ error: "找不到地址", addr: from, google: googleErr, gkey }, 422);
    const p2 = await geo(to);
    if (!p2) return J({ error: "找不到地址", addr: to, google: googleErr, gkey }, 422);
    const r = await fetch("https://router.project-osrm.org/route/v1/driving/" + p1.lon + "," + p1.lat + ";" + p2.lon + "," + p2.lat + "?overview=false");
    const j = await r.json().catch(() => ({}));
    const m = j.routes && j.routes[0] && j.routes[0].distance;
    if (m > 0) return J({ km: Math.round(m / 100) / 10, source: "osm", google: googleErr, gkey });
    return J({ error: "无法计算路线", google: googleErr, gkey }, 502);
  } catch (e) {
    return J({ error: "无法获取距离", google: googleErr, gkey: !!gk }, 502);
  }
}

/* 每个账号可以在 app 里保存自己的 Google 地图密钥；没有保存时用 Worker 的 GOOGLE_MAPS_API_KEY */
async function gkeySet(req, env, uid) {
  const b = await req.json().catch(() => ({}));
  const k = str(b.key, 200).trim();
  if (!(await limit(env, "gk:" + uid, 30, 3600000))) return J({ error: "请求太频繁，请稍后再试" }, 429);
  if (!k) {
    await env.DB.prepare("DELETE FROM user_keys WHERE user_id=?").bind(uid).run();
    return J({ ok: true, set: false });
  }
  if (!/^[A-Za-z0-9_-]{20,100}$/.test(k)) return J({ error: "密钥格式不正确，请检查是否复制完整" }, 400);
  await env.DB.prepare(
    "INSERT INTO user_keys(user_id,gkey,updated_at) VALUES(?,?,?) ON CONFLICT(user_id) DO UPDATE SET gkey=excluded.gkey,updated_at=excluded.updated_at"
  ).bind(uid, k, Date.now()).run();
  return J({ ok: true, set: true, tail: k.slice(-4) });
}

async function gkeyStatus(env, uid) {
  const r = await env.DB.prepare("SELECT gkey FROM user_keys WHERE user_id=?").bind(uid).first();
  return J({ set: !!r, tail: r ? r.gkey.slice(-4) : "", shared: !!env.GOOGLE_MAPS_API_KEY });
}

export default {
  async fetch(req, env) {
    if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
    const path = new URL(req.url).pathname;
    try {
      if (req.method === "GET" && (path === "/" || path === "/health")) return J({ ok: true });
      if (req.method !== "POST") return J({ error: "not found" }, 404);
      if (path === "/auth/request") return await authRequest(req, env);
      if (path === "/auth/verify") return await authVerify(req, env);
      const s = await session(req, env);
      if (!s) return J({ error: "未登录或登录已过期" }, 401);
      if (path === "/sync") return await sync(req, env, s.uid);
      if (path === "/route") return await routeKm(req, env, s.uid);
      if (path === "/account/gkey") return await gkeySet(req, env, s.uid);
      if (path === "/account/gkey/status") return await gkeyStatus(env, s.uid);
      if (path === "/auth/logout") {
        await env.DB.prepare("DELETE FROM sessions WHERE token_hash=?").bind(s.hash).run();
        return J({ ok: true });
      }
      if (path === "/account/delete") {
        await env.DB.batch([
          env.DB.prepare("DELETE FROM records WHERE user_id=?").bind(s.uid),
          env.DB.prepare("DELETE FROM settings WHERE user_id=?").bind(s.uid),
          env.DB.prepare("DELETE FROM user_keys WHERE user_id=?").bind(s.uid),
          env.DB.prepare("DELETE FROM sessions WHERE user_id=?").bind(s.uid),
          env.DB.prepare("DELETE FROM users WHERE id=?").bind(s.uid),
        ]);
        return J({ ok: true });
      }
      return J({ error: "not found" }, 404);
    } catch (e) {
      return J({ error: "服务器错误" }, 500);
    }
  },
};
