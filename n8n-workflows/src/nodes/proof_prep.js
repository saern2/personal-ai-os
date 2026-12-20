// @include core,schedule,dashboard,ai
// Proof of work (count, note, optional photo) -> a check by the fast model, with a rule-based fallback.
const c = loadContext('@@GUARD@@', '@@SETTINGS@@', '@@STATE@@');
const b = c.g.body;
const quotaKey = str(b.quota_key, 40);
const isQuota = QUOTA_KEYS.indexOf(quotaKey) >= 0;
const count = clamp(int(b.increment_by, 0), 0, 200);
const note = str(b.note, 500);
const image = cleanImage(b.image_base64_optional);
const block = cleanRoadmap(c.dash.roadmap).filter(function (x) { return x.id === str(b.block_id, 80); })[0] || null;
const fallbackOk = count > 0 || note.length >= 3 || Boolean(image);
const user = JSON.stringify({
  block: block ? { title: block.title, proof_needed: block.proof_required } : null, goal: quotaKey || 'general',
  claimed_count: count, note: note, photo_attached: Boolean(image),
  progress_before: isQuota ? c.dash.quotas[quotaKey] : null,
}) + '\n\nThe user is logging proof of finished work.' + (image ? ' A photo is attached: check that it plausibly shows this work.' : '') +
  ' Accept honest, plausible proof. Reject only when the claim is empty, clearly unrelated, or the photo contradicts it.' +
  ' Reply as JSON: {"verified":true or false,"counted":whole number from 0 to the claimed count,"coach_note":"one short sentence to the user"}';
const ai = buildAiRequest(c.settings, 'fast', { system: systemText(c.profile), user: user, image: image, maxTokens: 1500 });
return [{ json: {
  use_ai: !ai.skip && fallbackOk, ai: ai,
  ctx: { quota_key: quotaKey, is_quota: isQuota, count: count, note: note, has_image: Boolean(image), block: block, fallback_ok: fallbackOk, time_pkt: c.now.time },
  dash: c.dash, can_write: c.canWrite, sheet_url: c.g.sheet_url,
} }];
