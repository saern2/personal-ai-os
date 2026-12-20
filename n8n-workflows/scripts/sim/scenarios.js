'use strict';
/**
 * Runs every webhook and both daily runs through the simulator with faked Sheets / AI / clock,
 * including the unhappy paths (no key, AI down, OpenRouter error inside HTTP 200, fenced JSON, sheet errors).
 * Prints { results, failures } as JSON. validate_workflows.py checks each 200 body against Dtos.kt.
 */
const fs = require('fs');
const path = require('path');
const { runWorkflow } = require('./engine.js');

const ROOT = path.resolve(__dirname, '..', '..');
const load = (f) => JSON.parse(fs.readFileSync(path.join(ROOT, f), 'utf8'));
const WF = { daily: load('01_daily_engine_crons.json'), core: load('02_apk_core_api.json'), ai: load('03_apk_active_ai_api.json') };
const PROFILE = fs.readFileSync(path.join(ROOT, '..', 'context', 'operating_profile.json'), 'utf8');
const TOKEN = 'sim-token-0123456789abcdef';
const OR_KEY = 'sk-or-v1-' + 'a'.repeat(40) + 'wxyz';
const ANT_KEY = 'sk-ant-' + 'b'.repeat(40) + 'qrst';

const routes = {};
[WF.core, WF.ai].forEach((wf) => wf.nodes.filter((n) => n.type === 'n8n-nodes-base.webhook')
  .forEach((n) => { routes[n.parameters.httpMethod + ' webhook/' + n.parameters.path] = { wf: wf, node: n.name }; }));

const results = []; const failures = [];
const check = (cond, msg) => { if (!cond) failures.push(msg); };
const pkt = (stamp) => { const m = /(\d+)-(\d+)-(\d+) (\d+):(\d+)/.exec(stamp); return Date.UTC(+m[1], +m[2] - 1, +m[3], +m[4], +m[5]) - 5 * 3600000; };

function newWorld(stamp, opts) {
  opts = opts || {};
  const settings = [
    { key: 'operating_profile_json', value: PROFILE }, { key: 'api_key', value: opts.key || '' },
    { key: 'fast_model_id', value: opts.fast || '' }, { key: 'strategic_model_id', value: opts.strategic || '' },
    { key: 'drift_threshold_minutes', value: '10' }, { key: 'outreach_webhook_url', value: opts.outreach || '' },
    { key: 'active_rule_overrides_json', value: '[]' },
  ];
  return { nowMs: pkt(stamp), env: { OS_APP_TOKEN: TOKEN }, sheets: { os_settings: settings, os_daily_state: [], os_telemetry: [], os_unlock_logs: [], os_playbooks: [] }, http: opts.http || null };
}
function call(world, route, body, token) {
  const r = routes[route];
  if (!r) throw new Error('no webhook for ' + route);
  const headers = token === null ? {} : { authorization: 'Bearer ' + (token || TOKEN) };
  return runWorkflow(r.wf, r.node, { headers: headers, body: body || {}, query: {}, params: {} }, world);
}
function record(name, route, res) {
  if (!res.response) { failures.push(name + ': no response was sent'); return {}; }
  results.push({ name: name, endpoint: route, status: res.response.status, body: res.response.body });
  return res.response.body;
}
function scenario(name, fn) {
  try { fn(name); } catch (e) { failures.push(name + ': threw ' + (e && e.stack ? e.stack.split('\n').slice(0, 3).join(' | ') : e)); }
}
const orReply = (obj, fenced) => ({ statusCode: 200, body: { choices: [{ message: { role: 'assistant', content: fenced ? 'Here you go:\n```json\n' + JSON.stringify(obj, null, 1) + '\n```' : JSON.stringify(obj) } }] } });
const antReply = (obj) => ({ statusCode: 200, body: { type: 'message', stop_reason: 'end_turn', content: [{ type: 'thinking', thinking: '' }, { type: 'text', text: JSON.stringify(obj) }] } });
const stateOf = (world, date) => JSON.parse(world.sheets.os_daily_state.filter((r) => r.date_pkt === date)[0].dashboard_json);
const GOOD = ['Reply to the client DM about the invoice total', 'B: Genuine time-sensitive obligation', 'The client goes offline in ten minutes', '5 min; stop signal: reply sent', "DEFEND: I will defend this in tonight's 11:15 PM audit"];
const CRAVING = ['just a quick check of my feed', 'C: Impulse / dopamine craving', 'nothing really', '10 min; stop signal: none', 'AVOIDANCE: I admit this is avoidance'];
const unlockBody = (answers) => ({ app_package: 'com.instagram.android', app_name: 'Instagram', active_block: { id: '2026-12-21-dm-sprint', title: 'Personalized DM sprint', anchor: 'After Isha', start_pkt: '20:00', end_pkt: '21:30', lock_mode: 'HARD', proof_required: 'Count log of DMs sent', next_action: 'Send DMs', quota_key: 'dm_outreach' }, remaining_quotas: { snap_lenses: 0, email_outreach: 0, dm_outreach: 12, branding_posts: 1 }, answers: answers });

