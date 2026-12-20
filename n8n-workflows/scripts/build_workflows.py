#!/usr/bin/env python3
"""Builds the three importable n8n workflows and init_google_sheet.gs.

Sources: ../src/lib/*.js (shared code), ../src/nodes/*.js (one file per Code node),
../../context/operating_profile.json and init_google_sheet.template.gs.

    python3 build_workflows.py            # rebuild the committed files (placeholders kept)
    python3 build_workflows.py --check    # fail if the committed files are out of date
    python3 build_workflows.py --out DIR --sheet-id ID --token TOKEN [--credential-id ID]
                                          # write ready-to-import copies with your values filled in

Only legacy-safe nodes are used (see ALLOWED). Do not commit files that contain real values.
"""
import argparse
import json
import re
import sys
import uuid
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "src"
PROFILE_PATH = ROOT.parent / "context" / "operating_profile.json"

SHEET_ID = "REPLACE_WITH_GOOGLE_SHEET_ID"
SHEET_CRED = "REPLACE_WITH_GOOGLE_SHEETS_CREDENTIAL"
APP_TOKEN = "REPLACE_WITH_APP_BEARER_TOKEN"

# Node types and the only typeVersion allowed for each (old n8n 1.x compatible).
ALLOWED = {
    "n8n-nodes-base.webhook": 2,
    "n8n-nodes-base.respondToWebhook": 1.1,
    "n8n-nodes-base.httpRequest": 4.2,
    "n8n-nodes-base.code": 2,
    "n8n-nodes-base.scheduleTrigger": 1.2,
    "n8n-nodes-base.manualTrigger": 1,
    "n8n-nodes-base.if": 2,
    "n8n-nodes-base.googleSheets": 4.5,
}

TABS = {
    "os_settings": ["key", "value", "updated_at"],
    "os_daily_state": ["date_pkt", "dashboard_json", "sheet_url", "updated_at"],
    "os_telemetry": ["id", "date_pkt", "synced_at", "usage_json", "unlock_count", "distraction_minutes", "battery_percent"],
    "os_unlock_logs": ["id", "date_pkt", "timestamp_pkt", "app_package", "app_name", "answers_json", "decision",
                       "rationalization_detected", "source"],
    "os_playbooks": ["card_id", "trigger", "framework", "source_book", "diagnostic_question", "prescribed_action"],
}

NS = uuid.UUID("6f1c2a54-7d0e-4b5c-9a53-2f8f4f0f7a11")


def profile_json():
    return json.dumps(json.loads(PROFILE_PATH.read_text()), separators=(",", ":"), ensure_ascii=False)


def js(node_file, **names):
    """Code for one Code node: the libs named in its '// @include' line, then the node body."""
    body = (SRC / "nodes" / node_file).read_text()
    m = re.match(r"// @include ([\w,]+)\n", body)
    libs = m.group(1).split(",") if m else []
    if m:
        body = body[m.end():]
    parts = [(SRC / "lib" / f"{lib}.js").read_text().replace("__PROFILE_JSON__", profile_json()) for lib in libs]
    code = "\n".join(parts + [body]).strip() + "\n"
    for key, value in names.items():
        code = code.replace(f"@@{key}@@", value)
    left = re.findall(r"@@\w+@@", code)
    if left:
        raise SystemExit(f"{node_file}: unresolved placeholders {sorted(set(left))}")
    return code


