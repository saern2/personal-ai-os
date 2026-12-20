#!/usr/bin/env python3
"""Checks the three n8n workflow files before they go anywhere near the server.

1. Structure: valid JSON, unique node ids and names, every connection and every $('Node') reference
   points at a real node, Code nodes parse, generated files match a fresh build.
2. Legacy safety: only the approved node types at their exact typeVersion (no dataTable, nothing newer),
   and no newer-only node fields.
3. Contract: the 8 webhooks match OsApi.kt (method + path), and every response produced by the
   simulator (happy paths, AI down, OpenRouter error inside HTTP 200, fenced JSON, sheet errors)
   matches the Kotlin response class in Dtos.kt field for field.
4. Secrets: nothing but the REPLACE_WITH_... placeholders.

Run from anywhere:  python3 n8n-workflows/scripts/validate_workflows.py
"""
import json
import re
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
REPO = ROOT.parent
REMOTE = REPO / "android-app/app/src/main/java/com/personalaios/app/data/remote"
sys.path.insert(0, str(HERE))
import build_workflows as build  # noqa: E402

FILES = ["01_daily_engine_crons.json", "02_apk_core_api.json", "03_apk_active_ai_api.json"]
PLACEHOLDERS = [build.SHEET_ID, build.SHEET_CRED, build.APP_TOKEN]
NEWER_ONLY_FIELDS = ["onError", "retryOnFail", "waitBetweenTries", "maxTries"]
errors = []


def fail(msg):
    errors.append(msg)


def walk_strings(value, path=""):
    if isinstance(value, str):
        yield path, value
    elif isinstance(value, dict):
        for k, v in value.items():
            yield from walk_strings(v, f"{path}.{k}")
    elif isinstance(value, list):
        for i, v in enumerate(value):
            yield from walk_strings(v, f"{path}[{i}]")


# ---------- 1 + 2: structure and legacy safety ----------
def check_structure(name, wf):
    nodes = wf.get("nodes", [])
    names = [n.get("name") for n in nodes]
    ids = [n.get("id") for n in nodes]
    for label, values in (("name", names), ("id", ids)):
        dupes = sorted({v for v in values if values.count(v) > 1})
        if dupes:
            fail(f"{name}: duplicate node {label}s {dupes}")
    for n in nodes:
        if not re.fullmatch(r"[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", str(n.get("id"))):
            fail(f"{name}: node '{n.get('name')}' id is not a UUID")
        ntype, version = n.get("type"), n.get("typeVersion")
        if ntype not in build.ALLOWED:
            fail(f"{name}: node '{n.get('name')}' uses a type that is not approved for the legacy server: {ntype}")
        elif version != build.ALLOWED[ntype]:
            fail(f"{name}: node '{n.get('name')}' has typeVersion {version}, only {build.ALLOWED[ntype]} is approved for {ntype}")
        for field in NEWER_ONLY_FIELDS:
            if field in n:
                fail(f"{name}: node '{n.get('name')}' uses newer-only field '{field}'")
        if ntype == "n8n-nodes-base.googleSheets":
            p = n["parameters"]
            if p["documentId"].get("value") != build.SHEET_ID or p["sheetName"].get("value") not in build.TABS:
                fail(f"{name}: node '{n['name']}' must use the shared spreadsheet placeholder and one of the 5 tabs")
            cred = (n.get("credentials") or {}).get("googleSheetsOAuth2Api", {})
            if cred.get("id") != build.SHEET_CRED:
                fail(f"{name}: node '{n['name']}' must use the shared Google Sheets credential placeholder")
            if p.get("operation") == "appendOrUpdate":
                tab = p["sheetName"]["value"]
                if list(p["columns"]["value"].keys()) != build.TABS[tab]:
                    fail(f"{name}: node '{n['name']}' columns do not match the {tab} header row")
        if ntype == "n8n-nodes-base.webhook" and n["parameters"].get("responseMode") != "responseNode":
            fail(f"{name}: webhook '{n['name']}' must answer through a Respond node")
        if ntype == "n8n-nodes-base.respondToWebhook" and "responseCode" not in n["parameters"].get("options", {}):
            fail(f"{name}: '{n['name']}' must set options.responseCode")
        if ntype == "n8n-nodes-base.httpRequest" and not n.get("continueOnFail"):
            fail(f"{name}: HTTP node '{n['name']}' must have continueOnFail")
    known = set(names)
    targets = set()
    for src, outs in wf.get("connections", {}).items():
        if src not in known:
            fail(f"{name}: connection from unknown node '{src}'")
        for branch in outs.get("main", []):
            for link in branch or []:
                targets.add(link.get("node"))
                if link.get("node") not in known:
                    fail(f"{name}: connection {src} -> unknown node '{link.get('node')}'")
    triggers = ("n8n-nodes-base.webhook", "n8n-nodes-base.scheduleTrigger", "n8n-nodes-base.manualTrigger")
    for n in nodes:
        if n["type"] not in triggers and n["name"] not in targets:
            fail(f"{name}: node '{n['name']}' is not connected to anything")
    for n in nodes:
        for where, text in walk_strings(n.get("parameters", {})):
            for ref in re.findall(r"\$\(\s*['\"]([^'\"]+)['\"]\s*\)", text):
                if ref not in known:
                    fail(f"{name}: node '{n['name']}'{where} references missing node $('{ref}')")
            if re.search(r"\$node\[|\$items\(|\$evaluateExpression|\$fromAI|\.isExecuted", text):
                fail(f"{name}: node '{n['name']}'{where} uses an expression feature outside the safe set")
    if wf.get("settings", {}).get("executionOrder") != "v1":
        fail(f"{name}: settings.executionOrder must be v1")


