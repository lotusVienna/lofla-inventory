'use strict';

const FORMS = [
  { id: 'kuehl', de: 'Kühltemperaturkontrolle', zh: '冷藏温度检查' },
  { id: 'wareneingang', de: 'Wareneingangskontrolle', zh: '进货验收检查' },
  { id: 'reinigung', de: 'Reinigungs- und Desinfektionsplan', zh: '清洁与消毒计划' },
  { id: 'getraenke', de: 'Getränke-Tagesprotokoll', zh: '饮料记录' },
  { id: 'schaedlinge', de: 'Schädlingsmonitoring – Kontrollblatt', zh: '虫害检查表' },
  { id: 'massnahme', de: 'Schädlingsmonitoring – Maßnahmenblatt', zh: '虫害措施表' },
  { id: 'notlicht', de: 'Sicherheitsbeleuchtung – Monatsprüfung', zh: '出口标志灯 每月检查' },
  { id: 'notlicht_jahr', de: 'Sicherheitsbeleuchtung – Jahresprüfung', zh: '出口标志灯 年度检查' },
];
const FORM_BY_ID = Object.fromEntries(FORMS.map((f) => [f.id, f]));

const FREQ = [
  ['täglich', 'täglich · 每天'], ['wöchentlich', 'wöchentlich · 每周'], ['monatlich', 'monatlich · 每月'],
  ['bei Bedarf', 'bei Bedarf · 按需'], ['', 'noch offen · 待定'],
];
const LIST_SPECS = {
  cleaning: {
    de: 'Reinigungsplan · 清洁计划', nameLabel: 'Reinigungsobjekt',
    fields: [
      { k: 'zh', label: 'Chinesisch · 中文名称' },
      { k: 'freq', label: 'Häufigkeit · 频率', choices: FREQ },
      { k: 'how', label: 'Wie (Methode) · 方法', multiline: true },
      { k: 'agent', label: 'Reinigungsmittel · 清洁剂' },
      { k: 'contact', label: 'Einwirkzeit / Dosierung · 作用时间/用量' },
    ],
  },
  drinks: { de: 'Getränke · 饮料', nameLabel: 'Name', fields: [] },
  devices: {
    de: 'Kühl-/Tiefkühlgeräte · 冰箱/冷冻柜', nameLabel: 'Name',
    fields: [
      { k: 'min', label: 'Mindest-Temperatur °C · 最低' },
      { k: 'max', label: 'Höchst-Temperatur °C · 最高' },
      { k: 'default', label: 'Standardtemperatur °C · 默认' },
    ],
  },
  lights: {
    de: 'Ausgangsleuchten · 出口标志灯', nameLabel: 'Name / Standort',
    fields: [{ k: 'pos', label: 'Beschreibung · 备注' }],
  },
};

const $ = (s, el = document) => el.querySelector(s);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
const pad = (n) => String(n).padStart(2, '0');
const fmtDT = (ms) => { const d = new Date(ms); return `${pad(d.getDate())}.${pad(d.getMonth() + 1)}.${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`; };
const fmtD = (ms) => fmtDT(ms).slice(0, 10);
const isoDate = (s) => (/^\d{4}-\d{2}-\d{2}$/.test(s) ? `${s.slice(8, 10)}.${s.slice(5, 7)}.${s.slice(0, 4)}` : s || '');
const yn = (c) => (c === 'ja' ? 'Ja' : c === 'nein' ? 'Nein' : '–');

const state = { items: {}, tab: 'entries' };

async function api(path, opts = {}) {
  const res = await fetch(path, {
    method: opts.method || 'GET',
    headers: { 'content-type': 'application/json', 'x-requested-with': 'nf' },
    body: opts.body ? JSON.stringify(opts.body) : undefined,
    credentials: 'same-origin',
  });
  if (res.status === 401 && path !== '/api/login') { showLogin(); throw new Error('Nicht angemeldet'); }
  const data = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
  return data;
}

