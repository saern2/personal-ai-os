// @include core,schedule,dashboard
// Fire the existing email workflow once per day. A blank URL or a second tap never crashes or re-sends.
const c = loadContext('@@GUARD@@', '@@SETTINGS@@', '@@STATE@@');
const url = String(c.settings.outreach_webhook_url || '').trim();
const already = isObj(c.dash.outreach_run) && str(c.dash.outreach_run.run_id);
const validUrl = /^https?:\/\/[^\s]+$/i.test(url);
const runId = already ? c.dash.outreach_run.run_id : 'run-' + c.now.date + '-' + hashId(c.now.stamp + Date.now()).slice(0, 8);
return [{ json: {
  fire: validUrl && !already && c.canWrite, already: Boolean(already), has_url: validUrl, url: validUrl ? url : '',
  payload: { source: 'personal-ai-os', run_id: runId, date_pkt: c.now.date, target: c.dash.quotas.email_outreach.target },
  run_id: runId, dash: c.dash, can_write: c.canWrite, sheet_url: c.g.sheet_url,
} }];
