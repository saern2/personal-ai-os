// @include core,ai
// OpenRouter: HTTP 200 from /api/v1/key means valid. Anthropic: only 401/403 mean a bad key
// (a 400/404 is a model-name problem, not a key problem). Server errors: not saved, try again.
const g = $('@@GUARD@@').first().json;
const d = $('@@DETECT@@').first().json;
const http = $input.first().json || {};
const code = Number(http.statusCode);
const body = httpBody(http);
let saved = false;
if (d.provider === 'openrouter') saved = code === 200 && !(isObj(body) && body.error);
if (d.provider === 'anthropic') saved = Number.isFinite(code) && code >= 200 && code < 500 && code !== 401 && code !== 403;
const key = String(g.body.claude_api_key || '').trim();
const masked = saved ? maskKey(key) : '';
const now = pktParts();
const pairs = saved ? [
  ['api_key', key], ['masked_key', masked], ['provider', d.provider],
  ['fast_model_id', d.fast], ['strategic_model_id', d.strategic],
] : [];
return [{ json: {
  response: { saved: saved, masked_key: masked },
  write: saved,
  rows: pairs.map(function (p) { return { key: p[0], value: p[1], updated_at: now.stamp }; }),
} }];