// ---------- 1. Auth on all 8 webhooks ----------
Object.keys(routes).forEach((route) => {
  scenario('auth ' + route, (name) => {
    [['no token', null], ['wrong token', 'wrong-token-0123456789abcdef'], ['placeholder', 'REPLACE_WITH_APP_BEARER_TOKEN']].forEach((t) => {
      const w = newWorld('2026-12-21 20:30');
      if (t[0] === 'placeholder') w.env = {};
      const res = call(w, route, {}, t[1]);
      record(name + ' / ' + t[0], route, res);
      check(res.response && res.response.status === 401 && res.response.body.error === 'unauthorized', name + ' / ' + t[0] + ': expected 401');
      check(res.writes.length === 0 && res.http.length === 0, name + ' / ' + t[0] + ': did work without a valid token');
    });
    const blocked = newWorld('2026-12-21 20:30'); blocked.blockEnv = true;
    check(call(blocked, route, {}).response.status === 401, name + ': env blocked and placeholder token must be 401');
  });
});
check(Object.keys(routes).length === 8, 'expected 8 webhooks, found ' + Object.keys(routes).length);

// ---------- 2. Dashboard ----------
scenario('dashboard', (name) => {
  const route = 'GET webhook/os/dashboard/today';
  const w = newWorld('2026-12-21 20:30');
  let res = call(w, route);
  let d = record(name + ' / first call builds and saves', route, res);
  check(res.writes.length === 1 && res.writes[0].tab === 'os_daily_state', name + ': first call should save one row');
  check(d.date === '2026-12-21' && d.day_type === 'university_day', name + ': wrong date/day_type');
  check(d.active_block && d.active_block.id === '2026-12-21-dm-sprint', name + ': active block at 20:30 should be the DM sprint');
  check(d.power_state.status === 'LOAD_SHEDDING' && d.power_state.next_change_pkt === '23:45', name + ': power state at 20:30');
  check(d.source_links.sheet_url.indexOf('docs.google.com/spreadsheets/d/') > 0, name + ': sheet_url');
  check(d.roadmap.filter((b) => b.id.indexOf('masjid-') >= 0).every((b) => b.lock_mode === 'NONE'), name + ': masjid windows must never lock');
  res = call(w, route);
  record(name + ' / second call reads', route, res);
  check(res.writes.length === 0, name + ': second call must not write');
  const broken = newWorld('2026-12-21 20:30'); broken.failReads = ['os_settings', 'os_daily_state'];
  res = call(broken, route);
  d = record(name + ' / sheet unreachable', route, res);
  check(res.response.status === 200 && d.roadmap.length > 5 && res.writes.length === 0, name + ': sheet down must still return a plan and not write');
  const fri = newWorld('2026-12-25 20:00');
  d = record(name + ' / friday', route, call(fri, route));
  check(d.day_type === 'weekend_mvp_build' && d.power_state.status === 'POWER_ON' && d.power_state.next_change_pkt === '21:45', name + ': Friday evening power exception');
});

// ---------- 3. API key ----------
scenario('api key', (name) => {
  const route = 'PUT webhook/os/settings/api-key';
  const run = (label, key, http, models) => {
    const w = newWorld('2026-12-21 10:00', { http: http });
    const res = call(w, route, Object.assign({ claude_api_key: key, fast_model_id: 'claude-haiku-5-5', strategic_model_id: 'claude-sonnet-5-5' }, models || {}));
    return { res: res, body: record(name + ' / ' + label, route, res), w: w };
  };
  let r = run('openrouter valid', OR_KEY, (q) => ({ statusCode: 200, body: { data: { label: 'x' } } }));
  check(r.body.saved === true && r.body.masked_key === 'sk-or-v1-…wxyz', name + ': openrouter valid');
  check(r.res.http.length === 1 && r.res.http[0].method === 'GET' && r.res.http[0].url === 'https://openrouter.ai/api/v1/key' && r.res.http[0].headers.Authorization === 'Bearer ' + OR_KEY, name + ': openrouter check request');
  check(r.res.writes.length === 5 && r.res.writes.every((x) => x.tab === 'os_settings'), name + ': 5 settings rows');
  check(r.w.sheets.os_settings.filter((x) => x.key === 'api_key')[0].value === OR_KEY && r.w.sheets.os_settings.filter((x) => x.key === 'api_key').length === 1, name + ': api_key row updated in place');
  check(r.w.sheets.os_settings.filter((x) => x.key === 'provider')[0].value === 'openrouter', name + ': provider row');
  r = run('openrouter rejected', OR_KEY, () => ({ statusCode: 401, body: { error: { message: 'No auth' } } }));
  check(r.body.saved === false && r.body.masked_key === '' && r.res.writes.length === 0, name + ': openrouter 401');
  r = run('anthropic valid', ANT_KEY, () => antReply({ ok: true }));
  check(r.body.saved === true && r.body.masked_key === 'sk-ant-…qrst', name + ': anthropic valid');
  const q = r.res.http[0];
  check(q.method === 'POST' && q.url === 'https://api.anthropic.com/v1/messages' && q.headers['x-api-key'] === ANT_KEY && q.headers['anthropic-version'] === '2023-06-01' && q.body.model === 'claude-haiku-5-5', name + ': anthropic check request');
  r = run('anthropic rejected', ANT_KEY, () => ({ statusCode: 401, body: { type: 'error', error: { type: 'authentication_error' } } }));
  check(r.body.saved === false && r.res.writes.length === 0, name + ': anthropic 401');
  r = run('anthropic unknown model still valid key', ANT_KEY, () => ({ statusCode: 404, body: { type: 'error' } }), { fast_model_id: 'anthropic/claude-haiku-5.5' });
  check(r.body.saved === true && r.res.http[0].body.model === 'claude-haiku-5-5', name + ': anthropic 404 keeps key, maps model id');
  r = run('network down', OR_KEY, null);
  check(r.body.saved === false && r.res.writes.length === 0, name + ': network down');
  r = run('not a key', 'hello world', () => { throw new Error('must not call out'); });
  check(r.body.saved === false && r.res.http.length === 0, name + ': garbage key');
});

