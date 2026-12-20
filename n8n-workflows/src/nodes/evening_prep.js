// @include core,schedule,dashboard,ai
// 23:15 PKT. Add up today's numbers in code, then ask the strategic model for a calm, blunt 3-line review
// and one or two changes for tomorrow.
const cfg = $('@@CONFIG@@').first().json;
const settings = settingsFrom(rows('@@SETTINGS@@'));
const profile = profileOf(settings);
const now = pktParts();
const canWrite = !readFailed('@@TODAY@@', 'date_pkt');
let dash = loadState(rows('@@TODAY@@'), now.date);
if (!dash) dash = newDashboard(now.date, profile, cfg.sheet_url, { overrides: overridesOf(settings), notionUrl: settings.notion_url });
dash.quotas = cleanQuotas(dash.quotas, profile);
const q = dash.quotas;

const perApp = {}; let distraction = 0; let phoneUnlocks = 0;
rows('@@TELEMETRY@@').filter(function (r) { return str(r.date_pkt) === now.date; }).forEach(function (r) {
  phoneUnlocks += Math.max(0, int(r.unlock_count, 0));
  const apps = safeParse(r.usage_json, []);
  (Array.isArray(apps) ? apps : []).forEach(function (a) {
    if (!isObj(a) || !a.distraction) return;
    const name = str(a.app_name, 40) || str(a.app_package, 40);
    perApp[name] = (perApp[name] || 0) + Math.max(0, int(a.minutes, 0));
  });
});
const drift = Object.keys(perApp).map(function (n) { return { app_name: n, minutes: perApp[n] }; })
  .filter(function (d) { return d.minutes > 0; }).sort(function (a, b) { return b.minutes - a.minutes; });
drift.forEach(function (d) { distraction += d.minutes; });

const logs = rows('@@LOGS@@').filter(function (r) { return str(r.date_pkt) === now.date && str(r.app_name + r.app_package); });
const approved = logs.filter(function (r) { return str(r.decision).toUpperCase() === 'APPROVE'; }).length;
const score = clamp(scoreOf(q) - Math.min(25, Math.round(distraction / 5)), 0, 100);

const line1 = 'Snap ' + q.snap_lenses.done + '/' + q.snap_lenses.target + ', Emails ' + q.email_outreach.done + '/' + q.email_outreach.target +
  ', DMs ' + q.dm_outreach.done + '/' + q.dm_outreach.target + ', Posts ' + q.branding_posts.done + '/' + q.branding_posts.target + '.';
const line2 = distraction > 0 ? distraction + ' minutes went to ' + drift.slice(0, 2).map(function (d) { return d.app_name; }).join(' and ') + '.' : 'No time was lost to blocked apps today.';
const line3 = logs.length ? 'You asked to open a blocked app ' + logs.length + ' time' + (logs.length === 1 ? '' : 's') + '; ' + approved + ' approved.' : 'You did not ask to open a blocked app once.';
const left = remainingOf(q);
let weakest = null;
QUOTA_KEYS.forEach(function (k) { if (left[k] > 0 && (!weakest || left[k] / q[k].target > left[weakest] / q[weakest].target)) weakest = k; });
const BLOCK_FOR = { snap_lenses: ['snap-publish', 'the morning lens sprint'], email_outreach: ['email-launch', 'the email launch'], dm_outreach: ['dm-sprint', 'the DM sprint'], branding_posts: ['branding', 'the branding post'] };
const fallbackAdj = [];
if (weakest) fallbackAdj.push({ text: 'Tomorrow, start ' + BLOCK_FOR[weakest][1] + ' on time and log proof before anything else.' });
if (distraction > 20) fallbackAdj.push({ text: 'Keep the Focus Shield strict during the branding post tomorrow.', rule: { block_key: 'branding', lock_mode: 'HARD' } });
if (!fallbackAdj.length) fallbackAdj.push({ text: 'Keep tomorrow exactly like today. It worked.' });

const user = JSON.stringify({
  date: now.date, day: now.dow, goals: q, daily_score: score,
  minutes_in_blocked_apps: distraction, blocked_app_breakdown: drift.slice(0, 5), phone_unlocks: phoneUnlocks,
  requests_to_open_blocked_apps: logs.slice(0, 12).map(function (r) { return { at: str(r.timestamp_pkt, 20), app: str(r.app_name, 40), decision: str(r.decision, 20), answers: safeParse(r.answers_json, []) }; }),
  proof_log: Array.isArray(dash.proof_log) ? dash.proof_log.slice(0, 10) : [],
  block_keys_you_may_change: ['snap-publish', 'email-launch', 'branding', 'dm-sprint', 'snap-create', 'snap-overflow', 'mvp', 'ai-course'],
}) + '\n\nWrite tonight\'s review. Exactly 3 short lines: (1) what got done, with the numbers, (2) where the time leaked, (3) the honest reason and what matters tomorrow.' +
  ' Then 1 or 2 small rule changes for tomorrow. A change may carry a rule that moves a block or makes it strict or relaxed.' +
  ' Reply as JSON: {"lines":["...","...","..."],"framework_insight":"one sentence applying a playbook card, or empty","framework_source":"that card\'s source exactly, or empty",' +
  '"adjustments":[{"text":"one sentence the user can accept or dismiss","rule":{"block_key":"one of the listed keys","start_pkt":"HH:mm","end_pkt":"HH:mm","lock_mode":"HARD, SOFT or NONE"}}]}. "rule" and each field in it are optional.';
const ai = buildAiRequest(settings, 'strategic', { system: systemText(profile, playbookText(rows('@@PLAYBOOKS@@'))), user: user, maxTokens: 3000 });
return [{ json: {
  use_ai: !ai.skip, ai: ai, fallback: { lines: [line1, line2, line3], adjustments: fallbackAdj },
  score: score, drift: drift.slice(0, 5), dash: dash, can_write: canWrite, sheet_url: cfg.sheet_url,
} }];
