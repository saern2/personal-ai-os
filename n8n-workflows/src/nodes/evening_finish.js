// @include core,schedule,dashboard,ai
// Append the Evening Review card (3 lines + 1-2 changes for tomorrow) to today's row.
const prep = $('@@PREP@@').first().json;
const dash = prep.dash; const now = pktParts();
const got = aiJson($input.first().json);
let lines = prep.fallback.lines; let adjustments = prep.fallback.adjustments; let insight = ''; let source = '';
const KEYS = ['snap-publish', 'email-launch', 'branding', 'dm-sprint', 'snap-create', 'snap-overflow', 'mvp', 'ai-course'];
if (got && Array.isArray(got.lines)) {
  const l = got.lines.map(function (x) { return str(x, 190); }).filter(Boolean).slice(0, 3);
  if (l.length === 3) {
    lines = l;
    insight = str(got.framework_insight, 300); source = insight ? str(got.framework_source, 120) : '';
    const adj = (Array.isArray(got.adjustments) ? got.adjustments : []).filter(function (a) { return isObj(a) && str(a.text); }).slice(0, 2);
    if (adj.length) adjustments = adj;
  }
}
const old = (Array.isArray(dash.coach_reports) ? dash.coach_reports : []).filter(function (r) { return isObj(r) && r.id === 'review-' + now.date; })[0];
const report = {
  id: 'review-' + now.date, type: 'EVENING_AUDIT', title: 'Evening Review', created_pkt: now.stamp, alignment_score: prep.score,
  summary: lines.join(' '), drift_breakdown: prep.drift, framework_insight: insight, framework_source: source,
  adjustments: adjustments.map(function (a, i) {
    const id = 'adj-' + now.date + '-' + (i + 1);
    const before = old && Array.isArray(old.adjustments) ? old.adjustments.filter(function (x) { return isObj(x) && x.id === id && x.text === str(a.text, 240); })[0] : null;
    const out = { id: id, text: str(a.text, 240), status: before ? before.status : 'PENDING' };
    const r = a.rule;
    if (isObj(r) && KEYS.indexOf(String(r.block_key)) >= 0) {
      const rule = { block_key: String(r.block_key) };
      if (toMin(r.start_pkt) != null) rule.start_pkt = fromMin(toMin(r.start_pkt));
      if (toMin(r.end_pkt) != null) rule.end_pkt = fromMin(toMin(r.end_pkt));
      if (LOCK_MODES.indexOf(String(r.lock_mode).toUpperCase()) >= 0) rule.lock_mode = String(r.lock_mode).toUpperCase();
      if (Object.keys(rule).length > 1) out.rule = rule;
    }
    return out;
  }),
  full_url: prep.sheet_url,
};
addReport(dash, report);
return [{ json: { write: prep.can_write, row: stateRow(dash, prep.sheet_url, now) } }];