// ---------- 4. Telemetry ----------
scenario('telemetry', (name) => {
  const route = 'POST webhook/os/telemetry/sync';
  const w = newWorld('2026-12-21 21:00');
  const log = { at_pkt: '2026-12-21 20:41', app_package: 'com.instagram.android', app_name: 'Instagram', block_id: 'b', answers: CRAVING, decision: 'FORCED', approved_minutes: 5, mode: 'offline' };
  const body = {
    window_start_pkt: '2026-12-21 20:00', window_end_pkt: '2026-12-21 21:00', battery_percent: 64, unlock_count: 9,
    apps: [{ app_package: 'com.instagram.android', app_name: 'Instagram', foreground_seconds: 1380, launch_count: 4 }, { app_package: 'com.snapchat.android', app_name: 'Snapchat', foreground_seconds: 900, launch_count: 2 }],
    blocked_packages: ['com.instagram.android'], unlock_logs: [log, log],
  };
  let res = call(w, route, body);
  const d = record(name + ' / drift', route, res);
  check(d.status === 'ok' && d.drift_alert && /23 minutes/.test(d.drift_alert.message) && /Personalized DM sprint/.test(d.drift_alert.suggested_action), name + ': drift alert text');
  check(w.sheets.os_telemetry.length === 1 && w.sheets.os_telemetry[0].distraction_minutes === '23' && w.sheets.os_telemetry[0].date_pkt === '2026-12-21', name + ': telemetry row');
  check(w.sheets.os_unlock_logs.length === 1 && w.sheets.os_unlock_logs[0].source === 'phone_offline', name + ': duplicate unlock logs must collapse to one row');
  res = call(w, route, body);
  record(name + ' / same batch again', route, res);
  check(w.sheets.os_telemetry.length === 1 && w.sheets.os_unlock_logs.length === 1, name + ': retry must not duplicate rows');
  const quiet = newWorld('2026-12-21 21:00');
  const q = record(name + ' / empty body', route, call(quiet, route, {}));
  check(q.status === 'ok' && q.drift_alert === undefined, name + ': empty body ok');
  const down = newWorld('2026-12-21 21:00'); down.failWrites = ['os_telemetry']; down.failReads = ['os_settings'];
  check(call(down, route, body).response.status === 200, name + ': sheet errors must still answer 200');
});

