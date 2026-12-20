// @include core,schedule,dashboard,ai
// Re-plan the rest of today in code first (always valid), then ask the strategic model to refine it.
const c = loadContext('@@GUARD@@', '@@SETTINGS@@', '@@STATE@@');
const b = c.g.body; const now = c.now; const date = now.date;
const REASONS = ['power_low', 'missed_block', 'uni_free_gap', 'manual'];
const reason = REASONS.indexOf(String(b.trigger_reason)) >= 0 ? String(b.trigger_reason) : 'manual';
const battery = int(b.battery_percent, -1);
const dayEnd = toMin((c.profile.user_profile || {}).sleep_target_pkt) || 1410;
let blocks = cleanRoadmap(c.dash.roadmap);
const remaining = remainingOf(c.dash.quotas);
const upcoming = function (x) { return toMin(x.end_pkt) > now.minutes; };
const FIXED = ['university', 'tuition', 'nap', 'evening-audit', 'morning-lock'];
const isFixed = function (x) { return isMasjid(x) || FIXED.indexOf(blockKey(x)) >= 0; };
let note = 'Plan refreshed for the rest of today.';

if (reason === 'power_low') {
  blocks.forEach(function (x) {
    if (!upcoming(x)) return;
    const k = blockKey(x);
    if (k === 'snap-create') {
      x.title = 'Phone only: DM follow-ups and lens captions';
      x.next_action = "Laptop is low. Write tomorrow's lens captions and send DM follow-ups from the phone.";
      x.proof_required = 'Count log of DMs sent'; x.quota_key = 'dm_outreach';
    } else if (k === 'mvp') {
      x.next_action = 'Laptop is low. Write the next MVP steps as a checklist on the phone, then build when power is back.';
    } else if (k === 'ai-course') {
      x.next_action = 'Laptop is low. Use downloaded lessons on the phone and take notes by hand.';
    }
  });
  note = 'Laptop is low, so the remaining laptop work moved to phone-only tasks.';
}
if (reason === 'uni_free_gap') {
  const end = Math.min(now.minutes + 60, dayEnd);
  if (end - now.minutes >= 15) {
    blocks = blocks.filter(function (x) { return blockKey(x) !== 'free-gap'; });
    blocks.push({ id: date + '-free-gap', title: 'Free hour: DM sprint', anchor: 'Campus', start_pkt: now.time, end_pkt: fromMin(end), lock_mode: 'HARD', proof_required: 'Count log of DMs sent', next_action: 'One hour, phone only: send 8 personalized DMs.', quota_key: 'dm_outreach' });
    note = 'Free hour added: a phone-only DM sprint starting now.';
  }
}
if (reason === 'missed_block') {
  let missed = null;
  blocks.forEach(function (x) {
    if (isMasjid(x) || !x.quota_key || toMin(x.end_pkt) > now.minutes) return;
    if (remaining[x.quota_key] > 0 && (!missed || toMin(x.end_pkt) > toMin(missed.end_pkt))) missed = x;
  });
  if (missed) {
    const busy = blocks.filter(function (x) { return upcoming(x) && (isFixed(x) || x.lock_mode === 'HARD'); })
      .map(function (x) { return { s: toMin(x.start_pkt), e: toMin(x.end_pkt) }; }).sort(function (p, q) { return p.s - q.s; });
    const starts = [now.minutes].concat(busy.map(function (w) { return w.e; }).filter(function (e) { return e > now.minutes; })).sort(function (p, q) { return p - q; });
    let slot = null;
    starts.forEach(function (s) {
      if (slot) return;
      if (busy.some(function (w) { return s >= w.s && s < w.e; })) return;
      const nextBusy = busy.filter(function (w) { return w.s > s; })[0];
      const free = Math.min(nextBusy ? nextBusy.s : dayEnd, dayEnd) - s;
      if (free >= 20) slot = { s: s, e: s + Math.min(30, free) };
    });
    if (slot) {
      blocks = blocks.filter(function (x) { return blockKey(x) !== 'catch-up'; });
      blocks.push({ id: date + '-catch-up', title: 'Catch up: ' + missed.title, anchor: missed.anchor, start_pkt: fromMin(slot.s), end_pkt: fromMin(slot.e), lock_mode: 'HARD', proof_required: missed.proof_required, next_action: 'Do the smallest useful part of what you missed: ' + missed.next_action, quota_key: missed.quota_key });
      note = 'Catch-up block added at ' + fromMin(slot.s) + ' for: ' + missed.title + '.';
    } else {
      note = 'No free slot is left today for "' + missed.title + '". It rolls into tomorrow morning.';
    }
  } else {
    note = 'Nothing with an open goal was missed. The plan stays as it is.';
  }
}
blocks = sortBlocks(blocks);

const movable = blocks.filter(function (x) { return upcoming(x) && !isFixed(x); });
const offLeft = offWindows(date, c.profile).filter(function (w) { return w.end > now.minutes; }).map(function (w) { return fromMin(Math.max(w.start, now.minutes)) + '-' + fromMin(w.end); });
const user = JSON.stringify({
  reason: reason, time_now_pkt: now.time, battery_percent: battery, day_ends_pkt: fromMin(dayEnd),
  power_off_windows_left_today: offLeft, goals_still_open_today: remaining,
  fixed_blocks: blocks.filter(function (x) { return upcoming(x) && isFixed(x); }).map(function (x) { return { title: x.title, start_pkt: x.start_pkt, end_pkt: x.end_pkt }; }),
  blocks_you_may_adjust: movable.map(function (x) { return { id: x.id, title: x.title, start_pkt: x.start_pkt, end_pkt: x.end_pkt, next_action: x.next_action, goal: x.quota_key || null }; }),
  draft_note: note,
}) + '\n\nRe-plan the rest of today. Laptop work belongs in power-on time or early battery time; phone-only work (DMs, captions, notes) fits power cuts and low battery.' +
  ' You may move or shorten only the listed adjustable blocks, never into a fixed block, never past the day end.' +
  ' Reply as JSON: {"summary":"two short sentences telling the user what changed and why","changes":[{"id":"block id from the list","start_pkt":"HH:mm","end_pkt":"HH:mm","next_action":"one clear instruction"}]}. Leave "changes" empty if the draft is already right.';
const ai = buildAiRequest(c.settings, 'strategic', { system: systemText(c.profile), user: user, maxTokens: 3000 });
return [{ json: {
  use_ai: !ai.skip, ai: ai,
  ctx: { reason: reason, note: note, day_end: dayEnd, movable_ids: movable.map(function (x) { return x.id; }),
    fixed: blocks.filter(isFixed).map(function (x) { return { s: toMin(x.start_pkt), e: toMin(x.end_pkt) }; }) },
  blocks: blocks, dash: c.dash, can_write: c.canWrite, sheet_url: c.g.sheet_url,
} }];