function showLogin() { $('#app').hidden = true; $('#login').hidden = false; }
function showApp() { $('#login').hidden = true; $('#app').hidden = false; }

// ---------- Beschreibung eines Eintrags (wie in der App) ----------

function nameOf(list, id) {
  const it = (state.items[list] || []).find((x) => x.id === id);
  return it ? it.name : id;
}

function describe(e) {
  const v = e.v; const out = [];
  const ids = (list, prefix) => {
    const all = (state.items[list] || []).map((x) => x.id);
    const used = Object.keys(v).filter((k) => k.startsWith(prefix)).map((k) => k.slice(prefix.length));
    return [...new Set([...all, ...used])].filter((id) => Object.prototype.hasOwnProperty.call(v, prefix + id));
  };
  switch (e.form) {
    case 'kuehl':
      for (const id of ids('devices', 't.')) {
        out.push(`${v['n.' + id] || nameOf('devices', id)}: ${v['t.' + id]} °C${v['s.' + id] ? ` (Soll ${v['s.' + id]})` : ''}${v['x.' + id] === '1' ? '  ⚠ Abweichung' : ''}`);
      }
      if (v.note) out.push('Abweichung / Maßnahme: ' + v.note);
      break;
    case 'wareneingang': {
      out.push('Lieferant: ' + (v.supplier || ''));
      const n = parseInt(v.lines || '0', 10);
      for (let i = 0; i < n; i++) {
        out.push(`${v[`l${i}.ware`] || ''}, ${v[`l${i}.menge`] || ''} · Verpackung ${yn(v[`l${i}.pack`])} · Frische ${yn(v[`l${i}.fresh`])} · Kennzeichnung ${yn(v[`l${i}.label`])} · Temp ${v[`l${i}.temp`] || '–'} · ${({ angenommen: 'Angenommen', teilweise: 'Teilweise angenommen', abgelehnt: 'Zurückgewiesen' })[v[`l${i}.accept`]] || '–'}`);
        if (v[`l${i}.note`]) out.push('   Abweichung / Maßnahme: ' + v[`l${i}.note`]);
      }
      break;
    }
    case 'reinigung': {
      const done = (state.items.cleaning || []).filter((x) => v['c.' + x.id] === '1').map((x) => x.name);
      out.push(`Erledigt (${done.length}):`); done.forEach((d) => out.push('• ' + d));
      if (v.note) out.push('Bemerkung: ' + v.note);
      break;
    }
    case 'getraenke':
      out.push(({ tag: 'Tagesverbrauch (nur Mitarbeiter + Gratisgetränke)', eingang: 'Wareneingang', bestand: 'Monatsendbestand' })[v.mode] || v.mode || '');
      for (const d of state.items.drinks || []) if (v['d.' + d.id]) out.push(`${d.name}: ${v['d.' + d.id]}`);
      break;
    case 'schaedlinge':
      for (const k of Object.keys(v).filter((x) => x.startsWith('p.')).sort()) {
        const id = k.slice(2);
        out.push(`${id}: ${v[k] === 'ok' ? 'In Ordnung' : v[k] === 'auffaellig' ? 'AUFFÄLLIG' : v[k]}${v['pm.' + id] ? ' – ' + v['pm.' + id] : ''}`);
      }
      if (v.note) out.push('Weitere Feststellungen: ' + v.note);
      break;
    case 'massnahme':
      out.push('Kontrollpunkt: ' + (v.point || '–'), 'Feststellung: ' + (v.befund || ''), 'Sofortmaßnahme: ' + (v.sofort || ''));
      if (v.weitere) out.push('Weitere Maßnahmen: ' + v.weitere);
      if (v.nachkontrolle) out.push('Nachkontrolle am: ' + v.nachkontrolle);
      out.push('Status: ' + (v.status === 'erledigt' ? 'Erledigt' : 'Weitere Kontrolle erforderlich'));
      break;
    case 'notlicht':
      for (const id of ids('lights', 's.')) {
        const bad = ['s', 'a', 'b'].some((p) => v[`${p}.${id}`] === 'nein');
        out.push(`${v['n.' + id] || nameOf('lights', id)}: Sicht ${yn(v['s.' + id])} · Anzeige ${yn(v['a.' + id])} · Batteriebetrieb ${yn(v['b.' + id])}${bad ? '  ⚠ Mangel' : ''}`);
      }
      if (v.note) out.push('Mangel / Maßnahme: ' + v.note);
      break;
    case 'notlicht_jahr':
      out.push('Prüfdatum: ' + isoDate(v.datum), 'Durchgeführt von: ' + (v.firma || 'Eigenprüfung (Betrieb)'));
      if (v.von) out.push(`Stromkreis abgeschaltet von ${v.von} bis ${v.bis || ''} Uhr (${v.dauer || ''} Minuten)`);
      if (v.geladen) out.push('Vorher ≥ 24 h am Netz geladen: ' + yn(v.geladen));
      for (const id of Object.keys(v).filter((k) => k.startsWith('k.')).map((k) => k.slice(2))) {
        out.push(`${v['n.' + id] || nameOf('lights', id)}: brennt am Ende ${yn(v['k.' + id])}`);
      }
      out.push('Mindestleuchtdauer 1 h erreicht: ' + yn(v.kapazitaet), 'Ergebnis: ' + (v.ergebnis === 'maengel' ? 'Mängel festgestellt' : 'ohne Mängel'));
      if (v.mangel) out.push('Mängel / Maßnahmen: ' + v.mangel);
      if (v.bem) out.push('Bemerkung: ' + v.bem);
      if (v.befundnr) out.push('Prüfbefund-Nr.: ' + v.befundnr);
      out.push('Nächste Prüfung bis: ' + isoDate(v.faellig));
      break;
    default: break;
  }
  return out;
}

