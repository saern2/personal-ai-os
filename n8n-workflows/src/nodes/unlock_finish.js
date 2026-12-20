// @include core,ai
// Model verdict if it is complete and valid, else the rule-based one. Always the exact DTO.
const prep = $('@@PREP@@').first().json;
const ctx = prep.ctx;
const got = aiJson($input.first().json);
let out = ctx.fallback; let source = 'server_rules';
if (got && (got.decision === 'APPROVE' || got.decision === 'CHALLENGE') && str(got.coach_feedback)) {
  const approve = got.decision === 'APPROVE' && !ctx.must_challenge;
  out = {
    decision: approve ? 'APPROVE' : 'CHALLENGE',
    approved_minutes: approve ? Math.min(ctx.requested, clamp(int(got.approved_minutes, ctx.requested), 3, 10)) : 0,
    coach_feedback: str(got.coach_feedback, 400),
    rationalization_detected: approve ? Boolean(got.rationalization_detected) : true,
  };
  source = 'server_ai';
}
const now = pktParts();
return [{ json: {
  response: out,
  row: {
    id: hashId([now.stamp, ctx.app_package, ctx.answers.join('|')].join('#')), date_pkt: now.date, timestamp_pkt: now.stamp,
    app_package: ctx.app_package, app_name: ctx.app_name, answers_json: JSON.stringify(ctx.answers), decision: out.decision,
    rationalization_detected: String(out.rationalization_detected), source: source,
  },
} }];
