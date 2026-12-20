// @include core
// One place for this workflow's settings. Replace both placeholders (or set OS_APP_TOKEN on the server).
const CONFIG = {
  app_token: 'REPLACE_WITH_APP_BEARER_TOKEN',
  sheet_id: 'REPLACE_WITH_GOOGLE_SHEET_ID',
};
const input = $input.first().json || {};
let expected = CONFIG.app_token;
try { if ($env.OS_APP_TOKEN) expected = String($env.OS_APP_TOKEN); } catch (e) { /* env access is blocked: use the constant */ }
const headers = input.headers || {};
const given = String(headers.authorization || headers.Authorization || '').replace(/^Bearer\s+/i, '').trim();
const configured = expected.indexOf('REPLACE_WITH_') !== 0 && expected.length >= 16;
const authorized = Boolean(configured && given && safeEqual(given, expected));
let body = input.body;
if (typeof body === 'string') body = safeParse(body, {});
if (!isObj(body)) body = {};
const now = pktParts();
return [{ json: {
  authorized: authorized, date_pkt: now.date, time_pkt: now.time,
  sheet_id: CONFIG.sheet_id, sheet_url: sheetUrlOf(CONFIG.sheet_id), body: authorized ? body : {},
} }];
