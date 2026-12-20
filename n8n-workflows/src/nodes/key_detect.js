// @include core,ai
// Which provider does this key belong to, and how do we check it?
const g = $('@@GUARD@@').first().json;
const settings = settingsFrom(rows('@@SETTINGS@@'));
const key = String(g.body.claude_api_key || '').trim();
const provider = (key.length >= 20 && key.length <= 300 && !/\s/.test(key)) ? providerOf(key) : '';
const fast = str(g.body.fast_model_id, 120);
const strategic = str(g.body.strategic_model_id, 120);
let req = null;
if (provider === 'openrouter') {
  req = { url: 'https://openrouter.ai/api/v1/key', headers: { Authorization: 'Bearer ' + key } };
}
if (provider === 'anthropic') {
  const model = modelFor(Object.assign({}, settings, { fast_model_id: fast }), 'anthropic', 'fast');
  req = {
    url: 'https://api.anthropic.com/v1/messages',
    headers: { 'x-api-key': key, 'anthropic-version': '2023-06-01', 'Content-Type': 'application/json' },
    body: { model: model, max_tokens: 16, messages: [{ role: 'user', content: 'Reply with the word ok.' }] },
  };
}
return [{ json: { provider: provider, is_openrouter: provider === 'openrouter', is_anthropic: provider === 'anthropic', req: req, fast: fast, strategic: strategic } }];