// ---------- 5. Unlock ----------
scenario('unlock', (name) => {
  const route = 'POST webhook/os/unlock/evaluate';
  const run = (label, answers, opts) => {
    const w = newWorld('2026-12-21 20:30', opts || {});
    const res = call(w, route, unlockBody(answers));
    return { res: res, body: record(name + ' / ' + label, route, res), w: w };
  };
  let r = run('no key, good answers', GOOD);
  check(r.body.decision === 'APPROVE' && r.body.approved_minutes === 5 && r.res.http.length === 0, name + ': rules approve');
  check(r.w.sheets.os_unlock_logs.length === 1 && r.w.sheets.os_unlock_logs[0].source === 'server_rules', name + ': log row');
  r = run('no key, craving', CRAVING);
  check(r.body.decision === 'CHALLENGE' && r.body.approved_minutes === 0 && r.body.rationalization_detected === true && /12 DMs/.test(r.body.coach_feedback), name + ': rules challenge');
  r = run('openrouter approve', GOOD, { key: OR_KEY, http: () => orReply({ decision: 'APPROVE', approved_minutes: 10, coach_feedback: 'Fair. Reply and come back.', rationalization_detected: false }) });
  let q = r.res.http[0];
  check(r.body.decision === 'APPROVE' && r.body.approved_minutes === 5, name + ': minutes capped at the time box asked for');
  check(q.url === 'https://openrouter.ai/api/v1/chat/completions' && q.headers['HTTP-Referer'] === 'https://personal-ai-os.local' && q.headers['X-Title'] === 'Personal AI OS', name + ': openrouter headers');
  check(q.body.model === 'anthropic/claude-haiku-5.5' && q.body.messages[0].content[0].cache_control.type === 'ephemeral', name + ': anthropic/* model gets cache_control');
  check(r.w.sheets.os_unlock_logs[0].source === 'server_ai', name + ': ai log source');
  r = run('openrouter other model', GOOD, { key: OR_KEY, fast: 'meta-llama/llama-3.3-70b-instruct', http: () => orReply({ decision: 'CHALLENGE', approved_minutes: 0, coach_feedback: 'Wait until 21:30.', rationalization_detected: true }) });
  check(typeof r.res.http[0].body.messages[0].content === 'string' && r.res.http[0].body.model === 'meta-llama/llama-3.3-70b-instruct', name + ': non-anthropic model has plain system text');
  check(r.body.decision === 'CHALLENGE', name + ': ai challenge');
  r = run('anthropic approve', GOOD, { key: ANT_KEY, fast: 'claude-haiku-5-5', http: () => antReply({ decision: 'APPROVE', approved_minutes: 3, coach_feedback: 'Go.', rationalization_detected: false }) });
  q = r.res.http[0];
  check(q.url === 'https://api.anthropic.com/v1/messages' && q.body.system[0].cache_control.type === 'ephemeral' && q.body.temperature === undefined && r.body.approved_minutes === 3, name + ': anthropic request');
  r = run('fenced json', GOOD, { key: OR_KEY, http: () => orReply({ decision: 'APPROVE', approved_minutes: 3, coach_feedback: 'Fine.', rationalization_detected: false }, true) });
  check(r.body.decision === 'APPROVE' && r.body.approved_minutes === 3 && r.body.coach_feedback === 'Fine.', name + ': fenced JSON must parse');
  r = run('openrouter error inside 200', GOOD, { key: OR_KEY, http: () => ({ statusCode: 200, body: { error: { code: 429, message: 'Rate limited' } } }) });
  check(r.body.decision === 'APPROVE' && r.w.sheets.os_unlock_logs[0].source === 'server_rules', name + ': error-in-200 falls back');
  r = run('ai 500', CRAVING.map((a, i) => (i === 1 ? 'A: Advances today\'s #1 quota' : a)), { key: OR_KEY, http: () => ({ statusCode: 500, data: 'upstream error' }) });
  check(r.body.decision === 'CHALLENGE', name + ': ai 500 falls back');
  r = run('ai garbage', GOOD, { key: ANT_KEY, http: () => ({ statusCode: 200, body: { type: 'message', content: [{ type: 'text', text: 'I think you should approve it!' }] } }) });
  check(r.body.decision === 'APPROVE' && r.w.sheets.os_unlock_logs[0].source === 'server_rules', name + ': garbage falls back');
  r = run('json sent as text', GOOD, { key: OR_KEY, http: () => ({ statusCode: 200, data: JSON.stringify(orReply({ decision: 'APPROVE', approved_minutes: 3, coach_feedback: 'Text body.', rationalization_detected: false }).body) }) });
  check(r.body.coach_feedback === 'Text body.', name + ': JSON delivered as text still parses');
  r = run('ai missing fields', GOOD, { key: OR_KEY, http: () => orReply({ decision: 'MAYBE' }) });
  check(r.body.decision === 'APPROVE' && typeof r.body.coach_feedback === 'string' && r.body.coach_feedback.length > 0, name + ': invalid fields fall back');
  r = run('network down', GOOD, { key: OR_KEY, http: null });
  check(r.body.decision === 'APPROVE', name + ': network down falls back');
  const dishonest = GOOD.slice(); dishonest[4] = 'AVOIDANCE: I admit this is avoidance';
  r = run('ai approves avoidance', dishonest, { key: OR_KEY, http: () => orReply({ decision: 'APPROVE', approved_minutes: 10, coach_feedback: 'Sure.', rationalization_detected: false }) });
  check(r.body.decision === 'CHALLENGE' && r.body.approved_minutes === 0, name + ': admitted avoidance is never approved');
  r = run('self-declared craving skips ai', CRAVING, { key: OR_KEY, http: () => { throw new Error('must not call'); } });
  check(r.body.decision === 'CHALLENGE' && r.res.http.length === 0, name + ': category C never calls the model');
  const w = newWorld('2026-12-21 20:30'); w.failReads = ['os_settings', 'os_daily_state']; w.failWrites = ['os_unlock_logs'];
  check(call(w, route, unlockBody(GOOD)).response.status === 200, name + ': sheet errors still answer');
  check(call(newWorld('2026-12-21 20:30'), route, {}).response.body.decision === 'CHALLENGE', name + ': empty body is a challenge');
});