class Workflow:
    def __init__(self, wf_id, name, timezone=None, keep_success_data=True):
        self.id, self.name = wf_id, name
        self.nodes, self.connections = [], {}
        self.settings = {"executionOrder": "v1"}
        if timezone:
            self.settings["timezone"] = timezone
        if not keep_success_data:
            # These runs carry the AI key in request headers: do not keep successful run data.
            self.settings["saveDataSuccessExecution"] = "none"
            self.settings["saveManualExecutions"] = False
        self.row = 0
        self.col = 0

    # ---- generic ----
    def _add(self, name, ntype, params, dy=0, **extra):
        if any(n["name"] == name for n in self.nodes):
            raise SystemExit(f"duplicate node name: {name}")
        node = {
            "parameters": params,
            "id": str(uuid.uuid5(NS, f"{self.id}/{name}")),
            "name": name,
            "type": ntype,
            "typeVersion": ALLOWED[ntype],
            "position": [self.col * 230, self.row * 420 + dy],
        }
        node.update(extra)
        self.nodes.append(node)
        self.col += 1
        return name

    def link(self, src, dst, output=0):
        outs = self.connections.setdefault(src, {"main": []})["main"]
        while len(outs) <= output:
            outs.append([])
        outs[output].append({"node": dst, "type": "main", "index": 0})

    def chain(self, *names):
        for a, b in zip(names, names[1:]):
            self.link(a, b)

    def new_row(self):
        self.row += 1
        self.col = 0

    # ---- node kinds ----
    def webhook(self, name, method, path):
        return self._add(name, "n8n-nodes-base.webhook",
                         {"httpMethod": method, "path": path, "responseMode": "responseNode", "options": {}},
                         webhookId=str(uuid.uuid5(NS, f"{self.id}/hook/{path}")))

    def schedule(self, name, cron):
        return self._add(name, "n8n-nodes-base.scheduleTrigger",
                         {"rule": {"interval": [{"field": "cronExpression", "expression": cron}]}})

    def manual(self, name):
        return self._add(name, "n8n-nodes-base.manualTrigger", {}, dy=180)

    def code(self, name, node_file, dy=0, **names):
        return self._add(name, "n8n-nodes-base.code", {"jsCode": js(node_file, **names)}, dy=dy)

    def if_true(self, name, expr):
        return self._add(name, "n8n-nodes-base.if", {
            "conditions": {
                "options": {"caseSensitive": True, "leftValue": "", "typeValidation": "strict"},
                "conditions": [{
                    "id": str(uuid.uuid5(NS, f"{self.id}/{name}/cond")),
                    "leftValue": "={{ " + expr + " }}",
                    "rightValue": "",
                    "operator": {"type": "boolean", "operation": "true", "singleValue": True},
                }],
                "combinator": "and",
            },
            "options": {},
        })

    def respond(self, name, source=None, status=200, dy=0):
        body = '{"error":"unauthorized"}' if source is None else "={{ JSON.stringify($('" + source + "').first().json.response) }}"
        return self._add(name, "n8n-nodes-base.respondToWebhook",
                         {"respondWith": "json", "responseBody": body, "options": {"responseCode": status}},
                         dy=dy, executeOnce=True)

    def _sheet(self, tab):
        return {
            "authentication": "oAuth2",
            "resource": "sheet",
            "documentId": {"__rl": True, "mode": "id", "value": SHEET_ID},
            "sheetName": {"__rl": True, "mode": "name", "value": tab},
        }

    def _sheet_extra(self):
        return {
            "credentials": {"googleSheetsOAuth2Api": {"id": SHEET_CRED, "name": SHEET_CRED}},
            "alwaysOutputData": True,
            "continueOnFail": True,
        }

    def read(self, name, tab, where=None):
        """Read a tab. `where` = (column, expression) keeps only matching rows."""
        params = self._sheet(tab)
        params["operation"] = "read"
        if where:
            params["filtersUI"] = {"values": [{"lookupColumn": where[0], "lookupValue": "={{ " + where[1] + " }}"}]}
        params["options"] = {}
        return self._add(name, "n8n-nodes-base.googleSheets", params, executeOnce=True, **self._sheet_extra())

    def upsert(self, name, tab, match, source="$json.row", dy=0):
        """Append a row, or update the row whose `match` column has the same value."""
        cols = TABS[tab]
        params = self._sheet(tab)
        params["operation"] = "appendOrUpdate"
        params["columns"] = {
            "mappingMode": "defineBelow",
            "value": {c: "={{ " + source + "." + c + " }}" for c in cols},
            "matchingColumns": [match],
            "schema": [{"id": c, "displayName": c, "required": False, "defaultMatch": False, "display": True,
                        "type": "string", "canBeUsedToMatch": True, "removed": False} for c in cols],
        }
        params["options"] = {"cellFormat": "RAW"}
        return self._add(name, "n8n-nodes-base.googleSheets", params, dy=dy, **self._sheet_extra())

    def http(self, name, method, source="$json.req", body=True, timeout=60000, dy=0):
        """HTTP call described by a previous Code node: { url, headers, body }. Never throws."""
        params = {
            "method": method,
            "url": "={{ " + source + ".url }}",
            "sendHeaders": True,
            "specifyHeaders": "json",
            "jsonHeaders": "={{ JSON.stringify(" + source + ".headers) }}",
        }
        if body:
            params.update({"sendBody": True, "specifyBody": "json", "jsonBody": "={{ JSON.stringify(" + source + ".body) }}"})
        params["options"] = {"timeout": timeout, "response": {"response": {"fullResponse": True, "neverError": True}}}
        return self._add(name, "n8n-nodes-base.httpRequest", params, dy=dy, executeOnce=True,
                         alwaysOutputData=True, continueOnFail=True)

    # ---- shared shapes ----
    def guarded(self, tag, method, path):
        """Webhook -> Guard -> IF authorized. Returns (guard, if) names; the 401 branch is wired."""
        hook = self.webhook(f"Webhook {tag}", method, path)
        guard = self.code(f"Guard {tag}", "guard.js")
        check = self.if_true(f"Authorized? {tag}", "$json.authorized")
        self.chain(hook, guard, check)
        deny = self.respond(f"Respond 401 {tag}", None, 401, dy=200)
        self.col -= 1
        self.link(check, deny, 1)
        return guard, check

    def ai_step(self, tag, prep, finish_file, **names):
        """IF use_ai -> AI call -> Finish, or straight to Finish with the rule-based result."""
        use = self.if_true(f"Use AI? {tag}", "$json.use_ai")
        call = self.http(f"AI Call {tag}", "POST", source="$json.ai", timeout=90000)
        finish = self.code(f"Finish {tag}", finish_file, PREP=prep, **names)
        self.chain(prep, use, call, finish)
        self.link(use, finish, 1)
        return finish

    def save_then(self, tag, source, tab, match, then):
        """IF write -> upsert -> then, else straight to `then`."""
        check = self.if_true(f"Save? {tag}", "$json.write")
        write = self.upsert(f"Save {tag}", tab, match, source="$('" + source + "').first().json.row")
        self.chain(source, check, write)
        self.link(check, then, 1)
        self.link(write, then)
        return write

    def to_json(self):
        return {
            "id": self.id, "name": self.name, "active": False, "nodes": self.nodes,
            "connections": self.connections, "settings": self.settings, "pinData": {}, "tags": [],
        }