def check_code_parses(name, wf):
    codes = {n["name"]: n["parameters"]["jsCode"] for n in wf["nodes"] if n["type"] == "n8n-nodes-base.code"}
    script = ("const c=JSON.parse(require('fs').readFileSync(0,'utf8'));const bad=[];"
              "for(const k in c){try{new Function('$input','$','$env','$json',c[k])}catch(e){bad.push(k+': '+e.message)}}"
              "console.log(JSON.stringify(bad))")
    out = subprocess.run(["node", "-e", script], input=json.dumps(codes), capture_output=True, text=True)
    if out.returncode != 0:
        fail(f"{name}: could not syntax-check Code nodes: {out.stderr.strip()[:300]}")
        return
    for bad in json.loads(out.stdout):
        fail(f"{name}: Code node does not parse: {bad}")


# ---------- 4: secrets ----------
SECRET_PATTERNS = [
    (r"sk-(?:or-v1|ant)-[A-Za-z0-9_\-]{8,}", "an AI API key"),
    (r"Bearer\s+(?!<|'|\"|\$|\+|REPLACE_WITH_)[A-Za-z0-9_\-\.]{16,}", "a bearer value"),
    (r"docs\.google\.com/spreadsheets/d/[A-Za-z0-9_\-]{20,}", "a real spreadsheet id"),
    (r"AIza[0-9A-Za-z_\-]{30,}|ya29\.[0-9A-Za-z_\-]{20,}|-----BEGIN [A-Z ]*PRIVATE KEY-----", "a Google credential"),
]


def check_secrets(name, text, wf=None):
    for pattern, what in SECRET_PATTERNS:
        m = re.search(pattern, text)
        if m:
            fail(f"{name}: looks like {what} is hardcoded near '{m.group(0)[:24]}...'")
    if wf is None:
        return
    for n in wf["nodes"]:
        if n["type"] == "n8n-nodes-base.googleSheets" and n["parameters"]["documentId"]["value"] != build.SHEET_ID:
            fail(f"{name}: '{n['name']}' has a real spreadsheet id")
        if n["type"] == "n8n-nodes-base.code":
            for key, value in re.findall(r"(app_token|sheet_id)\s*:\s*'([^']*)'", n["parameters"]["jsCode"]):
                if value not in PLACEHOLDERS:
                    fail(f"{name}: '{n['name']}' has a real {key}")
        for cred in (n.get("credentials") or {}).values():
            if cred.get("id") not in PLACEHOLDERS:
                fail(f"{name}: '{n['name']}' has a real credential id")


# ---------- 3: contract (Kotlin is the ground truth) ----------
def snake(name):
    return re.sub(r"(?<!^)(?=[A-Z])", "_", name).lower()


def parse_dtos():
    """{ClassName: {snake_field: kotlin_type}} for every data class in Dtos.kt."""
    text = (REMOTE / "Dtos.kt").read_text()
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    text = re.sub(r"//[^\n]*", "", text)
    classes = {}
    for m in re.finditer(r"data class (\w+)\(", text):
        depth, i = 1, m.end()
        while depth:
            depth += {"(": 1, ")": -1}.get(text[i], 0)
            i += 1
        body, fields, part, level = text[m.end():i - 1], [], "", 0
        for ch in body:
            level += {"(": 1, "<": 1, ")": -1, ">": -1}.get(ch, 0)
            if ch == "," and level == 0:
                fields.append(part)
                part = ""
            else:
                part += ch
        fields.append(part)
        parsed = {}
        for f in fields:
            fm = re.match(r"\s*val (\w+)\s*:\s*([^=]+?)\s*(?:=.*)?$", f.strip(), flags=re.S)
            if fm:
                parsed[snake(fm.group(1))] = fm.group(2).strip()
        classes[m.group(1)] = parsed
    return classes


def parse_api():
    """{'GET webhook/os/...': 'ResponseClass'} from OsApi.kt."""
    text = (REMOTE / "OsApi.kt").read_text()
    found = re.findall(r"@(GET|POST|PUT|DELETE|PATCH)\(\"([^\"]+)\"\)\s*suspend fun \w+\([^)]*\)\s*:\s*(\w+)", text)
    return {f"{method} {path}": cls for method, path, cls in found}


