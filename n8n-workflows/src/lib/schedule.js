// ---- schedule: the same daily plan the phone builds offline (port of ScheduleEngine.kt) ----
const DEFAULT_PROFILE = __PROFILE_JSON__;
const MASJID = 'masjid-';
const QUOTA_KEYS = ['snap_lenses', 'email_outreach', 'dm_outreach', 'branding_posts'];
const LOCK_MODES = ['HARD', 'SOFT', 'NONE'];
function profileOf(settings) {
  const p = safeParse(settings && settings.operating_profile_json, null);
  return (isObj(p) && isObj(p.daily_mandatory_quotas) && isObj(p.prayer_anchors)) ? p : DEFAULT_PROFILE;
}
function win(range) {
  if (typeof range !== 'string') return null;
  const p = range.split('-');
  if (p.length !== 2) return null;
  const s = toMin(p[0]); const e = toMin(p[1]);
  return (s == null || e == null || e <= s) ? null : { start: s, end: e };
}
function inDays(list, dow) { return Array.isArray(list) && list.indexOf(dow) >= 0; }
function dayFlags(date, profile) {
  const dow = dowOf(date);
  const fc = profile.fixed_commitments || {}; const wd = profile.weekend_deep_tracks || {};
  return {
    dow: dow,
    uni: inDays((fc.university || {}).days, dow),
    tuition: inDays((fc.tuition || {}).days, dow),
    mvp: inDays((wd.mvp_build || {}).days, dow),
    course: inDays((wd.agentic_ai_course || {}).days, dow),
  };
}
function dayType(date, profile) {
  const f = dayFlags(date, profile);
  return f.uni ? 'university_day' : f.mvp ? 'weekend_mvp_build' : f.course ? 'weekend_ai_course' : 'home_day';
}
function offWindows(date, profile) {
  const ls = profile.load_shedding_pkt || {};
  const conv = function (a) { return (Array.isArray(a) ? a : []).map(function (w) { return win(w.start + '-' + w.end); }).filter(Boolean); };
  const std = conv(ls.standard_off_windows); const fri = conv(ls.friday_evening_override_off);
  let out = std;
  if (dowOf(date) === 'Fri' && fri.length) {
    const eveningStart = Math.min.apply(null, fri.map(function (w) { return w.start; }));
    out = std.filter(function (w) { return w.start < eveningStart; }).concat(fri);
  }
  return out.slice().sort(function (a, b) { return a.start - b.start; });
}
function powerState(date, minutes, profile) {
  const today = offWindows(date, profile);
  const current = today.filter(function (w) { return minutes >= w.start && minutes < w.end; })[0];
  if (current) {
    const drain = toMin(((profile.load_shedding_pkt || {}).backup_hardware || {}).late_evening_drain_risk_after_pkt);
    const alert = (drain != null && minutes >= drain) ? 'Laptop battery drain risk — switch to phone-only tasks' : null;
    return { status: 'LOAD_SHEDDING', next_change_pkt: fromMin(current.end), alert: alert };
  }
  let next = today.filter(function (w) { return w.start > minutes; })[0];
  let left = next ? next.start - minutes : null;
  if (!next) {
    next = offWindows(addDays(date, 1), profile)[0];
    left = next ? next.start + 1440 - minutes : null;
  }
  const alert = (left != null && left <= 30) ? ('Blackout in ' + left + 'm — charge laptop, Wi-Fi & Pixel now') : null;
  return { status: 'POWER_ON', next_change_pkt: next ? fromMin(next.start) : '', alert: alert };
}
// Jamaat times stay the profile defaults. A later Aladhan start time pushes that Jamaat back.
function prayers(date, profile, prayerStarts) {
  const pa = profile.prayer_anchors || {}; const j = pa.jamaat_defaults_winter_pkt || {};
  const before = int(pa.silent_buffer_before_min, 10); const after = int(pa.silent_buffer_after_min, 15);
  const zuhr = dayFlags(date, profile).uni ? j.zuhr_uni_mon_thu : j.zuhr_home_fri_sun;
  const starts = isObj(prayerStarts) ? prayerStarts : {};
  return [['Fajr', j.fajr], ['Zuhr', zuhr], ['Asr', j.asr], ['Maghrib', j.maghrib], ['Isha', j.isha]].map(function (p) {
    let t = toMin(p[1]);
    if (t == null) return null;
    const s = toMin(starts[p[0].toLowerCase()]);
    if (s != null && s > t && s - t <= 120) t = Math.ceil((s + 10) / 5) * 5;
    return { name: p[0], jamaat: t, start: Math.max(0, t - before), end: Math.min(1439, t + after) };
  }).filter(Boolean);
}
function buildBlocks(date, profile, opts) {
  opts = opts || {};
  const q = profile.daily_mandatory_quotas || {};
  const snap = q.snap_lenses || {}; const email = q.email_outreach || {}; const dm = q.dm_outreach || {}; const brand = q.personal_branding || {};
  const up = profile.user_profile || {}; const fc = profile.fixed_commitments || {}; const wd = profile.weekend_deep_tracks || {};
  const f = dayFlags(date, profile);
  const out = [];
  function add(key, title, anchor, range, lock, proof, next, quota) {
    const w = win(range);
    if (!w) return;
    const b = { id: date + '-' + key, title: title, anchor: anchor, start_pkt: fromMin(w.start), end_pkt: fromMin(w.end), lock_mode: lock, proof_required: proof, next_action: next };
    if (quota) b.quota_key = quota;
    out.push(b);
  }
  const wake = up.wake_time_pkt || '04:30';
  const emailStart = String(email.trigger_window_pkt || '04:45-07:20').split('-')[0];
  const publishStart = String(snap.primary_publish_window_pkt || '05:00-06:25').split('-')[0];
  const snapTarget = int(snap.target, 20); const accounts = Math.max(1, int(snap.accounts, 2));
  add('morning-lock', 'Morning plan', 'Pre-Fajr', wake + '-' + emailStart, 'SOFT', 'None', "Read today's roadmap. Pick the one thing that must not slip.");
  add('email-launch', 'Launch ' + int(email.target, 60) + ' outreach emails', 'Pre-Fajr', emailStart + '-' + publishStart, 'SOFT', 'Server run check', 'Tap Start on the Emails card.', 'email_outreach');
  add('snap-publish', 'Publish ' + snapTarget + ' Snap Lenses', 'Pre-Fajr', snap.primary_publish_window_pkt, 'HARD', 'Count log of lenses published',
    'Publish ' + Math.floor(snapTarget / accounts) + ' lenses on each of ' + accounts + ' accounts for US evening traffic.', 'snap_lenses');
  if (f.uni) {
    add('university', 'University', 'Campus', (fc.university || {}).window_pkt, 'SOFT', 'None', 'Use free gaps for phone-only DMs. Tap Free Hour when one opens.');
    add('nap', 'Midday rest', 'After Zuhr', '13:50-15:00', 'NONE', 'None', 'Rest before the 3:00 PM bus. Phone face down.');
  } else {
    add('snap-overflow', 'Lens overflow publish', 'After Fajr', snap.holiday_overflow_pkt, 'HARD', 'Count log of lenses published', 'Finish any lenses left from the morning sprint.', 'snap_lenses');
    if (f.mvp) add('mvp', 'MVP Build deep work', 'Morning', (wd.mvp_build || {}).primary_window_pkt, 'HARD', 'Photo or commit note', 'Ship one visible slice of the MVP. Laptop on battery from 09:45.', 'mvp');
    if (f.course) add('ai-course', 'Agentic AI Course', 'Morning', (wd.agentic_ai_course || {}).primary_window_pkt, 'HARD', 'Photo of notes', 'Complete one module. Use downloaded lessons during the outage.', 'ai_course');
    const nap = int(up.midday_nap_minutes, 55);
    add('nap', 'Midday rest (' + nap + ' min)', 'After Zuhr', '14:20-' + fromMin(14 * 60 + 20 + nap), 'NONE', 'None', 'Phone face down. Alarm set.');
  }
  const jam = (profile.prayer_anchors || {}).jamaat_defaults_winter_pkt || {};
  if (f.tuition) add('tuition', 'Tuition', 'Asr to Maghrib', (fc.tuition || {}).window_pkt, 'SOFT', 'None', 'Teach. Maghrib break at ' + (jam.maghrib || '17:40') + '.');
  const platforms = Array.isArray(brand.platforms) ? brand.platforms : [];
  add('branding', 'Personal branding post', 'After Maghrib', brand.primary_window_pkt, 'HARD', 'Count log of platforms posted', "Post today's piece on " + platforms.join(', ') + '.', 'branding_posts');
  add('dm-sprint', 'Personalized DM sprint', 'After Isha', dm.primary_window_pkt, 'HARD', 'Count log of DMs sent', 'Send ' + int(dm.target_min, 15) + '-' + int(dm.target_max, 20) + ' personalized DMs from the phone.', 'dm_outreach');
  add('snap-create', "Create tomorrow's lenses", 'Night', snap.project_creation_window_pkt, 'HARD', 'Photo of project list', "Build tomorrow's " + snapTarget + ' lens projects on laptop battery.', 'snap_lenses');
  const createEnd = String(snap.project_creation_window_pkt || '21:55-23:15').split('-')[1];
  add('evening-audit', 'Evening Review', 'Night', createEnd + '-' + (up.sleep_target_pkt || '23:30'), 'SOFT', 'None', "Read tonight's review in Coach. Apply or skip tomorrow's changes.");

  applyOverrides(out, opts.overrides);

  // Masjid windows: silent buffer around each Jamaat. Never a strict block.
  prayers(date, profile, opts.prayerStarts).forEach(function (p) {
    out.push({ id: date + '-' + MASJID + p.name.toLowerCase(), title: p.name + ' Jamaat', anchor: p.name, start_pkt: fromMin(p.start), end_pkt: fromMin(p.end), lock_mode: 'NONE', proof_required: 'None', next_action: 'Masjid. Phone on silent until ' + fromMin(p.end) + '.' });
  });
  return sortBlocks(out);
}
function sortBlocks(list) {
  return list.map(function (b, i) { return [b, i]; }).sort(function (x, y) {
    const d = (toMin(x[0].start_pkt) || 0) - (toMin(y[0].start_pkt) || 0);
    return d !== 0 ? d : x[1] - y[1];
  }).map(function (x) { return x[0]; });
}
function blockKey(b) { return String(b.id || '').replace(/^\d{4}-\d{2}-\d{2}-/, ''); }
function isMasjid(b) { return String(b.id || '').indexOf(MASJID) >= 0; }
// Accepted rule changes with a structured rule: { block_key, start_pkt?, end_pkt?, lock_mode? }.
function applyOverrides(blocks, overrides) {
  (Array.isArray(overrides) ? overrides : []).forEach(function (o) {
    const r = o && o.rule;
    if (!isObj(r) || !r.block_key) return;
    blocks.forEach(function (b) {
      if (isMasjid(b) || blockKey(b) !== String(r.block_key)) return;
      const s = r.start_pkt != null ? toMin(r.start_pkt) : toMin(b.start_pkt);
      const e = r.end_pkt != null ? toMin(r.end_pkt) : toMin(b.end_pkt);
      if (s != null && e != null && e - s >= 10 && e - s <= 600) { b.start_pkt = fromMin(s); b.end_pkt = fromMin(e); }
      if (LOCK_MODES.indexOf(String(r.lock_mode).toUpperCase()) >= 0) b.lock_mode = String(r.lock_mode).toUpperCase();
    });
  });
}
function containing(b, minutes) { const s = toMin(b.start_pkt); const e = toMin(b.end_pkt); return s != null && e != null && minutes >= s && minutes < e; }
function activeAt(blocks, minutes) {
  const hit = (blocks || []).filter(function (b) { return containing(b, minutes); });
  const masjid = hit.filter(isMasjid)[0];
  if (masjid) return masjid;
  let best = null;
  hit.forEach(function (b) { if (!best || toMin(b.start_pkt) > toMin(best.start_pkt)) best = b; });
  return best;
}
function nextAfter(blocks, minutes) {
  let best = null;
  (blocks || []).forEach(function (b) {
    const s = toMin(b.start_pkt);
    if (isMasjid(b) || s == null || s <= minutes) return;
    if (!best || s < toMin(best.start_pkt)) best = b;
  });
  return best;
}
