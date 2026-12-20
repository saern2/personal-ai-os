// @include core,schedule
// Settings for the two daily runs. Replace the placeholder with your Google Sheet ID.
const CONFIG = { sheet_id: 'REPLACE_WITH_GOOGLE_SHEET_ID' };
const now = pktParts();
const p = now.date.split('-');
const a = (DEFAULT_PROFILE.prayer_anchors || {}).aladhan_params || {};
return [{ json: {
  date_pkt: now.date, yesterday_pkt: addDays(now.date, -1), time_pkt: now.time, date_dmy: p[2] + '-' + p[1] + '-' + p[0],
  sheet_id: CONFIG.sheet_id, sheet_url: sheetUrlOf(CONFIG.sheet_id),
  aladhan: { city: a.city || 'Hyderabad', country: a.country || 'Pakistan', method: String(a.method || 1), school: String(a.school || 1) },
} }];