function hasIssue(e) {
  const v = e.v;
  switch (e.form) {
    case 'kuehl': return 'note' in v;
    case 'wareneingang': return Object.keys(v).some((k) => k.endsWith('.note'));
    case 'schaedlinge': return Object.values(v).includes('auffaellig');
    case 'massnahme': return true;
    case 'notlicht': return 'note' in v || Object.entries(v).some(([k, x]) => x === 'nein' && /^[sab]\./.test(k));
    case 'notlicht_jahr': return v.kapazitaet === 'nein' || v.ergebnis === 'maengel';
    default: return false;
  }
}

// ---------- Tabs ----------

async function loadItems() {
  const { items } = await api('/api/admin/items?all=1');
  state.items = {};
  for (const it of items) (state.items[it.list] ||= []).push(it);
}

async function viewEntries() {
  const now = new Date();
  const month = `${now.getFullYear()}-${pad(now.getMonth() + 1)}`;
  $('#view').innerHTML = `
    <h2>Einträge · 记录</h2>
    <div class="bar">
      <div><label>Formular · 表格</label>
        <select id="fForm"><option value="">Alle · 全部</option>${FORMS.map((f) => `<option value="${f.id}">${esc(f.de)} · ${esc(f.zh)}</option>`).join('')}</select></div>
      <div><label>Monat · 月份</label><input type="month" id="fMonth" value="${month}"></div>
      <button class="primary" id="fLoad">Laden · 加载</button>
    </div>
    <div id="entriesOut" class="muted">…</div>`;
  const load = async () => {
    await loadItems();
    const [y, m] = $('#fMonth').value.split('-').map(Number);
    const from = new Date(y, m - 1, 1).getTime(); const to = new Date(y, m, 1).getTime();
    const form = $('#fForm').value;
    const { entries } = await api(`/api/admin/entries?from=${from}&to=${to}&limit=1000${form ? '&form=' + form : ''}`);
    if (!entries.length) { $('#entriesOut').innerHTML = 'Keine Einträge. · 没有记录。'; return; }
    $('#entriesOut').innerHTML = `<table><thead><tr><th>Datum · 日期</th><th>Formular · 表格</th><th>Name · 姓名</th><th></th></tr></thead><tbody>${
      entries.map((e) => `<tr class="row" data-id="${e.id}"><td>${fmtDT(e.t)}</td><td>${esc(FORM_BY_ID[e.form]?.de || e.form)}</td><td>${esc(e.name)}${e.v._editedAt ? ' <span class="muted">(geändert)</span>' : ''}</td><td>${hasIssue(e) ? '<span class="warn">⚠</span>' : ''}</td></tr>`).join('')
    }</tbody></table>`;
    const byId = Object.fromEntries(entries.map((e) => [e.id, e]));
    document.querySelectorAll('#entriesOut tr.row').forEach((tr) => tr.addEventListener('click', () => {
      const next = tr.nextElementSibling;
      if (next && next.classList.contains('detail')) { next.remove(); return; }
      const e = byId[tr.dataset.id];
      const d = document.createElement('tr'); d.className = 'detail';
      d.innerHTML = `<td colspan="4"><ul class="lines">${describe(e).map((l) => `<li>${esc(l)}</li>`).join('')}</ul>
        ${e.hasSig ? `<img class="sig" src="/api/sig/${e.id}" alt="Unterschrift">` : ''}
        <div class="actions"><button class="danger" data-del="${e.id}">Löschen · 删除</button></div></td>`;
      tr.after(d);
      d.querySelector('[data-del]').addEventListener('click', async () => {
        if (!confirm('Eintrag wirklich löschen? · 确定删除这条记录？\n(wird auch auf den Geräten gelöscht · 设备上也会删除)')) return;
        await api('/api/admin/entries/' + e.id, { method: 'DELETE' });
        load();
      });
    }));
  };
  $('#fLoad').addEventListener('click', () => load().catch((e) => { $('#entriesOut').innerHTML = `<span class="err">${esc(e.message)}</span>`; }));
  load().catch((e) => { $('#entriesOut').innerHTML = `<span class="err">${esc(e.message)}</span>`; });
}