def today(guard):
    return "$('" + guard + "').first().json.date_pkt"


def wf_daily_engine():
    w = Workflow("PaiOs01DailyRuns", "Personal AI OS - 01 Daily Engine (04:15 + 23:15 PKT)", timezone="Asia/Karachi")

    # Run A: 04:15 PKT morning plan
    t, m = w.schedule("Every day 04:15 PKT", "15 4 * * *"), w.manual("Run Morning Plan now")
    w.col = 1
    cfg = w.code("Config Morning", "config.js")
    w.link(t, cfg), w.link(m, cfg)
    settings = w.read("Read Settings (Morning)", "os_settings")
    yesterday = w.read("Read Yesterday (Morning)", "os_daily_state", ("date_pkt", "$('Config Morning').first().json.yesterday_pkt"))
    tod = w.read("Read Today (Morning)", "os_daily_state", ("date_pkt", "$('Config Morning').first().json.date_pkt"))
    play = w.read("Read Playbooks (Morning)", "os_playbooks")
    aladhan = w._add("Aladhan Prayer Times", "n8n-nodes-base.httpRequest", {
        "method": "GET",
        "url": "=https://api.aladhan.com/v1/timingsByCity/{{ $('Config Morning').first().json.date_dmy }}",
        "sendQuery": True,
        "queryParameters": {"parameters": [
            {"name": k, "value": "={{ $('Config Morning').first().json.aladhan." + k + " }}"}
            for k in ("city", "country", "method", "school")]},
        "options": {"timeout": 20000, "response": {"response": {"fullResponse": True, "neverError": True}}},
    }, executeOnce=True, alwaysOutputData=True, continueOnFail=True)
    prep = w.code("Prep Morning", "morning_prep.js", CONFIG=cfg, SETTINGS=settings, YESTERDAY=yesterday, TODAY=tod,
                  PLAYBOOKS=play, ALADHAN=aladhan)
    w.chain(cfg, settings, yesterday, tod, play, aladhan, prep)
    fin = w.ai_step("Morning", prep, "morning_finish.js")
    check = w.if_true("Save? Morning", "$json.write")
    save = w.upsert("Save Today (Morning)", "os_daily_state", "date_pkt")
    w.chain(fin, check, save)

    # Run B: 23:15 PKT evening review
    w.new_row()
    t, m = w.schedule("Every day 23:15 PKT", "15 23 * * *"), w.manual("Run Evening Review now")
    w.col = 1
    cfg = w.code("Config Evening", "config.js")
    w.link(t, cfg), w.link(m, cfg)
    day = "$('Config Evening').first().json.date_pkt"
    settings = w.read("Read Settings (Evening)", "os_settings")
    tod = w.read("Read Today (Evening)", "os_daily_state", ("date_pkt", day))
    tel = w.read("Read Telemetry (Evening)", "os_telemetry", ("date_pkt", day))
    logs = w.read("Read Unlock Logs (Evening)", "os_unlock_logs", ("date_pkt", day))
    play = w.read("Read Playbooks (Evening)", "os_playbooks")
    prep = w.code("Prep Evening", "evening_prep.js", CONFIG=cfg, SETTINGS=settings, TODAY=tod, TELEMETRY=tel, LOGS=logs,
                  PLAYBOOKS=play)
    w.chain(cfg, settings, tod, tel, logs, play, prep)
    fin = w.ai_step("Evening", prep, "evening_finish.js")
    check = w.if_true("Save? Evening", "$json.write")
    save = w.upsert("Save Today (Evening)", "os_daily_state", "date_pkt")
    w.chain(fin, check, save)
    return w


