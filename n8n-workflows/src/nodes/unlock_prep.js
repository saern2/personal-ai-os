// @include core,schedule,dashboard,ai
// The 5 answers, the live block and open goals -> a request for the fast model, plus a rule-based verdict
// that is used whenever the model is unavailable or its reply is unusable.
const c = loadContext('@@GUARD@@', '@@SETTINGS@@', '@@STATE@@');
const b = c.g.body;
const answers = [0, 1, 2, 3, 4].map(function (i) { return str((Array.isArray(b.answers) ? b.answers : [])[i], 400); });
const appName = str(b.app_name, 60) || 'this app';
const roadmap = cleanRoadmap(c.dash.roadmap);
const block = cleanBlock(b.active_block) || activeAt(roadmap, c.now.minutes);
const fromPhone = isObj(b.remaining_quotas) ? b.remaining_quotas : {};
const remaining = c.existed ? remainingOf(c.dash.quotas) : {};
if (!c.existed) QUOTA_KEYS.forEach(function (k) { remaining[k] = Math.max(0, int(fromPhone[k], c.dash.quotas[k].target)); });

const VAGUE = ['check', 'quick', 'quickly', 'bored', 'scroll', 'browse', 'just looking', 'kill time', 'nothing'];
const task = answers[0].toLowerCase();
const vague = answers[0].length < 15 || VAGUE.some(function (w) { return new RegExp('\\b' + w + '\\b').test(task); });
const category = answers[1].slice(0, 1).toUpperCase();
const requested = [3, 5, 10].indexOf(int(parseInt(answers[3], 10), 3)) >= 0 ? int(parseInt(answers[3], 10), 3) : 3;
const honest = /^DEFEND/i.test(answers[4]);
const LABELS = { snap_lenses: 'Snap lenses', email_outreach: 'emails', dm_outreach: 'DMs', branding_posts: 'posts' };
let lag = null;
QUOTA_KEYS.forEach(function (k) { if (remaining[k] > 0 && (!lag || remaining[k] > remaining[lag])) lag = k; });
const blockTitle = block ? block.title : 'your current block';
const mustChallenge = category === 'C' || !honest || vague;
const fallback = mustChallenge ? {
  decision: 'CHALLENGE', approved_minutes: 0, rationalization_detected: true,
  coach_feedback: 'This reads like a craving, not a task. You are in "' + blockTitle + '"' + (lag ? ' with ' + remaining[lag] + ' ' + LABELS[lag] + ' still open' : '') + '. ' + appName + ' will still be there when the block ends.',
} : {
  decision: 'APPROVE', approved_minutes: requested, rationalization_detected: false,
  coach_feedback: 'Specific and defensible. Do exactly that one thing, hit your stop signal, come back.',
};

const user = JSON.stringify({
  app: appName, time_now_pkt: c.now.time,
  current_block: block ? { title: block.title, ends_pkt: block.end_pkt, minutes_left: Math.max(0, toMin(block.end_pkt) - c.now.minutes), next_action: block.next_action } : null,
  goals_still_open_today: remaining,
  answers: { one_specific_task: answers[0], category: answers[1], harm_if_i_wait: answers[2], time_box_and_stop_signal: answers[3], honesty_check: answers[4] },
}) + '\n\nThe user wants to open a blocked app during a focus block. Decide if this is a real need or a craving dressed up as a reason.' +
  ' Approve only when the task is specific, truly needs this app now, and either moves an open goal or waiting would cause real harm.' +
  ' Reply as JSON: {"decision":"APPROVE" or "CHALLENGE","approved_minutes":3, 5 or 10 (0 for CHALLENGE, never above the time box asked for),' +
  '"coach_feedback":"one or two short sentences spoken to the user, naming the block or the open goal","rationalization_detected":true or false}';
const ai = buildAiRequest(c.settings, 'fast', { system: systemText(c.profile), user: user, maxTokens: 1500 });
return [{ json: {
  use_ai: !ai.skip && !(category === 'C'), ai: ai,
  ctx: { app_name: appName, app_package: str(b.app_package, 120), answers: answers, requested: requested, must_challenge: mustChallenge && (category === 'C' || !honest), fallback: fallback },
} }];
