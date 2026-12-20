// @include core,schedule,dashboard
// Hourly phone usage -> one os_telemetry row, queued unlock logs -> os_unlock_logs rows, plus a drift check.
const g = $('@@GUARD@@').first().json;
const settings = settingsFrom(rows('@@SETTINGS@@'));
const profile = profileOf(settings);
const now = pktParts();
const b = g.body;
const DEFAULT_DISTRACTIONS = ['com.instagram.android', 'com.google.android.youtube', 'com.zhiliaoapp.musically', 'com.facebook.katana', 'com.twitter.android', 'com.reddit.frontpage', 'com.netflix.mediaclient'];
let blocked = Array.isArray(b.blocked_packages) ? b.blocked_packages : [];
if (!blocked.length) blocked = safeParse(settings.distraction_packages_json, DEFAULT_DISTRACTIONS);
if (!Array.isArray(blocked)) blocked = DEFAULT_DISTRACTIONS;
const blockedSet = {};
blocked.forEach(function (p) { blockedSet[str(p)] = true; });

const apps = (Array.isArray(b.apps) ? b.apps : []).filter(isObj).map(function (a) {
  const pkg = str(a.app_package, 120);
  return { app_package: pkg, app_name: str(a.app_name, 60) || pkg, minutes: Math.round(Math.max(0, Number(a.foreground_seconds) || 0) / 60), launches: Math.max(0, int(a.launch_count, 0)), distraction: Boolean(blockedSet[pkg]) };
}).filter(function (a) { return a.app_package && (a.minutes > 0 || a.launches > 0); })
  .sort(function (x, y) { return y.minutes - x.minutes; }).slice(0, 40);
const drift = apps.filter(function (a) { return a.distraction; });
const distractionMinutes = drift.reduce(function (s, a) { return s + a.minutes; }, 0);
const windowEnd = str(b.window_end_pkt, 20); const windowStart = str(b.window_start_pkt, 20);
const date = isDate(windowEnd.slice(0, 10)) ? windowEnd.slice(0, 10) : now.date;

const response = { status: 'ok' };
const threshold = Math.max(1, int(settings.drift_threshold_minutes, 10));
if (drift.length && drift[0].minutes > threshold) {
  const active = activeAt(buildBlocks(now.date, profile, { overrides: overridesOf(settings) }), now.minutes);
  const back = (active && !isMasjid(active)) ? 'Close it and go back to: ' + active.title + '.' : 'Close it and pick your next block on the Today tab.';
  response.drift_alert = { message: drift[0].minutes + ' minutes went to ' + drift[0].app_name + ' in the last sync.', suggested_action: back };
}

const logs = (Array.isArray(b.unlock_logs) ? b.unlock_logs : []).filter(isObj).slice(0, 50).map(function (l) {
  const at = str(l.at_pkt, 20);
  const answers = (Array.isArray(l.answers) ? l.answers : []).slice(0, 5).map(function (x) { return str(x, 300); });
  const decision = str(l.decision, 20).toUpperCase();
  return {
    id: hashId([at, l.app_package, decision, answers.join('|')].join('#')), date_pkt: isDate(at.slice(0, 10)) ? at.slice(0, 10) : now.date,
    timestamp_pkt: at || now.stamp, app_package: str(l.app_package, 120), app_name: str(l.app_name, 60), answers_json: JSON.stringify(answers),
    decision: decision || 'UNKNOWN', rationalization_detected: decision === 'APPROVE' ? 'false' : 'true',
    source: 'phone_' + (str(l.mode, 20).toLowerCase() || 'offline'),
  };
});
return [{ json: {
  response: response,
  row: {
    id: hashId(windowStart + '#' + windowEnd + '#' + apps.length), date_pkt: date, synced_at: now.stamp, usage_json: JSON.stringify(apps),
    unlock_count: Math.max(0, int(b.unlock_count, 0)), distraction_minutes: distractionMinutes, battery_percent: int(b.battery_percent, -1),
  },
  rows: logs,
} }];