def check_value(value, ktype, classes, where):
    nullable = ktype.endswith("?")
    ktype = ktype.rstrip("?")
    if value is None:
        if not nullable:
            fail(f"{where}: null is not allowed for {ktype}")
        return
    if ktype == "String":
        ok = isinstance(value, str)
    elif ktype in ("Int", "Long"):
        ok = isinstance(value, int) and not isinstance(value, bool)
    elif ktype == "Boolean":
        ok = isinstance(value, bool)
    elif ktype.startswith("List<"):
        ok = isinstance(value, list)
        if ok:
            for i, item in enumerate(value):
                check_value(item, ktype[5:-1], classes, f"{where}[{i}]")
    elif ktype.startswith("Map<"):
        ok = isinstance(value, dict)
    elif ktype in classes:
        check_object(value, ktype, classes, where)
        return
    else:
        fail(f"{where}: validator does not know Kotlin type {ktype}")
        return
    if not ok:
        fail(f"{where}: expected {ktype}, got {type(value).__name__} ({str(value)[:40]})")


def check_object(obj, cls, classes, where):
    if not isinstance(obj, dict):
        fail(f"{where}: expected object {cls}, got {type(obj).__name__}")
        return
    fields = classes[cls]
    for key in obj:
        if key not in fields:
            fail(f"{where}: field '{key}' is not in Kotlin class {cls}")
    for key, ktype in fields.items():
        if key not in obj:
            if not ktype.endswith("?"):
                fail(f"{where}: missing field '{key}' ({ktype}) of {cls}")
            continue
        check_value(obj[key], ktype, classes, f"{where}.{key}")


def check_contract(workflows):
    classes, api = parse_dtos(), parse_api()
    if len(api) != 8:
        fail(f"OsApi.kt: expected 8 endpoints, parsed {len(api)}")
    hooks = {}
    for name, wf in workflows.items():
        for n in wf["nodes"]:
            if n["type"] == "n8n-nodes-base.webhook":
                hooks[f"{n['parameters']['httpMethod']} webhook/{n['parameters']['path']}"] = name
    for route in api:
        if route not in hooks:
            fail(f"contract: no webhook for '{route}' (OsApi.kt)")
    for route in hooks:
        if route not in api:
            fail(f"contract: webhook '{route}' in {hooks[route]} is not in OsApi.kt")
    expected = {"01_daily_engine_crons.json": 0, "02_apk_core_api.json": 4, "03_apk_active_ai_api.json": 4}
    for name, count in expected.items():
        have = sum(1 for v in hooks.values() if v == name)
        if have != count:
            fail(f"{name}: expected {count} webhooks, found {have}")

    out = subprocess.run(["node", str(HERE / "sim" / "scenarios.js")], capture_output=True, text=True)
    if out.returncode != 0:
        fail(f"simulator crashed: {out.stderr.strip()[-600:]}")
        return 0
    sim = json.loads(out.stdout)
    for f in sim["failures"]:
        fail(f"simulator: {f}")
    covered = set()
    for r in sim["results"]:
        where = f"{r['endpoint']} [{r['name']}]"
        if r["status"] == 401:
            if r["body"] != {"error": "unauthorized"}:
                fail(f"{where}: 401 body must be {{\"error\":\"unauthorized\"}}")
            continue
        if r["status"] != 200:
            fail(f"{where}: unexpected HTTP status {r['status']}")
            continue
        covered.add(r["endpoint"])
        check_object(r["body"], api[r["endpoint"]], classes, where)
    for route in api:
        if route not in covered:
            fail(f"contract: no simulated 200 response for '{route}'")
    return len(sim["results"])


def check_sheet_script():
    gs = (ROOT / "scripts" / "init_google_sheet.gs").read_text()
    m = re.search(r"var TABS = (\{.*?\});", gs, flags=re.S)
    if not m or json.loads(m.group(1)) != build.TABS:
        fail("init_google_sheet.gs: tab names / header rows do not match the workflows")
    profile = json.loads(build.PROFILE_PATH.read_text())
    m = re.search(r"var OPERATING_PROFILE = (\{.*?\n\});", gs, flags=re.S)
    if not m or json.loads(m.group(1)) != profile:
        fail("init_google_sheet.gs: embedded profile differs from context/operating_profile.json")
    check_secrets("init_google_sheet.gs", gs)


def main():
    workflows = {}
    for name in FILES:
        path = ROOT / name
        try:
            text = path.read_text()
            wf = json.loads(text)
        except (OSError, ValueError) as e:
            fail(f"{name}: not valid JSON ({e})")
            continue
        workflows[name] = wf
        check_structure(name, wf)
        check_code_parses(name, wf)
        check_secrets(name, text, wf)
    fresh = build.outputs()
    for name, text in fresh.items():
        if not (ROOT / name).exists() or (ROOT / name).read_text() != text:
            fail(f"{name}: differs from a fresh build - run scripts/build_workflows.py and commit the result")
    runs = 0
    if len(workflows) == len(FILES):
        check_sheet_script()
        runs = check_contract(workflows)
    if errors:
        print(f"FAILED - {len(errors)} problem(s):")
        for e in errors:
            print("  -", e)
        return 1
    total = sum(len(w["nodes"]) for w in workflows.values())
    print(f"OK - 3 workflows, {total} nodes: structure, legacy node versions, 8-endpoint contract "
          f"({runs} simulated responses checked against Dtos.kt) and secrets all pass.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