def wf_core_api():
    w = Workflow("PaiOs02CoreApi00", "Personal AI OS - 02 APK Core API", keep_success_data=False)

    # GET dashboard/today
    guard, ok = w.guarded("Dashboard", "GET", "os/dashboard/today")
    settings = w.read("Read Settings (Dashboard)", "os_settings")
    state = w.read("Read Today (Dashboard)", "os_daily_state", ("date_pkt", today(guard)))
    build = w.code("Build Dashboard", "dashboard_build.js", GUARD=guard, SETTINGS=settings, STATE=state)
    w.chain(ok, settings, state, build)
    w.col += 2
    out = w.respond("Respond Dashboard", build)
    w.col -= 3
    w.save_then("Dashboard", build, "os_daily_state", "date_pkt", out)

    # PUT settings/api-key
    w.new_row()
    guard, ok = w.guarded("API Key", "PUT", "os/settings/api-key")
    settings = w.read("Read Settings (API Key)", "os_settings")
    detect = w.code("Detect Provider", "key_detect.js", GUARD=guard, SETTINGS=settings)
    is_or = w.if_true("OpenRouter key?", "$json.is_openrouter")
    check_or = w.http("Check OpenRouter Key", "GET", body=False, timeout=20000)
    w.col -= 1
    is_ant = w.if_true("Anthropic key?", "$json.is_anthropic")
    w.nodes[-1]["position"][1] += 200
    check_ant = w.http("Check Anthropic Key", "POST", timeout=30000, dy=200)
    finish = w.code("Finish API Key", "key_finish.js", GUARD=guard, DETECT=detect)
    w.chain(ok, settings, detect, is_or, check_or, finish)
    w.link(is_or, is_ant, 1)
    w.link(is_ant, check_ant, 0), w.link(is_ant, finish, 1), w.link(check_ant, finish)
    saved = w.if_true("Save? API Key", "$json.write")
    explode = w.code("Settings Rows", "explode_rows.js", SOURCE=finish, FIELD="rows")
    write = w.upsert("Save Settings (API Key)", "os_settings", "key")
    out = w.respond("Respond API Key", finish)
    w.chain(finish, saved, explode, write, out)
    w.link(saved, out, 1)

    # POST telemetry/sync
    w.new_row()
    guard, ok = w.guarded("Telemetry", "POST", "os/telemetry/sync")
    settings = w.read("Read Settings (Telemetry)", "os_settings")
    build = w.code("Build Telemetry", "telemetry_build.js", GUARD=guard, SETTINGS=settings)
    write = w.upsert("Save Telemetry", "os_telemetry", "id")
    out = w.respond("Respond Telemetry", build)
    explode = w.code("Unlock Log Rows", "explode_rows.js", SOURCE=build, FIELD="rows")
    logs = w.upsert("Save Unlock Logs (Telemetry)", "os_unlock_logs", "id")
    w.chain(ok, settings, build, write, out, explode, logs)

    # POST coach/decision
    w.new_row()
    guard, ok = w.guarded("Coach", "POST", "os/coach/decision")
    settings = w.read("Read Settings (Coach)", "os_settings")
    state = w.read("Read Today (Coach)", "os_daily_state", ("date_pkt", today(guard)))
    apply = w.code("Apply Decision", "coach_apply.js", GUARD=guard, SETTINGS=settings, STATE=state)
    w.chain(ok, settings, state, apply)
    check = w.if_true("Save? Coach", "$json.write")
    save = w.upsert("Save Today (Coach)", "os_daily_state", "date_pkt")
    rules = w.upsert("Save Rule Changes", "os_settings", "key", source="$('Apply Decision').first().json.setting")
    out = w.respond("Respond Coach", apply)
    w.chain(apply, check, save, rules, out)
    w.link(check, out, 1)
    return w


