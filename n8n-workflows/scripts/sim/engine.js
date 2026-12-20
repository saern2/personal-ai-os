'use strict';
/**
 * A small stand-in for the n8n runtime, enough to execute these workflows end to end:
 * Code nodes run for real; Google Sheets, HTTP and the clock are faked by the scenario ("world").
 * It follows the same rules that matter here: a node with no input items does not run,
 * IF routes true/false, executeOnce uses the first item, alwaysOutputData emits one empty item.
 */
function evalExpr(value, ctx) {
  if (typeof value !== 'string' || value[0] !== '=') return value;
  const src = value.slice(1);
  const run = (code) => new Function('$json', '$', 'return (' + code + ');')(ctx.$json, ctx.$);
  const whole = /^\s*\{\{([\s\S]*)\}\}\s*$/.exec(src);
  if (whole && src.indexOf('{{') === src.lastIndexOf('{{')) return run(whole[1]);
  return src.replace(/\{\{([\s\S]*?)\}\}/g, (_, code) => String(run(code)));
}

function runWorkflow(wf, triggerName, triggerJson, world) {
  const byName = {};
  wf.nodes.forEach((n) => { byName[n.name] = n; });
  const ran = {};
  const trace = [];
  const result = { response: null, writes: [], http: [], trace: trace };
  const $ = (name) => {
    if (!byName[name]) throw new Error('unknown node referenced: ' + name);
    if (!ran[name]) throw new Error('node has not run yet: ' + name);
    return { first: () => ran[name][0], all: () => ran[name], item: ran[name][0] };
  };
  const realNow = Date.now;
  Date.now = () => world.nowMs;

  function execute(node, items) {
    const p = node.parameters || {};
    const first = (items[0] && items[0].json) || {};
    const ctxOf = (json) => ({ $json: json, $: $ });
    switch (node.type) {
      case 'n8n-nodes-base.webhook':
      case 'n8n-nodes-base.scheduleTrigger':
      case 'n8n-nodes-base.manualTrigger':
        return [items];
      case 'n8n-nodes-base.code': {
        const $input = { first: () => items[0], all: () => items, item: items[0] };
        const env = new Proxy(world.env || {}, { get: (t, k) => { if (world.blockEnv) throw new Error('env blocked'); return t[k]; } });
        const out = new Function('$input', '$', '$env', '$json', p.jsCode)($input, $, env, first);
        if (!Array.isArray(out) || out.some((i) => !i || typeof i.json !== 'object')) throw new Error(node.name + ': Code must return [{json}]');
        return [JSON.parse(JSON.stringify(out))];
      }
      case 'n8n-nodes-base.if': {
        const yes = []; const no = [];
        items.forEach((it) => {
          const cond = p.conditions.conditions[0];
          const v = evalExpr(cond.leftValue, ctxOf(it.json));
          if (typeof v !== 'boolean') throw new Error(node.name + ': IF value is not a boolean (' + typeof v + ')');
          (v === true ? yes : no).push(it);
        });
        return [yes, no];
      }
      case 'n8n-nodes-base.googleSheets': {
        const tab = p.sheetName.value;
        if (!world.sheets[tab]) world.sheets[tab] = [];
        if (p.operation === 'read') {
          if (world.failReads && world.failReads.indexOf(tab) >= 0) return [[{ json: { error: 'The caller does not have permission' } }]];
          let list = world.sheets[tab];
          ((p.filtersUI || {}).values || []).forEach((f) => {
            const want = String(evalExpr(f.lookupValue, ctxOf(first)));
            list = list.filter((r) => String(r[f.lookupColumn]) === want);
          });
          return [list.map((r) => ({ json: JSON.parse(JSON.stringify(r)) }))];
        }
        if (p.operation === 'appendOrUpdate') {
          if (world.failWrites && world.failWrites.indexOf(tab) >= 0) return [[{ json: { error: 'write failed' } }]];
          const key = p.columns.matchingColumns[0];
          const out = items.map((it) => {
            const row = {};
            Object.keys(p.columns.value).forEach((c) => {
              const v = evalExpr(p.columns.value[c], ctxOf(it.json));
              if (v === undefined) throw new Error(node.name + ': column ' + c + ' is undefined');
              row[c] = (v === null) ? '' : String(v);
              if (row[c].length > 50000) throw new Error(node.name + ': cell over 50,000 characters in ' + c);
            });
            const at = world.sheets[tab].findIndex((r) => String(r[key]) === row[key]);
            if (at >= 0) world.sheets[tab][at] = row; else world.sheets[tab].push(row);
            result.writes.push({ tab: tab, row: row, updated: at >= 0 });
            return { json: row };
          });
          return [out];
        }
        throw new Error(node.name + ': unsupported sheets operation ' + p.operation);
      }
      case 'n8n-nodes-base.httpRequest': {
        const ctx = ctxOf(first);
        const req = { node: node.name, method: p.method, url: String(evalExpr(p.url, ctx)) };
        if (p.sendHeaders) req.headers = JSON.parse(evalExpr(p.jsonHeaders, ctx));
        if (p.sendBody) req.body = JSON.parse(evalExpr(p.jsonBody, ctx));
        if (p.sendQuery) { req.query = {}; p.queryParameters.parameters.forEach((q) => { req.query[q.name] = evalExpr(q.value, ctx); }); }
        if (!/^https?:\/\//.test(req.url)) throw new Error(node.name + ': bad url ' + req.url);
        result.http.push(req);
        const res = world.http ? world.http(req) : null;
        return [[{ json: res || { error: { message: 'getaddrinfo ENOTFOUND' } } }]];
      }
      case 'n8n-nodes-base.respondToWebhook': {
        if (result.response) throw new Error('responded twice');
        const body = evalExpr(p.responseBody, ctxOf(first));
        result.response = { status: p.options.responseCode, body: typeof body === 'string' ? JSON.parse(body) : body };
        return [items];
      }
      default:
        throw new Error('node type not supported by the simulator: ' + node.type);
    }
  }

  function visit(name, items) {
    const node = byName[name];
    let input = items;
    if (!input.length) return; // n8n does not run a node that receives no items
    if (node.executeOnce) input = [input[0]];
    let outputs = execute(node, input);
    if (node.alwaysOutputData && outputs[0].length === 0) outputs = [[{ json: {} }]];
    if (ran[name]) throw new Error('node ran twice: ' + name);
    ran[name] = outputs[0];
    trace.push(name);
    const links = ((wf.connections[name] || {}).main) || [];
    outputs.forEach((out, index) => {
      (links[index] || []).forEach((l) => visit(l.node, out));
    });
  }

  try {
    visit(triggerName, [{ json: triggerJson || {} }]);
  } finally {
    Date.now = realNow;
  }
  return result;
}

module.exports = { runWorkflow: runWorkflow };