async function viewLists() {
  await loadItems();
  const cur = state.currentList || 'cleaning';
  const spec = LIST_SPECS[cur];
  const rows = (state.items[cur] || []).filter((x) => !x.deleted);
  $('#view').innerHTML = `
    <h2>Listen · 列表</h2>
    <div class="bar">
      <div><label>Liste · 列表</label>
        <select id="lSel">${Object.entries(LIST_SPECS).map(([k, s]) => `<option value="${k}" ${k === cur ? 'selected' : ''}>${esc(s.de)}</option>`).join('')}</select></div>
      <button class="primary" id="lNew">+ Neu · 新增</button>
    </div>
    <p class="muted">Löschen entfernt den Eintrag aus App und Formularen; bisherige Aufzeichnungen und PDFs bleiben erhalten. · 删除后该项从app和表格中消失，已有记录和PDF不受影响。</p>
    <table><thead><tr><th>${esc(spec.nameLabel)}</th>${spec.fields.map((f) => `<th>${esc(f.label.split(' · ')[0])}</th>`).join('')}<th>Aktiv</th><th></th></tr></thead><tbody>${
      rows.map((it) => `<tr><td>${esc(it.name)}</td>${spec.fields.map((f) => `<td>${esc(it.attrs[f.k] || '')}</td>`).join('')}<td>${it.active ? 'ja' : 'nein'}</td>
        <td><button class="ghost" data-edit="${it.id}">Bearbeiten</button> <button class="danger" data-del="${it.id}">Löschen</button></td></tr>`).join('') || `<tr><td colspan="${spec.fields.length + 3}" class="muted">Noch keine Einträge – sie erscheinen nach der ersten Synchronisierung der App. · 还没有数据，手机首次同步后会出现。</td></tr>`
    }</tbody></table>`;
  $('#lSel').addEventListener('change', (e) => { state.currentList = e.target.value; viewLists(); });
  $('#lNew').addEventListener('click', () => editItem(cur, null));
  document.querySelectorAll('[data-edit]').forEach((b) => b.addEventListener('click', () => editItem(cur, rows.find((x) => x.id === b.dataset.edit))));
  document.querySelectorAll('#view [data-del]').forEach((b) => b.addEventListener('click', async () => {
    const it = rows.find((x) => x.id === b.dataset.del);
    if (!confirm(`„${it.name}“ löschen? · 删除“${it.name}”？`)) return;
    await api(`/api/admin/items/${cur}/${it.id}`, { method: 'DELETE' });
    viewLists();
  }));
}

