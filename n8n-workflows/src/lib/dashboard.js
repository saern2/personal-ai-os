// ---- dashboard: today's stored state <-> the strict DashboardDto the phone decodes ----
const MAX_CELL = 45000; // Google Sheets allows 50,000 characters per cell.
const REPORT_TYPES = ['MORNING_STRATEGY', 'LIVE_RECALIBRATION', 'EVENING_AUDIT', 'WEEKLY_CEO'];
function quotaTargets(profile) {
  const q = profile.daily_mandatory_quotas || {}; const b = q.personal_branding || {};
  return {
    snap_lenses: Math.max(1, int((q.snap_lenses || {}).target, 20)),
    email_outreach: Math.max(1, int((q.email_outreach || {}).target, 60)),
    dm_outreach: Math.max(1, int((q.dm_outreach || {}).target_max, 20)),
    branding_posts: Math.max(1, int(b.target, 1) * Math.max(1, (Array.isArray(b.platforms) ? b.platforms : []).length)),
  };
}
function cleanQuotas(quotas, profile) {
  const t = quotaTargets(profile); const out = {};
  QUOTA_KEYS.forEach(function (k) {
    const v = (isObj(quotas) && isObj(quotas[k])) ? quotas[k] : {};
    out[k] = { done: Math.max(0, int(v.done, 0)), target: Math.max(1, int(v.target, t[k])) };
  });
  return out;
}
function remainingOf(quotas) {
  const out = {};
  QUOTA_KEYS.forEach(function (k) { out[k] = Math.max(0, quotas[k].target - quotas[k].done); });
  return out;
}
function scoreOf(quotas) {
  let sum = 0;
  QUOTA_KEYS.forEach(function (k) { sum += Math.min(1, quotas[k].done / quotas[k].target); });
  return Math.floor(sum / QUOTA_KEYS.length * 100);
}
function cleanBlock(b) {
  if (!isObj(b)) return null;
  const s = toMin(b.start_pkt); const e = toMin(b.end_pkt);
  if (!str(b.id) || s == null || e == null) return null;
  const lock = String(b.lock_mode || 'NONE').toUpperCase();
  const out = {
    id: str(b.id, 80), title: str(b.title, 80), anchor: str(b.anchor, 40), start_pkt: fromMin(s), end_pkt: fromMin(e),
    lock_mode: isMasjid(b) ? 'NONE' : (LOCK_MODES.indexOf(lock) >= 0 ? lock : 'NONE'),
    proof_required: str(b.proof_required, 80) || 'None', next_action: str(b.next_action, 240),
  };
  if (typeof b.quota_key === 'string' && b.quota_key) out.quota_key = str(b.quota_key, 40);
  return out;
}
function cleanRoadmap(list) { return sortBlocks((Array.isArray(list) ? list : []).map(cleanBlock).filter(Boolean)); }
function cleanAdjustment(a) {
  if (!isObj(a) || !str(a.id) || !str(a.text)) return null;
  const status = ['PENDING', 'ACCEPTED', 'REJECTED'].indexOf(a.status) >= 0 ? a.status : 'PENDING';
  return { id: str(a.id, 80), text: str(a.text, 240), status: status };
}
function cleanReport(r) {
  if (!isObj(r) || !str(r.id)) return null;
  return {
    id: str(r.id, 80), type: REPORT_TYPES.indexOf(r.type) >= 0 ? r.type : 'LIVE_RECALIBRATION', title: str(r.title, 80),
    created_pkt: str(r.created_pkt, 20), alignment_score: clamp(int(r.alignment_score, 0), 0, 100), summary: str(r.summary, 600),
    drift_breakdown: (Array.isArray(r.drift_breakdown) ? r.drift_breakdown : []).filter(isObj).slice(0, 6)
      .map(function (d) { return { app_name: str(d.app_name, 40), minutes: Math.max(0, int(d.minutes, 0)) }; }),
    framework_insight: str(r.framework_insight, 300), framework_source: str(r.framework_source, 120),
    adjustments: (Array.isArray(r.adjustments) ? r.adjustments : []).map(cleanAdjustment).filter(Boolean).slice(0, 3),
    full_url: str(r.full_url, 300),
  };
}
function newDashboard(date, profile, sheetUrl, opts) {
  opts = opts || {};
  return {
    date: date, day_type: dayType(date, profile), quotas: cleanQuotas(null, profile),
    roadmap: buildBlocks(date, profile, { overrides: opts.overrides, prayerStarts: opts.prayerStarts }),
    source_links: { notion_url: str(opts.notionUrl, 300), sheet_url: sheetUrl }, coach_reports: [],
  };
}
// Today's stored dashboard from the os_daily_state rows, or null when there is no usable row.
function loadState(list, date) {
  const row = (list || []).filter(function (r) { return str(r.date_pkt) === date; })[0];
  const d = row ? safeParse(row.dashboard_json, null) : null;
  return (isObj(d) && Array.isArray(d.roadmap) && isObj(d.quotas)) ? d : null;
}
function overridesOf(settings) {
  const o = safeParse(settings.active_rule_overrides_json, []);
  return Array.isArray(o) ? o.filter(isObj) : [];
}
// Newest first, one entry per id, at most 6 kept.
function addReport(dash, report) {
  const rest = (Array.isArray(dash.coach_reports) ? dash.coach_reports : []).filter(function (r) { return isObj(r) && r.id !== report.id; });
  dash.coach_reports = [report].concat(rest).slice(0, 6);
}
// The exact DashboardDto: stored state plus the parts that depend on the clock.
function toDashboardDto(dash, now, profile, sheetUrl) {
  const quotas = cleanQuotas(dash.quotas, profile);
  const roadmap = cleanRoadmap(dash.roadmap);
  const links = isObj(dash.source_links) ? dash.source_links : {};
  return {
    date: now.date, day_type: str(dash.day_type) || dayType(now.date, profile), alignment_score: scoreOf(quotas),
    power_state: powerState(now.date, now.minutes, profile), quotas: quotas,
    active_block: activeAt(roadmap, now.minutes) || nextAfter(roadmap, now.minutes) || null,
    roadmap: roadmap, source_links: { notion_url: str(links.notion_url, 300), sheet_url: sheetUrl || str(links.sheet_url, 300) },
    coach_reports: (Array.isArray(dash.coach_reports) ? dash.coach_reports : []).map(cleanReport).filter(Boolean).slice(0, 6),
  };
}
// One os_daily_state row. Old coach cards are dropped first if the cell would get too long.
function stateRow(dash, sheetUrl, now) {
  dash.date = dash.date || now.date;
  let text = JSON.stringify(dash);
  while (text.length > MAX_CELL && Array.isArray(dash.coach_reports) && dash.coach_reports.length > 1) {
    dash.coach_reports = dash.coach_reports.slice(0, dash.coach_reports.length - 1);
    text = JSON.stringify(dash);
  }
  if (text.length > MAX_CELL) { dash.coach_reports = []; delete dash.proof_log; text = JSON.stringify(dash); }
  return { date_pkt: dash.date, dashboard_json: text, sheet_url: sheetUrl, updated_at: now.stamp };
}
// Everything a webhook flow needs: guard output, settings, profile, PKT clock and today's state.
function loadContext(guardName, settingsName, stateName) {
  const g = $(guardName).first().json;
  const settings = settingsFrom(rows(settingsName));
  const profile = profileOf(settings);
  const now = pktParts();
  const failed = stateName ? readFailed(stateName, 'date_pkt') : false;
  let dash = stateName ? loadState(rows(stateName), now.date) : null;
  const existed = Boolean(dash);
  if (!dash) dash = newDashboard(now.date, profile, g.sheet_url, { overrides: overridesOf(settings), notionUrl: settings.notion_url });
  dash.quotas = cleanQuotas(dash.quotas, profile);
  return { g: g, settings: settings, profile: profile, now: now, dash: dash, existed: existed, canWrite: !failed };
}
function playbookText(list) {
  const cards = (list || []).filter(function (c) { return str(c.card_id) && str(c.framework); })
    .sort(function (a, b) { return str(a.card_id) < str(b.card_id) ? -1 : 1; }).slice(0, 12);
  if (!cards.length) return '';
  return 'Playbook cards (use at most one, and name its source exactly):\n' + cards.map(function (c) {
    return '- ' + str(c.framework, 80) + ' | source: ' + str(c.source_book, 80) + ' | when: ' + str(c.trigger, 120) + ' | ask: ' + str(c.diagnostic_question, 140) + ' | do: ' + str(c.prescribed_action, 160);
  }).join('\n');
}