def wf_active_ai_api():
    w = Workflow("PaiOs03ActiveAi0", "Personal AI OS - 03 APK Active AI API", keep_success_data=False)

    def start(tag, path):
        guard, ok = w.guarded(tag, "POST", path)
        settings = w.read(f"Read Settings ({tag})", "os_settings")
        state = w.read(f"Read Today ({tag})", "os_daily_state", ("date_pkt", today(guard)))
        w.chain(ok, settings, state)
        return guard, settings, state

    # POST unlock/evaluate
    guard, settings, state = start("Unlock", "os/unlock/evaluate")
    prep = w.code("Prep Unlock", "unlock_prep.js", GUARD=guard, SETTINGS=settings, STATE=state)
    w.link(state, prep)
    fin = w.ai_step("Unlock", prep, "unlock_finish.js")
    out = w.respond("Respond Unlock", fin)
    log = w.upsert("Save Unlock Log", "os_unlock_logs", "id", source="$('Finish Unlock').first().json.row")
    w.chain(fin, out, log)

    # POST proof/submit
    w.new_row()
    guard, settings, state = start("Proof", "os/proof/submit")
    prep = w.code("Prep Proof", "proof_prep.js", GUARD=guard, SETTINGS=settings, STATE=state)
    w.link(state, prep)
    fin = w.ai_step("Proof", prep, "proof_finish.js")
    w.col += 2
    out = w.respond("Respond Proof", fin)
    w.col -= 3
    w.save_then("Proof", fin, "os_daily_state", "date_pkt", out)

    # POST replan/live
    w.new_row()
    guard, settings, state = start("Replan", "os/replan/live")
    prep = w.code("Prep Replan", "replan_prep.js", GUARD=guard, SETTINGS=settings, STATE=state)
    w.link(state, prep)
    fin = w.ai_step("Replan", prep, "replan_finish.js")
    w.col += 2
    out = w.respond("Respond Replan", fin)
    w.col -= 3
    w.save_then("Replan", fin, "os_daily_state", "date_pkt", out)

    # POST trigger/outreach
    w.new_row()
    guard, settings, state = start("Outreach", "os/trigger/outreach")
    prep = w.code("Prep Outreach", "outreach_prep.js", GUARD=guard, SETTINGS=settings, STATE=state)
    fire = w.if_true("Fire emails?", "$json.fire")
    call = w._add("Start Email Workflow", "n8n-nodes-base.httpRequest", {
        "method": "POST", "url": "={{ $json.url }}", "sendBody": True, "specifyBody": "json",
        "jsonBody": "={{ JSON.stringify($json.payload) }}",
        "options": {"timeout": 30000, "response": {"response": {"fullResponse": True, "neverError": True}}},
    }, executeOnce=True, alwaysOutputData=True, continueOnFail=True)
    fin = w.code("Finish Outreach", "outreach_finish.js", PREP=prep)
    w.chain(state, prep, fire, call, fin)
    w.link(fire, fin, 1)
    w.col += 2
    out = w.respond("Respond Outreach", fin)
    w.col -= 3
    w.save_then("Outreach", fin, "os_daily_state", "date_pkt", out)
    return w