function editItem(list, item) {
  const spec = LIST_SPECS[list];
  const dlg = $('#dlg');
  dlg.innerHTML = `<form method="dialog" id="itemForm">
    <h3>${item ? 'Bearbeiten · 编辑' : 'Neu · 新增'}</h3>
    <label>${esc(spec.nameLabel)}</label><input id="iName" value="${esc(item?.name || '')}" required>
    ${spec.fields.map((f) => `<label>${esc(f.label)}</label>${
      f.choices ? `<select data-k="${f.k}">${f.choices.map(([v, l]) => `<option value="${esc(v)}" ${(item?.attrs[f.k] || '') === v ? 'selected' : ''}>${esc(l)}</option>`).join('')}</select>`
        : f.multiline ? `<textarea data-k="${f.k}" rows="3">${esc(item?.attrs[f.k] || '')}</textarea>`
          : `<input data-k="${f.k}" value="${esc(item?.attrs[f.k] || '')}">`}`).join('')}
    <label><input type="checkbox" id="iActive" style="width:auto" ${item?.active === false ? '' : 'checked'}> Aktiv · 启用</label>
    <p id="iErr" class="err"></p>
    <div class="actions"><button type="button" class="ghost" id="iCancel">Abbrechen</button><button class="primary" type="submit">Speichern · 保存</button></div>
  </form>`;
  dlg.showModal();
  $('#iCancel').addEventListener('click', () => dlg.close());
  $('#itemForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const attrs = { ...(item?.attrs || {}) };
    dlg.querySelectorAll('[data-k]').forEach((el) => { attrs[el.dataset.k] = el.value.trim(); });
    delete attrs.deleted;
    const body = { name: $('#iName').value.trim(), attrs, active: $('#iActive').checked };
    try {
      if (item) await api(`/api/admin/items/${list}/${item.id}`, { method: 'PUT', body });
      else await api(`/api/admin/items/${list}`, { method: 'POST', body });
      dlg.close();
      viewLists();
    } catch (e) { $('#iErr').textContent = e.message; }
  });
}

function archiveTitle(name) {
  const m = name.match(/^(\d{4})-(\d{2})_(.+)\.pdf$/);
  if (!m) return name;
  const months = ['Jänner', 'Februar', 'März', 'April', 'Mai', 'Juni', 'Juli', 'August', 'September', 'Oktober', 'November', 'Dezember'];
  const f = FORM_BY_ID[m[3]];
  return `${months[Number(m[2]) - 1]} ${m[1]} – ${f ? f.de : m[3]}`;
}

async function viewArchive() {
  const { files } = await api('/api/admin/archive');
  $('#view').innerHTML = `
    <h2>PDF-Archiv · PDF归档</h2>
    <p class="muted">Monatsberichte werden von den Geräten nach Monatsende hochgeladen. Hier können sie gelöscht werden – am Gerät geht das nicht. · 月度报告由设备在月底后上传；只有在这里才能删除，手机上不能删除。</p>
    <table><thead><tr><th>Bericht · 报告</th><th>Größe</th><th>Hochgeladen</th><th></th></tr></thead><tbody>${
      files.map((f) => `<tr><td>${esc(archiveTitle(f.name))}</td><td>${Math.round(f.size / 1024)} KB</td><td>${fmtDT(f.uploaded_at)}</td>
        <td><a href="/api/admin/archive/${encodeURIComponent(f.name)}" target="_blank" rel="noopener"><button class="ghost">Öffnen · 打开</button></a>
        <button class="danger" data-del="${esc(f.name)}">Löschen · 删除</button></td></tr>`).join('') || '<tr><td colspan="4" class="muted">Noch keine Berichte. · 暂无。</td></tr>'
    }</tbody></table>`;
  document.querySelectorAll('#view [data-del]').forEach((b) => b.addEventListener('click', async () => {
    if (!confirm('PDF wirklich löschen? Es wird auch von den Geräten entfernt. · 确定删除？设备上的副本也会被删除。')) return;
    await api('/api/admin/archive/' + encodeURIComponent(b.dataset.del), { method: 'DELETE' });
    viewArchive();
  }));
}

