// @include core,schedule,dashboard,ai
// Save today's row: plan, goals at zero (or kept if the day already started) and the Morning Plan card.
const prep = $('@@PREP@@').first().json;
const dash = prep.dash; const now = pktParts();
const got = aiJson($input.first().json);
const card = { summary: prep.fallback.summary, framework_insight: '', framework_source: '' };
if (got && str(got.summary)) {
  card.summary = str(got.summary, 600);
  card.framework_insight = str(got.framework_insight, 300);
  card.framework_source = card.framework_insight ? str(got.framework_source, 120) : '';
  if (isObj(got.next_actions)) {
    dash.roadmap.forEach(function (x) { if (!isMasjid(x) && str(got.next_actions[x.id])) x.next_action = str(got.next_actions[x.id], 240); });
  }
}
addReport(dash, {
  id: 'morning-' + now.date, type: 'MORNING_STRATEGY', title: 'Morning Plan', created_pkt: now.stamp, alignment_score: prep.score,
  summary: card.summary, drift_breakdown: [], framework_insight: card.framework_insight, framework_source: card.framework_source,
  adjustments: [], full_url: prep.sheet_url,
});
return [{ json: { write: prep.can_write, row: stateRow(dash, prep.sheet_url, now) } }];
