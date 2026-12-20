// @include core,schedule,dashboard,ai
// Count verified proof into today's goal right away so the dashboard stays in sync.
const prep = $('@@PREP@@').first().json;
const ctx = prep.ctx; const dash = prep.dash; const now = pktParts();
const got = aiJson($input.first().json);
let verified = ctx.fallback_ok; let counted = ctx.count; let noteOut = '';
if (got && typeof got.verified === 'boolean') {
  verified = got.verified && ctx.fallback_ok;
  counted = clamp(int(got.counted, ctx.count), 0, ctx.count);
  noteOut = str(got.coach_note, 240);
}
if (!prep.can_write) verified = false; // today's row could not be read: count nothing, promise nothing
if (!verified) counted = 0;
let updated = null; let closed = false;
if (ctx.is_quota && prep.can_write) {
  const q = dash.quotas[ctx.quota_key];
  q.done = Math.min(q.done + counted, q.target * 2);
  updated = { done: q.done, target: q.target };
  closed = q.done >= q.target;
}
if (!noteOut) {
  noteOut = !verified ? 'That did not look like finished work. Add a count, a short note or a clear photo.'
    : closed ? 'Goal closed for today. Next block.' : 'Logged. Keep it moving.';
}
if (!prep.can_write) noteOut = 'Could not reach your Google Sheet, so nothing was counted. Try again in a minute.';
const log = Array.isArray(dash.proof_log) ? dash.proof_log : [];
log.unshift({ at: now.time, block_id: ctx.block ? ctx.block.id : '', goal: ctx.quota_key, counted: counted, verified: verified, photo: ctx.has_image, note: str(ctx.note, 120) });
dash.proof_log = log.slice(0, 20);
const response = { verified: verified, coach_note: noteOut, unlock_granted: Boolean(verified && (ctx.is_quota ? closed : true)), record_url: prep.sheet_url };
if (updated) response.updated_quota = updated;
return [{ json: { response: response, write: prep.can_write && verified, row: stateRow(dash, prep.sheet_url, now) } }];