async function viewDevices() {
  const { devices } = await api('/api/admin/devices');
  $('#view').innerHTML = `
    <h2>Geräte · 设备</h2>
    <div class="card">
      <button class="primary" id="pairBtn">Kopplungscode erzeugen · 生成配对码</button>
      <div id="pairOut" style="margin-top:10px"></div>
      <p class="muted">In der App: Einstellungen → Synchronisierung → Server-Adresse und Code eingeben. Der Code gilt 10 Minuten und nur einmal. · 在app里：设置 → 同步 → 输入服务器地址和配对码；10分钟内有效，只能用一次。</p>
    </div>
    <table><thead><tr><th>Gerät · 设备</th><th>Gekoppelt</th><th>Zuletzt aktiv</th><th>Status</th><th></th></tr></thead><tbody>${
      devices.map((d) => `<tr><td>${esc(d.name)}</td><td>${fmtDT(d.created_at)}</td><td>${d.last_seen ? fmtDT(d.last_seen) : '–'}</td><td>${d.revoked ? '<span class="warn">gesperrt</span>' : 'aktiv'}</td>
        <td>${d.revoked ? '' : `<button class="danger" data-rev="${d.id}">Sperren · 停用</button>`}</td></tr>`).join('') || '<tr><td colspan="5" class="muted">Noch keine Geräte. · 暂无设备。</td></tr>'
    }</tbody></table>`;
  $('#pairBtn').addEventListener('click', async () => {
    const r = await api('/api/admin/pair', { method: 'POST' });
    $('#pairOut').innerHTML = `<div class="code">${esc(r.code)}</div><div class="muted">gültig bis ${fmtDT(r.expiresAt)}</div>`;
  });
  document.querySelectorAll('[data-rev]').forEach((b) => b.addEventListener('click', async () => {
    if (!confirm('Gerät sperren? Es kann dann nicht mehr synchronisieren. · 停用该设备？之后它无法再同步。')) return;
    await api(`/api/admin/devices/${b.dataset.rev}/revoke`, { method: 'POST' });
    viewDevices();
  }));
}

const VIEWS = { entries: viewEntries, lists: viewLists, archive: viewArchive, devices: viewDevices };

function openTab(tab) {
  state.tab = tab;
  document.querySelectorAll('#tabs button').forEach((b) => b.classList.toggle('active', b.dataset.tab === tab));
  Promise.resolve(VIEWS[tab]()).catch((e) => { $('#view').innerHTML = `<p class="err">${esc(e.message)}</p>`; });
}

document.querySelectorAll('#tabs button').forEach((b) => b.addEventListener('click', () => openTab(b.dataset.tab)));
$('#logout').addEventListener('click', async () => { await api('/api/logout', { method: 'POST' }).catch(() => {}); showLogin(); });
$('#loginForm').addEventListener('submit', async (ev) => {
  ev.preventDefault();
  $('#loginErr').textContent = '';
  try {
    await api('/api/login', { method: 'POST', body: { password: $('#pw').value } });
    $('#pw').value = '';
    showApp();
    openTab('entries');
  } catch (e) { $('#loginErr').textContent = e.message; }
});

api('/api/admin/me').then(() => { showApp(); openTab('entries'); }).catch(() => showLogin());