// ---------- 6. Proof ----------
scenario('proof', (name) => {
  const route = 'POST webhook/os/proof/submit';
  const img = 'A'.repeat(4000);
  const w = newWorld('2026-12-21 20:40');
  let res = call(w, route, { block_id: '2026-12-21-dm-sprint', quota_key: 'dm_outreach', increment_by: 8, note: 'sent 8 DMs' });
  let d = record(name + ' / count, no key', route, res);
  check(d.verified === true && d.updated_quota.done === 8 && d.updated_quota.target === 20 && d.unlock_granted === false && /docs.google.com/.test(d.record_url), name + ': count logged');
  check(stateOf(w, '2026-12-21').quotas.dm_outreach.done === 8, name + ': state row updated');
  res = call(w, route, { block_id: '2026-12-21-dm-sprint', quota_key: 'dm_outreach', increment_by: 12, note: 'rest' });
  d = record(name + ' / closes goal', route, res);
  check(d.updated_quota.done === 20 && d.unlock_granted === true, name + ': closing the goal grants the pass');
  const dash = call(w, 'GET webhook/os/dashboard/today').response.body;
  check(dash.quotas.dm_outreach.done === 20 && dash.alignment_score === 25, name + ': dashboard in sync after proof');

  w.sheets.os_settings.filter((x) => x.key === 'api_key')[0].value = OR_KEY;
  w.http = () => orReply({ verified: true, counted: 3, coach_note: 'Three lenses counted.' });
  res = call(w, route, { block_id: '2026-12-21-snap-create', quota_key: 'snap_lenses', increment_by: 5, note: 'project list', image_base64_optional: img });
  d = record(name + ' / photo via openrouter', route, res);
  const parts = res.http[0].body.messages[1].content;
  check(Array.isArray(parts) && parts[1].type === 'image_url' && parts[1].image_url.url === 'data:image/jpeg;base64,' + img, name + ': openrouter image_url part');
  check(d.verified === true && d.updated_quota.done === 3 && d.coach_note === 'Three lenses counted.', name + ': ai-counted proof');
  check(w.sheets.os_daily_state[0].dashboard_json.indexOf(img.slice(0, 200)) < 0, name + ': photo must not be stored in the sheet');
  w.http = () => orReply({ verified: false, counted: 0, coach_note: 'That photo is not lens work.' });
  d = record(name + ' / rejected', route, call(w, route, { block_id: 'x', quota_key: 'snap_lenses', increment_by: 5, note: 'pic', image_base64_optional: img }));
  check(d.verified === false && d.updated_quota.done === 3 && d.unlock_granted === false, name + ': rejected proof must not count');
  w.http = () => ({ statusCode: 200, body: { error: { message: 'model overloaded' } } });
  d = record(name + ' / ai error falls back', route, call(w, route, { block_id: 'x', quota_key: 'branding_posts', increment_by: 1, note: 'LinkedIn done' }));
  check(d.verified === true && d.updated_quota.done === 1, name + ': fallback verifies');

  const a = newWorld('2026-12-25 09:00', { key: ANT_KEY, fast: 'claude-haiku-5-5', http: () => antReply({ verified: true, counted: 0, coach_note: 'Nice slice.' }) });
  res = call(a, route, { block_id: '2026-12-25-mvp', quota_key: 'mvp', increment_by: 0, note: 'shipped login screen', image_base64_optional: 'data:image/jpeg;base64,' + img });
  d = record(name + ' / mvp photo via anthropic', route, res);
  const block = res.http[0].body.messages[0].content[0];
  check(block.type === 'image' && block.source.type === 'base64' && block.source.media_type === 'image/jpeg' && block.source.data === img, name + ': anthropic image block');
  check(d.verified === true && d.updated_quota === undefined && d.unlock_granted === true, name + ': non-goal proof');
  d = record(name + ' / empty', route, call(newWorld('2026-12-21 20:40'), route, {}));
  check(d.verified === false, name + ': empty proof is not verified');
  const down = newWorld('2026-12-21 20:40'); down.failReads = ['os_daily_state'];
  res = call(down, route, { quota_key: 'dm_outreach', increment_by: 5, note: 'five' });
  d = record(name + ' / sheet unreachable', route, res);
  check(d.verified === false && d.updated_quota === undefined && d.unlock_granted === false && res.writes.length === 0, name + ': never write over (or report progress on) a row that could not be read');
});

