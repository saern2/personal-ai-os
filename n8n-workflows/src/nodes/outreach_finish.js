// @include core,schedule,dashboard
// Mark the email goal as launched only when the email workflow really accepted the request.
const prep = $('@@PREP@@').first().json;
const dash = prep.dash; const now = pktParts();
const http = $input.first().json || {};
const code = Number(http.statusCode);
const fired = prep.fire && Number.isFinite(code) && code >= 200 && code < 300;
const body = httpBody(http);
let tracking = prep.sheet_url;
if (prep.already && isObj(dash.outreach_run) && /^https:\/\//.test(String(dash.outreach_run.tracking_url || ''))) tracking = dash.outreach_run.tracking_url;
if (fired && isObj(body) && /^https:\/\/[^\s]+$/.test(String(body.tracking_url || ''))) tracking = str(body.tracking_url, 300);
if (fired) {
  dash.outreach_run = { run_id: prep.run_id, started_pkt: now.stamp, tracking_url: tracking };
  dash.quotas.email_outreach.done = Math.max(dash.quotas.email_outreach.done, dash.quotas.email_outreach.target);
}
const started = Boolean(fired || prep.already);
return [{ json: {
  response: { started: started, run_id: started ? prep.run_id : '', tracking_url: started ? tracking : prep.sheet_url },
  write: Boolean(fired && prep.can_write), row: stateRow(dash, prep.sheet_url, now),
} }];
