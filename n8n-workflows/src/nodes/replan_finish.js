// @include core,schedule,dashboard,ai
// Apply only the model's valid changes, save the new plan, return it.
const prep = $('@@PREP@@').first().json;
const ctx = prep.ctx; const dash = prep.dash; const now = pktParts();
const profile = DEFAULT_PROFILE;
let blocks = prep.blocks; let summary = ctx.note;
const got = aiJson($input.first().json);
if (got) {
  (Array.isArray(got.changes) ? got.changes : []).slice(0, 12).forEach(function (ch) {
    if (!isObj(ch) || ctx.movable_ids.indexOf(ch.id) < 0) return;
    const blk = blocks.filter(function (x) { return x.id === ch.id; })[0];
    if (!blk) return;
    const s = ch.start_pkt != null ? toMin(ch.start_pkt) : toMin(blk.start_pkt);
    const e = ch.end_pkt != null ? toMin(ch.end_pkt) : toMin(blk.end_pkt);
    const okTime = s != null && e != null && e - s >= 10 && e - s <= 240 && e > now.minutes && e <= ctx.day_end
      && !ctx.fixed.some(function (w) { return s < w.e && e > w.s && !(toMin(blk.start_pkt) < w.e && toMin(blk.end_pkt) > w.s); });
    if (okTime) { blk.start_pkt = fromMin(s); blk.end_pkt = fromMin(e); }
    if (str(ch.next_action)) blk.next_action = str(ch.next_action, 240);
  });
  if (str(got.summary)) summary = str(got.summary, 400);
}
blocks = cleanRoadmap(blocks);
dash.roadmap = blocks;
const quotas = cleanQuotas(dash.quotas, profile);
addReport(dash, {
  id: 'replan-' + now.date + '-' + now.time.replace(':', ''), type: 'LIVE_RECALIBRATION', title: 'Plan updated', created_pkt: now.stamp,
  alignment_score: scoreOf(quotas), summary: summary, drift_breakdown: [], framework_insight: '', framework_source: '', adjustments: [], full_url: prep.sheet_url,
});
const links = isObj(dash.source_links) ? dash.source_links : {};
return [{ json: {
  response: {
    active_block: activeAt(blocks, now.minutes) || nextAfter(blocks, now.minutes) || null, roadmap: blocks,
    source_links: { notion_url: str(links.notion_url, 300), sheet_url: prep.sheet_url },
  },
  write: prep.can_write, row: stateRow(dash, prep.sheet_url, now),
} }];
