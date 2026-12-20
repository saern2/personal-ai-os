// @include core,schedule,dashboard
// Apply or dismiss one suggested change. Accepted changes are saved for tomorrow's plan.
const c = loadContext('@@GUARD@@', '@@SETTINGS@@', '@@STATE@@');
const reportId = str(c.g.body.report_id, 80); const adjId = str(c.g.body.adjustment_id, 80);
const accept = String(c.g.body.action || '').toUpperCase() === 'ACCEPT';
let found = null;
(Array.isArray(c.dash.coach_reports) ? c.dash.coach_reports : []).forEach(function (r) {
  if (!isObj(r) || (reportId && r.id !== reportId)) return;
  (Array.isArray(r.adjustments) ? r.adjustments : []).forEach(function (a) { if (isObj(a) && a.id === adjId) found = a; });
});
let overrides = overridesOf(c.settings).filter(function (o) { return o.id !== adjId; });
let response;
if (!found) {
  response = { status: 'not_found', roadmap: [], message: 'That suggestion is no longer on today\'s list.' };
} else {
  found.status = accept ? 'ACCEPTED' : 'REJECTED';
  if (accept) {
    const entry = { id: found.id, text: str(found.text, 240), accepted_on: c.now.date };
    if (isObj(found.rule)) entry.rule = found.rule;
    overrides = [entry].concat(overrides).slice(0, 10);
  }
  response = { status: 'ok', roadmap: [], message: accept ? 'Saved. It applies from tomorrow morning.' : 'Dismissed.' };
}
return [{ json: {
  response: response,
  write: Boolean(found) && c.existed && c.canWrite,
  row: stateRow(c.dash, c.g.sheet_url, c.now),
  setting: { key: 'active_rule_overrides_json', value: JSON.stringify(overrides), updated_at: c.now.stamp },
} }];