def build_gs():
    template = (ROOT / "scripts" / "init_google_sheet.template.gs").read_text()
    return (template
            .replace("__TABS_JSON__", json.dumps(TABS, indent=2))
            .replace("__PROFILE_JSON__", json.dumps(json.loads(PROFILE_PATH.read_text()), indent=2, ensure_ascii=False)))


def outputs():
    files = {}
    for filename, wf in (("01_daily_engine_crons.json", wf_daily_engine()),
                         ("02_apk_core_api.json", wf_core_api()),
                         ("03_apk_active_ai_api.json", wf_active_ai_api())):
        files[filename] = json.dumps(wf.to_json(), indent=2, ensure_ascii=False) + "\n"
    files["scripts/init_google_sheet.gs"] = build_gs()
    return files


def main():
    ap = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--check", action="store_true", help="fail if committed files differ from a fresh build")
    ap.add_argument("--out", help="write configured copies to this folder instead of the repo")
    ap.add_argument("--sheet-id"), ap.add_argument("--token"), ap.add_argument("--credential-id")
    args = ap.parse_args()
    files = outputs()

    if args.check:
        stale = [n for n, text in files.items() if not (ROOT / n).exists() or (ROOT / n).read_text() != text]
        if stale:
            print("Out of date (run build_workflows.py):", ", ".join(stale))
            return 1
        print("Generated files are up to date.")
        return 0

    if args.out:
        if args.token and len(args.token) < 16:
            raise SystemExit("--token must be at least 16 characters")
        out = Path(args.out)
        (out / "scripts").mkdir(parents=True, exist_ok=True)
        for name, text in files.items():
            for placeholder, value in ((SHEET_ID, args.sheet_id), (APP_TOKEN, args.token), (SHEET_CRED, args.credential_id)):
                if value:
                    text = text.replace(placeholder, value)
            (out / name).write_text(text)
        print(f"Wrote configured copies to {out}. Keep them out of git.")
        return 0

    for name, text in files.items():
        (ROOT / name).write_text(text)
        print("wrote", name)
    return 0


if __name__ == "__main__":
    sys.exit(main())
