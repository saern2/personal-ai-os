// ---- core: PKT time, parsing and sheet-row helpers ----
const PKT_OFFSET_MS = 5 * 60 * 60 * 1000; // Pakistan is UTC+5 all year (no DST).
const DOW = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
function pad2(n) { return (n < 10 ? '0' : '') + n; }
function pktParts(ms) {
  const d = new Date((ms == null ? Date.now() : ms) + PKT_OFFSET_MS);
  const date = d.getUTCFullYear() + '-' + pad2(d.getUTCMonth() + 1) + '-' + pad2(d.getUTCDate());
  const time = pad2(d.getUTCHours()) + ':' + pad2(d.getUTCMinutes());
  return { date: date, time: time, minutes: d.getUTCHours() * 60 + d.getUTCMinutes(), dow: DOW[d.getUTCDay()], stamp: date + ' ' + time };
}
function dateUtc(dateStr) { const p = String(dateStr).split('-').map(Number); return new Date(Date.UTC(p[0], p[1] - 1, p[2])); }
function dowOf(dateStr) { return DOW[dateUtc(dateStr).getUTCDay()]; }
function addDays(dateStr, n) {
  const d = new Date(dateUtc(dateStr).getTime() + n * 86400000);
  return d.getUTCFullYear() + '-' + pad2(d.getUTCMonth() + 1) + '-' + pad2(d.getUTCDate());
}
function isDate(s) { return typeof s === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(s); }
function toMin(hhmm) {
  const m = /^(\d{1,2}):(\d{2})/.exec(String(hhmm == null ? '' : hhmm).trim());
  if (!m) return null;
  const h = Number(m[1]); const mi = Number(m[2]);
  if (h > 23 || mi > 59) return null;
  return h * 60 + mi;
}
function fromMin(m) { const v = ((Math.round(m) % 1440) + 1440) % 1440; return pad2(Math.floor(v / 60)) + ':' + pad2(v % 60); }
function clamp(n, lo, hi) { return Math.max(lo, Math.min(hi, n)); }
function int(v, def) { const n = Math.round(Number(v)); return Number.isFinite(n) ? n : def; }
function str(v, max) {
  let s = (v == null) ? '' : (typeof v === 'string' ? v : String(v));
  s = s.replace(/\s+/g, ' ').trim();
  return (max && s.length > max) ? s.slice(0, max - 1).trim() + '…' : s;
}
function isObj(v) { return v !== null && typeof v === 'object' && !Array.isArray(v); }
function safeParse(text, fallback) {
  if (isObj(text) || Array.isArray(text)) return text;
  if (typeof text !== 'string' || !text.trim()) return fallback;
  try { return JSON.parse(text); } catch (e) { return fallback; }
}
function safeEqual(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}
// Small non-cryptographic hash (two FNV-1a passes) for stable row ids. No require() needed.
function hashId(text) {
  const s = String(text);
  let a = 0x811c9dc5; let b = 0x01000193;
  for (let i = 0; i < s.length; i++) {
    const c = s.charCodeAt(i);
    a = Math.imul(a ^ c, 0x01000193) >>> 0;
    b = Math.imul(b ^ (c + i), 0x811c9dc5) >>> 0;
  }
  return ('0000000' + a.toString(16)).slice(-8) + ('0000000' + b.toString(16)).slice(-8);
}
function sheetUrlOf(id) { return 'https://docs.google.com/spreadsheets/d/' + id + '/edit'; }
// All rows a previous node produced. Empty when the node did not run or returned nothing.
function rows(nodeName) {
  try { return $(nodeName).all().map(function (i) { return (i && i.json) || {}; }); } catch (e) { return []; }
}
// True when a sheet read failed (the node continued with an error item). Never write over data then.
function readFailed(nodeName, column) {
  const r = rows(nodeName);
  return r.some(function (x) { return x.error !== undefined && x[column] === undefined; });
}
function settingsFrom(list) {
  const out = {};
  (list || []).forEach(function (r) {
    const k = str(r.key);
    if (k) out[k] = (r.value == null) ? '' : String(r.value);
  });
  return out;
}
// Parsed body of an HTTP Request result. n8n puts JSON under "body" and plain text under "data".
function httpBody(http) {
  if (!isObj(http)) return null;
  return safeParse(http.body !== undefined ? http.body : http.data, null);
}