// ---------- 7. Replan ----------
scenario('replan', (name) => {
  const route = 'POST webhook/os/replan/live';
  const run = (label, stamp, body, opts) => {
    const w = newWorld(stamp, opts || {});
    const res = call(w, route, body);
    return { res: res, body: record(name + ' / ' + label, route, res), w: w };
  };
  let r = run('power_low', '2026-12-21 21:40', { trigger_reason: 'power_low', current_time_pkt: '21:40', battery_percent: 14 });
  let b = r.body.roadmap.filter((x) => x.id === '2026-12-21-snap-create')[0];
  check(b && /^Phone only/.test(b.title) && b.quota_key === 'dm_outreach', name + ': power_low swaps laptop work to phone');
  check(stateOf(r.w, '2026-12-21').coach_reports[0].type === 'LIVE_RECALIBRATION', name + ': replan card saved');
  r = run('uni_free_gap', '2026-12-21 10:05', { trigger_reason: 'uni_free_gap', current_time_pkt: '10:05', battery_percent: 80 });
  check(r.body.active_block.id === '2026-12-21-free-gap' && r.body.active_block.end_pkt === '11:05', name + ': free hour block is active');
  r = run('missed_block', '2026-12-21 19:45', { trigger_reason: 'missed_block', current_time_pkt: '19:45', battery_percent: 50 });
  b = r.body.roadmap.filter((x) => x.id === '2026-12-21-catch-up')[0];
  check(b && b.start_pkt === '21:30' && b.end_pkt === '21:55' && /Personal branding post/.test(b.title), name + ': catch-up lands in the first free gap (got ' + JSON.stringify(b) + ')');
  r = run('manual + ai changes', '2026-12-21 18:40', { trigger_reason: 'manual', current_time_pkt: '18:40', battery_percent: 55 }, {
    key: OR_KEY, strategic: 'anthropic/claude-sonnet-5.5',
    http: (q) => orReply({ summary: 'DMs start a little later so the post gets finished first.', changes: [
      { id: '2026-12-21-dm-sprint', start_pkt: '20:10', end_pkt: '21:30', next_action: 'Send 15 DMs, shortest list first.' },
      { id: '2026-12-21-snap-create', start_pkt: '19:20', end_pkt: '19:50' },
      { id: '2026-12-21-masjid-isha', start_pkt: '22:00', end_pkt: '22:30' },
      { id: '2026-12-21-branding', start_pkt: '25:00', end_pkt: 'soon' },
    ] }, true),
  });
  check(r.res.http[0].body.model === 'anthropic/claude-sonnet-5.5', name + ': strategic model used');
  const by = {}; r.body.roadmap.forEach((x) => { by[x.id] = x; });
  check(by['2026-12-21-dm-sprint'].start_pkt === '20:10' && by['2026-12-21-dm-sprint'].next_action === 'Send 15 DMs, shortest list first.', name + ': valid change applied');
  check(by['2026-12-21-snap-create'].start_pkt === '21:55', name + ': a move into the Isha prayer window is refused');
  check(by['2026-12-21-masjid-isha'].start_pkt === '19:20' && by['2026-12-21-branding'].start_pkt === '18:35', name + ': fixed and invalid changes ignored');
  check(/DMs start a little later/.test(stateOf(r.w, '2026-12-21').coach_reports[0].summary), name + ': ai summary saved');
  r = run('ai down', '2026-12-21 18:40', { trigger_reason: 'nonsense', current_time_pkt: 'x', battery_percent: 'low' }, { key: ANT_KEY, http: () => ({ statusCode: 529, body: { type: 'error', error: { type: 'overloaded_error' } } }) });
  check(r.body.roadmap.length > 8 && r.body.source_links.sheet_url.length > 10, name + ': ai down still returns the plan');
});

// ---------- 8. Outreach ----------
scenario('outreach', (name) => {
  const route = 'POST webhook/os/trigger/outreach';
  let w = newWorld('2026-12-21 04:50');
  let res = call(w, route);
  let d = record(name + ' / url blank', route, res);
  check(d.started === false && d.run_id === '' && res.http.length === 0 && res.writes.length === 0, name + ': blank url is a clean no');
  w = newWorld('2026-12-21 04:50', { outreach: 'https://n8n.example.com/webhook/morning-emails', http: () => ({ statusCode: 200, body: { ok: true } }) });
  res = call(w, route);
  d = record(name + ' / started', route, res);
  check(d.started === true && /^run-2026-12-21-/.test(d.run_id) && res.http[0].body.run_id === d.run_id && res.http[0].method === 'POST', name + ': started');
  check(stateOf(w, '2026-12-21').quotas.email_outreach.done === 60, name + ': email goal marked launched');
  const again = call(w, route);
  const d2 = record(name + ' / second tap', route, again);
  check(d2.started === true && d2.run_id === d.run_id && again.http.length === 0, name + ': second tap must not send the emails again');
  w = newWorld('2026-12-21 04:50', { outreach: 'https://n8n.example.com/webhook/morning-emails', http: () => ({ statusCode: 500, body: 'boom' }) });
  res = call(w, route);
  d = record(name + ' / email workflow failed', route, res);
  check(d.started === false && res.writes.length === 0, name + ': failure is reported, nothing marked');
});

