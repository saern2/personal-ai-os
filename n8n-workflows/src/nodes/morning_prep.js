// @include core,schedule,dashboard,ai
// 04:15 PKT. Build today's plan in code (prayer times, accepted rule changes), then ask the strategic
// model for the Morning Plan card and sharper next actions.
const cfg = $('@@CONFIG@@').first().json;
const settings = settingsFrom(rows('@@SETTINGS@@'));
const profile = profileOf(settings);
const now = pktParts();
const canWrite = !readFailed('@@TODAY@@', 'date_pkt');
const overrides = overridesOf(settings);

const al = rows('@@ALADHAN@@')[0] || {};
const alBody = httpBody(al);
const timings = (isObj(alBody) && isObj(alBody.data) && isObj(alBody.data.timings)) ? alBody.data.timings : {};
const prayerStarts = {};
[['fajr', 'Fajr'], ['zuhr', 'Dhuhr'], ['asr', 'Asr'], ['maghrib', 'Maghrib'], ['isha', 'Isha']].forEach(function (p) {
  const m = toMin(timings[p[1]]);
  if (m != null) prayerStarts[p[0]] = fromMin(m);
});

const yesterday = loadState(rows('@@YESTERDAY@@'), cfg.yesterday_pkt);
let dash = loadState(rows('@@TODAY@@'), now.date);
if (!dash) dash = newDashboard(now.date, profile, cfg.sheet_url, { notionUrl: settings.notion_url });
dash.quotas = cleanQuotas(dash.quotas, profile);
dash.day_type = dayType(now.date, profile);
dash.prayer_starts = prayerStarts;
dash.roadmap = buildBlocks(now.date, profile, { overrides: overrides, prayerStarts: prayerStarts });
dash.source_links = { notion_url: str(settings.notion_url, 300), sheet_url: cfg.sheet_url };
// Carry recent coach cards forward so the Coach tab keeps last night's review.
const seen = {};
dash.coach_reports = (Array.isArray(dash.coach_reports) ? dash.coach_reports : [])
  .concat(yesterday && Array.isArray(yesterday.coach_reports) ? yesterday.coach_reports : [])
  .filter(function (r) { if (!isObj(r) || !r.id || seen[r.id]) return false; seen[r.id] = true; return true; }).slice(0, 6);

const LABELS = { snap_lenses: 'Snap lenses', email_outreach: 'emails', dm_outreach: 'DMs', branding_posts: 'posts' };
const yQuotas = yesterday ? cleanQuotas(yesterday.quotas, profile) : null;
const left = yQuotas ? remainingOf(yQuotas) : {};
const open = QUOTA_KEYS.filter(function (k) { return left[k] > 0; }).map(function (k) { return left[k] + ' ' + LABELS[k]; });
const fallback = {
  summary: (yQuotas ? (open.length ? 'Yesterday left ' + open.join(', ') + ' open. ' : 'Yesterday closed every goal. ') : '') +
    'Today: lenses before Fajr, emails on one tap, DMs after Isha. Protect the 05:00 sprint, it carries the day.',
  framework_insight: '', framework_source: '',
};
const rulesText = overrides.map(function (o) { return str(o.text, 200); }).filter(Boolean);
const user = JSON.stringify({
  date: now.date, day: now.dow, day_type: dash.day_type, prayer_start_times: prayerStarts,
  yesterday: yQuotas ? { goals: yQuotas, daily_score: scoreOf(yQuotas) } : null,
  accepted_rule_changes: rulesText,
  todays_blocks: dash.roadmap.filter(function (x) { return !isMasjid(x); }).map(function (x) { return { id: x.id, title: x.title, start_pkt: x.start_pkt, end_pkt: x.end_pkt, next_action: x.next_action }; }),
}) + '\n\nWrite this morning\'s plan card. Say the one thing that must not slip today and how yesterday\'s unfinished work fits in.' +
  ' Reply as JSON: {"summary":"two or three short sentences","framework_insight":"one sentence applying a playbook card, or empty","framework_source":"that card\'s source exactly, or empty",' +
  '"next_actions":{"block id":"one clear instruction for that block"}}. Only include blocks whose instruction you would improve.';
const ai = buildAiRequest(settings, 'strategic', { system: systemText(profile, playbookText(rows('@@PLAYBOOKS@@'))), user: user, maxTokens: 3000 });
return [{ json: { use_ai: !ai.skip, ai: ai, fallback: fallback, score: yQuotas ? scoreOf(yQuotas) : 0, dash: dash, can_write: canWrite, sheet_url: cfg.sheet_url } }];
