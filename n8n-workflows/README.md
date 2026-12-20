# n8n backend for Personal AI OS

Three workflows for an **old, self-hosted n8n 1.x** (no Data Tables, legacy node versions only), one Google Spreadsheet for storage, and OpenRouter or Anthropic for AI.

| File | What it does |
|---|---|
| `01_daily_engine_crons.json` | 04:15 PKT morning plan (prayer times, yesterday's leftovers, playbook cards) and 23:15 PKT evening review (goal numbers, minutes in blocked apps, 1-2 changes for tomorrow). Each has a manual trigger for testing. |
| `02_apk_core_api.json` | `GET os/dashboard/today`, `PUT os/settings/api-key`, `POST os/telemetry/sync`, `POST os/coach/decision` |
| `03_apk_active_ai_api.json` | `POST os/unlock/evaluate`, `POST os/proof/submit`, `POST os/replan/live`, `POST os/trigger/outreach` |
| `scripts/init_google_sheet.gs` | One paste: creates the 5 tabs, header rows, formatting and default settings. |

## 5-minute setup

1. **Create the sheet.** Make a blank Google Sheet named `Personal AI OS`. Open **Extensions > Apps Script**, replace the editor contents with `scripts/init_google_sheet.gs`, press **Run** (`setupPersonalAiOs`) and approve the prompt. A popup shows the **Spreadsheet ID**: copy it.
2. **Connect Google Sheets in n8n.** **Credentials > Add credential > Google Sheets OAuth2 API**, sign in with the account that owns the sheet. Open the saved credential and copy its ID from the address bar (`.../credentials/<ID>`).
3. **Pick an access key** for the phone: any random string of 16+ characters (for example the output of `openssl rand -hex 24`).
4. **Fill in the placeholders** in the three JSON files. Either run

   ```bash
   python3 n8n-workflows/scripts/build_workflows.py --out n8n-workflows/dist --sheet-id YOUR_SHEET_ID --token YOUR_ACCESS_KEY --credential-id YOUR_CREDENTIAL_ID
   ```

   and use the copies in `n8n-workflows/dist/` (git-ignored), or do a find-and-replace-all in a text editor:

   | Find | Replace with | Files |
   |---|---|---|
   | `REPLACE_WITH_GOOGLE_SHEET_ID` | the Spreadsheet ID | all three |
   | `REPLACE_WITH_APP_BEARER_TOKEN` | your access key | `02`, `03` |
   | `REPLACE_WITH_GOOGLE_SHEETS_CREDENTIAL` | the credential ID | all three |

   If you skip the credential ID, open every Google Sheets node after importing and pick the credential by hand (70 nodes, so replacing is much faster).
5. **Import** the three files in n8n (**Workflows > Import from File**), save, and switch each one to **Active**.
6. **On the Pixel:** `Settings > AI & Server Setup`. Enter your n8n address (`https://your-n8n-domain`), the access key, tap **Test Connection**. Then paste your AI key (`sk-or-v1-...` from OpenRouter, or `sk-ant-...` from Anthropic), tap **Check & Save**, and turn Practice Mode off.

Optional rows in the `os_settings` tab: `outreach_webhook_url` (the webhook URL of your existing 60-email workflow; blank means the Emails button answers "not started" instead of failing) and `notion_url`.

### Quick check from a terminal

```bash
curl -i https://your-n8n-domain/webhook/os/dashboard/today
```

must answer `401 {"error":"unauthorized"}`.

```bash
curl -s -H "Authorization: Bearer YOUR_ACCESS_KEY" https://your-n8n-domain/webhook/os/dashboard/today
```

must answer today's plan as JSON, and a row for today appears in `os_daily_state`.

## The spreadsheet

| Tab | Columns | Written by |
|---|---|---|
| `os_settings` | `key`, `value`, `updated_at` | setup script, api-key, coach decision |
| `os_daily_state` | `date_pkt`, `dashboard_json`, `sheet_url`, `updated_at` | one row per day: plan, goal counts, coach cards |
| `os_telemetry` | `id`, `date_pkt`, `synced_at`, `usage_json`, `unlock_count`, `distraction_minutes`, `battery_percent` | hourly phone sync |
| `os_unlock_logs` | `id`, `date_pkt`, `timestamp_pkt`, `app_package`, `app_name`, `answers_json`, `decision`, `rationalization_detected`, `source` | unlock checks (server and queued offline ones, de-duplicated by `id`) |
| `os_playbooks` | `card_id`, `trigger`, `framework`, `source_book`, `diagnostic_question`, `prescribed_action` | you / Phase 4 |

All cells are plain text. `dashboard_json` keeps the newest 6 coach cards and stays under 45,000 characters. Proof photos are checked and discarded, never stored.

## How it behaves

- **Access key.** Every webhook checks `Authorization: Bearer <key>` in its `Guard` node and answers `401` otherwise. If the server has an `OS_APP_TOKEN` environment variable, it wins over the value in the file. An unreplaced placeholder rejects everything.
- **AI provider by key prefix.** `sk-or-v1-` goes to OpenRouter (checked with `GET /api/v1/key`), `sk-ant-` goes to Anthropic (`POST /v1/messages`; only a 401/403 counts as a bad key). The fast model handles unlock checks and proof, the strategic model handles the morning plan, live re-planning and the evening review.
- **Model names.** `fast_model_id` / `strategic_model_id` come from the phone. If a name does not fit the provider (no `/` for OpenRouter, for example), the provider default from `os_settings` is used (`openrouter_default_*_model`, `anthropic_default_*_model`): change those rows to switch models without touching the phone.
- **Prompt caching.** The static system block (style rules + operating profile + playbook cards) carries `cache_control: {"type":"ephemeral"}` for Anthropic keys and for `anthropic/*` models on OpenRouter.
- **The model can never break the phone.** Each AI reply is stripped of code fences, checked for an error body inside HTTP 200, and validated field by field. Anything missing or odd falls back to rules written in code (the same ones Practice Mode uses). The plan's structure, prayer windows and goal counts are always computed in code.
- **Hard rules the model cannot override:** a self-declared craving or admitted avoidance is never approved; a pass is never longer than the time box asked for; prayer windows are never work time or strict blocks; the email workflow fires at most once per day.
- **Sheet problems.** If today's row cannot be read, endpoints still answer, and nothing is written over existing data.
- **Accepted changes** from the Coach tab are saved to `active_rule_overrides_json` and applied by the next 04:15 run (changes with a block, time or strictness move the plan; text-only ones are passed to the coach as guidance).
- **Time.** Everything is Pakistan time, computed as UTC+5 in code. The two schedules use the workflow timezone `Asia/Karachi`.

## Keep it private

- The AI key sits in plain text in the `os_settings` tab and the access key sits in workflows `02` and `03`. **Do not share the spreadsheet or the filled-in files**, and never commit them (`n8n-workflows/dist/` is git-ignored).
- Workflows `02` and `03` are set to not keep data of successful runs, because each run carries the AI key in a request header. Failed runs are still kept by n8n: clear them after debugging. To inspect a successful run, turn on **Workflow settings > Save successful production executions** for a moment.

## Troubleshooting

| What you see | Likely cause |
|---|---|
| `404 ... webhook is not registered` | The workflow is not Active, or n8n has not finished starting. |
| `401` with the right key | Placeholder not replaced in that file, key shorter than 16 characters, or `OS_APP_TOKEN` on the server has another value. |
| Plan loads but nothing appears in the sheet | Google Sheets credential not picked or not allowed to edit; wrong Spreadsheet ID; tabs renamed. Re-run the setup script. |
| "Check & Save" says the key was not accepted | Wrong key, or the server cannot reach `openrouter.ai` / `api.anthropic.com`. |
| Coach cards are always the simple rule-based ones | No AI key saved, the model name is wrong for the provider, or the provider returned an error. Open the run in n8n and look at the `AI Call ...` node. |
| Dates look like numbers in the sheet | A column lost its plain-text format. Re-run the setup script. |
| Emails button says not started | `outreach_webhook_url` is blank or the email workflow did not answer 2xx. |

## Changing the workflows

The JSON files are generated. Edit `src/lib/*.js` (shared code) or `src/nodes/*.js` (one file per Code node), then:

```bash
python3 n8n-workflows/scripts/build_workflows.py
```

```bash
python3 n8n-workflows/scripts/validate_workflows.py
```

The validator (also run by GitHub Actions) checks: valid JSON, unique node ids, connections and `$('Node')` references; only the approved legacy node types and versions (`webhook` 2, `respondToWebhook` 1.1, `httpRequest` 4.2, `code` 2, `scheduleTrigger` 1.2, `manualTrigger` 1, `if` 2, `googleSheets` 4.5; no `dataTable`); that the 8 webhooks match `OsApi.kt` and that every response matches `Dtos.kt`; and that no secret is hardcoded. For the contract check it runs the real workflow files in a small simulator (`scripts/sim/`) with faked Sheets, AI replies and clock, including the failure cases.

Tested by importing and activating all three files in n8n 1.88.0. The Google Sheets and live AI calls can only be proven on your own server with your own accounts.