// ---------- 9. Daily runs + coach decision, end to end ----------
scenario('daily engine', (name) => {
  const dashRoute = 'GET webhook/os/dashboard/today';
  const w = newWorld('2026-12-21 04:15', { key: OR_KEY, strategic: 'anthropic/claude-sonnet-5.5' });
  w.sheets.os_playbooks.push({ card_id: 'c1', trigger: 'evening scrolling', framework: 'Implementation intentions', source_book: 'Sample Book', diagnostic_question: 'What is the cue?', prescribed_action: 'Write an if-then plan.' });
  w.sheets.os_daily_state.push({ date_pkt: '2026-12-20', dashboard_json: JSON.stringify({ date: '2026-12-20', day_type: 'weekend_ai_course', quotas: { snap_lenses: { done: 14, target: 20 }, email_outreach: { done: 60, target: 60 }, dm_outreach: { done: 20, target: 20 }, branding_posts: { done: 4, target: 4 } }, roadmap: [], source_links: {}, coach_reports: [{ id: 'review-2026-12-20', type: 'EVENING_AUDIT', title: 'Evening Review', created_pkt: '2026-12-20 23:15', alignment_score: 80, summary: 'Old review.', adjustments: [] }] }) });
  w.http = (q) => {
    if (q.url.indexOf('api.aladhan.com') > 0) return { statusCode: 200, body: { code: 200, data: { timings: { Fajr: '05:41', Dhuhr: '12:26', Asr: '15:58', Maghrib: '17:47 (PKT)', Isha: '19:10' } } } };
    return orReply({ summary: 'Six lenses rolled over from yesterday. Publish all 26 before Fajr.', framework_insight: 'If it is 05:00, then the first lens goes live.', framework_source: 'Sample Book', next_actions: { '2026-12-21-snap-publish': 'Publish 26 lenses: the 6 left over first.', '2026-12-21-masjid-fajr': 'ignore me' } });
  };
  let res = runWorkflow(WF.daily, 'Every day 04:15 PKT', {}, w);
  check(res.trace.indexOf('Save Today (Morning)') > 0, name + ': morning row saved');
  const al = res.http.filter((q) => q.node === 'Aladhan Prayer Times')[0];
  check(al.url === 'https://api.aladhan.com/v1/timingsByCity/21-12-2026' && al.query.city === 'Hyderabad' && al.query.method === '1' && al.query.school === '1', name + ': aladhan request ' + JSON.stringify(al));
  const sys = res.http.filter((q) => q.node === 'AI Call Morning')[0].body.messages[0].content[0];
  check(sys.cache_control.type === 'ephemeral' && sys.text.indexOf('Implementation intentions') > 0 && sys.text.indexOf('"timezone":"Asia/Karachi"') > 0, name + ': cached system block holds profile + playbook');
  let st = stateOf(w, '2026-12-21');
  check(st.coach_reports[0].type === 'MORNING_STRATEGY' && st.coach_reports[1].id === 'review-2026-12-20', name + ': morning card first, last review carried over');
  check(st.roadmap.filter((x) => x.id === '2026-12-21-snap-publish')[0].next_action === 'Publish 26 lenses: the 6 left over first.', name + ': next action refined');
  check(st.roadmap.filter((x) => x.id === '2026-12-21-masjid-maghrib')[0].start_pkt === '17:50', name + ': later Maghrib start pushes the Jamaat window (got ' + st.roadmap.filter((x) => x.id === '2026-12-21-masjid-maghrib')[0].start_pkt + ')');
  check(st.roadmap.filter((x) => x.id === '2026-12-21-masjid-fajr')[0].next_action.indexOf('ignore') < 0, name + ': prayer blocks are not editable');
  w.nowMs = pkt('2026-12-21 05:10');
  let d = record(name + ' / dashboard after morning run', dashRoute, call(w, dashRoute));
  check(d.coach_reports.length === 2 && d.coach_reports[0].framework_source === 'Sample Book' && d.active_block.id === '2026-12-21-snap-publish', name + ': dashboard shows the morning card');

  // the day happens
  w.http = null; w.sheets.os_settings.filter((x) => x.key === 'api_key')[0].value = '';
  call(w, 'POST webhook/os/proof/submit', { quota_key: 'snap_lenses', increment_by: 20, note: 'all 20 live' });
  w.nowMs = pkt('2026-12-21 19:00');
  call(w, 'POST webhook/os/telemetry/sync', { window_start_pkt: '2026-12-21 18:00', window_end_pkt: '2026-12-21 19:00', battery_percent: 70, unlock_count: 12, blocked_packages: ['com.instagram.android', 'com.google.android.youtube'], apps: [{ app_package: 'com.instagram.android', app_name: 'Instagram', foreground_seconds: 1620, launch_count: 5 }, { app_package: 'com.google.android.youtube', app_name: 'YouTube', foreground_seconds: 840, launch_count: 1 }] });
  w.nowMs = pkt('2026-12-21 20:30');
  call(w, 'POST webhook/os/unlock/evaluate', unlockBody(CRAVING));

  // 23:15 evening review, model replies with fenced JSON
  w.nowMs = pkt('2026-12-21 23:15');
  w.sheets.os_settings.filter((x) => x.key === 'api_key')[0].value = ANT_KEY;
  w.sheets.os_settings.filter((x) => x.key === 'strategic_model_id')[0].value = 'claude-sonnet-5-5';
  w.http = () => ({ statusCode: 200, body: { type: 'message', stop_reason: 'end_turn', content: [{ type: 'text', text: '```json\n' + JSON.stringify({ lines: ['Lenses 20/20. Emails, DMs and posts did not start.', '41 minutes went to Instagram and YouTube after tuition.', 'The post slot is where the day leaks. Guard it tomorrow.'], framework_insight: 'When tuition ends, open the draft first.', framework_source: 'Sample Book', adjustments: [{ text: 'Start the branding post at 18:45 and keep it strict.', rule: { block_key: 'branding', start_pkt: '18:45', end_pkt: '19:20', lock_mode: 'HARD' } }, { text: 'Charge the phone at 15:45.' }, { text: 'third is dropped' }] }) + '\n```' }] } });
  res = runWorkflow(WF.daily, 'Every day 23:15 PKT', {}, w);
  check(res.http[0].url === 'https://api.anthropic.com/v1/messages' && res.http[0].body.model === 'claude-sonnet-5-5', name + ': evening uses the strategic model on Anthropic');
  const sent = JSON.parse(res.http[0].body.messages[0].content.split('\n\n')[0]);
  check(sent.minutes_in_blocked_apps === 41 && sent.goals.snap_lenses.done === 20 && sent.requests_to_open_blocked_apps.length === 1, name + ': evening numbers computed in code: ' + JSON.stringify(sent).slice(0, 200));
  st = stateOf(w, '2026-12-21');
  const review = st.coach_reports[0];
  check(review.type === 'EVENING_AUDIT' && review.adjustments.length === 2 && review.drift_breakdown[0].app_name === 'Instagram' && review.drift_breakdown[0].minutes === 27, name + ': evening card');
  check(review.alignment_score === 17, name + ': daily score 25 minus 8 for 41 lost minutes, got ' + review.alignment_score);
  d = record(name + ' / dashboard after evening run', dashRoute, call(w, dashRoute));
  check(d.coach_reports[0].id === 'review-2026-12-21' && d.coach_reports[0].adjustments[0].status === 'PENDING' && d.coach_reports[0].adjustments[0].rule === undefined, name + ': dashboard card is the strict DTO');

  // accept the first change, dismiss the second
  const coach = 'POST webhook/os/coach/decision';
  let c = record(name + ' / accept', coach, call(w, coach, { report_id: 'review-2026-12-21', adjustment_id: 'adj-2026-12-21-1', action: 'ACCEPT' }));
  check(c.status === 'ok' && /tomorrow/.test(c.message), name + ': accept');
  c = record(name + ' / dismiss', coach, call(w, coach, { report_id: 'review-2026-12-21', adjustment_id: 'adj-2026-12-21-2', action: 'REJECT' }));
  c = record(name + ' / unknown', coach, call(w, coach, { report_id: 'nope', adjustment_id: 'nope', action: 'ACCEPT' }));
  check(c.status === 'not_found', name + ': unknown suggestion');
  const saved = JSON.parse(w.sheets.os_settings.filter((x) => x.key === 'active_rule_overrides_json')[0].value);
  check(saved.length === 1 && saved[0].rule.start_pkt === '18:45', name + ': accepted rule stored once');
  st = stateOf(w, '2026-12-21');
  check(st.coach_reports[0].adjustments[0].status === 'ACCEPTED' && st.coach_reports[0].adjustments[1].status === 'REJECTED', name + ': statuses saved');

  // next morning, everything external is down: plan still built, accepted rule applied
  w.nowMs = pkt('2026-12-22 04:15'); w.http = null;
  res = runWorkflow(WF.daily, 'Run Morning Plan now', {}, w);
  st = stateOf(w, '2026-12-22');
  check(st.roadmap.filter((x) => x.id === '2026-12-22-branding')[0].start_pkt === '18:45', name + ': accepted rule moved tomorrow\'s block');
  check(st.quotas.snap_lenses.done === 0 && /left 60 emails, 20 DMs, 4 posts open/.test(st.coach_reports[0].summary), name + ': fallback morning card: ' + st.coach_reports[0].summary);
  d = record(name + ' / next day dashboard', dashRoute, call(w, dashRoute));
  check(d.coach_reports.length === 4 && d.date === '2026-12-22', name + ': next day dashboard');

  // evening run with no data at all and no key
  const empty = newWorld('2026-12-23 23:15');
  runWorkflow(WF.daily, 'Run Evening Review now', {}, empty);
  st = stateOf(empty, '2026-12-23');
  check(st.coach_reports[0].type === 'EVENING_AUDIT' && st.coach_reports[0].adjustments.length >= 1 && /Snap 0\/20, Emails 0\/60, DMs 0\/20, Posts 0\/4\./.test(st.coach_reports[0].summary), name + ': evening fallback card');
  record(name + ' / dashboard after fallback evening', dashRoute, call(empty, dashRoute));
  const down = newWorld('2026-12-23 23:15'); down.failReads = ['os_daily_state'];
  check(runWorkflow(WF.daily, 'Run Evening Review now', {}, down).writes.length === 0, name + ': evening run must not write when today could not be read');
});

// ---------- 10. Long day: the state cell stays under the Sheets limit ----------
scenario('cell limit', (name) => {
  const w = newWorld('2026-12-21 08:00', { key: OR_KEY, http: () => orReply({ summary: 'x'.repeat(5000), changes: [] }) });
  for (let i = 0; i < 40; i++) {
    w.nowMs = pkt('2026-12-21 08:00') + i * 20 * 60000;
    call(w, 'POST webhook/os/replan/live', { trigger_reason: 'manual', current_time_pkt: '', battery_percent: 50 });
    call(w, 'POST webhook/os/proof/submit', { quota_key: 'dm_outreach', increment_by: 1, note: 'n'.repeat(500) });
  }
  const cell = w.sheets.os_daily_state[0].dashboard_json;
  check(cell.length < 50000 && JSON.parse(cell).coach_reports.length <= 6, name + ': cell is ' + cell.length + ' chars');
});

process.stdout.write(JSON.stringify({ results: results, failures: failures }, null, 1) + '\n');
