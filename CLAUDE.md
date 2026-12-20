# CLAUDE.md — Personal AI Focus & Execution OS (Native Android APK + n8n VPS)

## 1. Mission & Core Problem
Build a private, sideloaded Native Android app (APK) backed by an existing self-hosted n8n VPS. The system acts as an Active AI Chief of Staff and Accountability Enforcer for one founder/student (personal MVP first, structured cleanly for future productization).

Core problem solved:
Attention gets fragmented across 5 domains (Snapchat Lenses, Client Acquisition/Outreach, Personal Branding, Agentic AI Course, MVP Building), causing decision fatigue, missed daily targets, and dopamine phone scrolling—compounded by predictable daily load-shedding in Hyderabad, Pakistan.

Non-negotiable engineering & UX rules:
1. NATIVE ANDROID KOTLIN ONLY FOR MOBILE: Do NOT generate a web app, PWA, Capacitor wrapper, or managed Expo app for `/android-app`. Android system APIs (`UsageStatsManager`, `SYSTEM_ALERT_WINDOW`, `DeviceAdminReceiver`) are strictly required.
2. CLOUD CI COMPILATION: Because development runs in `claude.ai/code` cloud sessions, include `.github/workflows/build-apk.yml` (Ubuntu runner, JDK 17, Gradle assembleDebug) so every push produces a downloadable `.apk` artifact automatically.
3. ZERO CONFUSION UI: Never dump raw AI chat logs. Every n8n endpoint returns strict JSON that populates a clean 4-tab Material 3 dark dashboard (black + violet theme), plus 1-tap deep-links to synced Notion pages and Google Sheets.
4. ACTIVE CONTINUOUS INTELLIGENCE: Continuously monitor phone usage telemetry, quota progress, power outages, and unlock attempts—dynamically recalculating today's roadmap and proposing schedule/rule improvements.
5. HARD ACCOUNTABILITY WITHOUT BRICK RISK: Hybrid blocking (soft friction all day; hard lock during execution blocks), Proof-of-Work unlocking, and a 5-Question Anti-Dopamine Emergency Unlock Gate with an offline 3-minute failsafe.

## 2. Target Hardware & Tech Stack
- Target Device: Google Pixel 6 Pro (Android 17), sideloaded APK (no Google Play restrictions for V1).
- Mobile Client (`/android-app`): Kotlin, Jetpack Compose (Material 3), Room SQLite (offline-first cache for dashboard, lock rules, telemetry queue, unlock logs), WorkManager (60-min telemetry sync + power/prayer alerts), Retrofit + OkHttp (HTTPS + Bearer Auth), EncryptedSharedPreferences / Android Keystore.
- Required Android System APIs (NO autonomous screen-tapping UI agents):
  - `PACKAGE_USAGE_STATS` (`UsageStatsManager`): Foreground app durations, launch counts, unlock sessions.
  - `SYSTEM_ALERT_WINDOW`: Full-screen Hard Lock overlays, distraction-app check-ins, and the 5-Question Emergency Unlock Gate.
  - `DeviceAdminReceiver`: Prevents impulsive uninstalls during active focus blocks.
- Backend (`/n8n-workflows`): Existing self-hosted n8n VPS (no separate backend server).
  - LEGACY N8N RULE: the VPS runs an old n8n 1.x that cannot be updated. Use ONLY these nodes at these exact `typeVersion`s: `webhook` 2, `respondToWebhook` 1.1, `httpRequest` 4.2, `code` 2, `scheduleTrigger` 1.2, `manualTrigger` 1, `if` 2, `googleSheets` 4.5. Never use `dataTable`, newer node versions, or newer-only fields/expressions. `scripts/validate_workflows.py` enforces this.
  - Storage: ONE Google Spreadsheet (`Personal AI OS`) with 5 tabs: `os_settings`, `os_daily_state`, `os_telemetry`, `os_unlock_logs`, `os_playbooks` (nested JSON stored as text, each cell under 50,000 characters). No n8n Data Tables. Placeholders: `REPLACE_WITH_GOOGLE_SHEET_ID`, `REPLACE_WITH_GOOGLE_SHEETS_CREDENTIAL`, `REPLACE_WITH_APP_BEARER_TOKEN`.
  - Workflows are generated: edit `n8n-workflows/src/**` and run `scripts/build_workflows.py`; never hand-edit the three JSON files.
  - AI Provider (BYOK, OpenRouter first): n8n picks the provider from the key prefix. `sk-or-v1-` -> OpenRouter (`/api/v1/key` to validate, `/api/v1/chat/completions` to run). `sk-ant-` -> Anthropic (`/v1/messages`, `anthropic-version: 2023-06-01`). User enters the key in APK Settings -> sent over HTTPS to n8n -> stored in `os_settings` until rotated. Never call an AI provider directly from the APK.
  - Every AI call has a deterministic fallback in code, so an endpoint never fails because the model is down or replies badly.
  - Configurable Tiered Models (never hardcode brittle IDs): Store `fast_model_id` (latest Claude Haiku tier for 5-Q unlock grading, vision proof checks, quick nudges) and `strategic_model_id` (latest Claude Sonnet tier for Morning Roadmap, Live Replanning, Evening Telemetry Audit, Weekly Strategy) in n8n config.
  - Prompt Caching: `cache_control: {"type": "ephemeral"}` on the static system block (style rules + `operating_profile.json` + distilled playbook summary) for Anthropic keys and for `anthropic/*` models on OpenRouter.

## 3. Operating Context (Ground Truth in `context/operating_profile.json`)
- Location & Timezone: Latifabad, Hyderabad, Sindh, Pakistan (`Asia/Karachi`, PKT).
- Prayer Anchors (Dynamic via Aladhan API `method=1&school=1`; winter Jamaat defaults):
  - Fajr 06:35 | Zuhr 13:30 (Uni Mon-Thu) / 14:00 (Home Fri-Sun) | Asr 16:30 | Maghrib 17:40 | Isha 19:30.
  - Auto-switch APK to Masjid Silent Mode from 10 mins before Jamaat until 15 mins after.
- Load-Shedding Schedule (PKT):
  - OFF daily: 05:45-07:45, 09:45-11:45, 13:45-15:45, and 17:45-23:45 (6-hour evening blackout Sat-Thu).
  - Friday Evening Exception: OFF 17:45-19:45, ON 19:45-21:45, OFF 21:45-23:45.
  - Hardware: Laptop battery + backup Wi-Fi available (battery drains late evening after ~21:30).
  - Critical Auto-Alert: High-priority notification at 15:45 daily ("Power ON — Charge Laptop, Backup Wi-Fi & Pixel before 5:45 PM blackout").
- Fixed Commitments:
  - Sleep 23:30-00:00, Wake 04:30. Mandatory 55-min midday Qailulah nap.
  - University: Mon-Thu 07:30-15:40 (negligible study load). Fri/Sat/Sun OFF.
  - Tuition: Mon-Sat 17:00-18:30 (light student load; brief Maghrib break at 17:40; OFF Sunday).
- Daily Mandatory Quotas (Priority #1 & #2):
  1. Snapchat Lenses (`snap_lenses`): 20 published/day across 2 accounts (Primary publish 05:00-06:25 PKT for US evening traffic; holiday overflow 07:00-07:45; creation 21:55-23:15).
  2. Automated Email Outreach (`email_outreach`): 60 emails/day launched via 1-tap APK command button that fires existing n8n email workflow.
  3. Personalized DM Outreach (`dm_outreach`): 15-20 personalized DMs/day (post-Isha primary sprint, phone-compatible).
  4. Personal Branding (`branding_posts`): 1 post/day across LinkedIn, Facebook, Instagram, Threads (connects to existing competitor-analysis & viral-post backend).
- Weekend Deep Tracks (Fri-Sun Primary — must NOT cannibalize Mon-Thu revenue):
  5. MVP Build (`mvp`): Fri & Sat 08:30-11:30.
  6. Agentic AI Course (`ai_course`): Sun 08:30-11:30 + offline power-outage fallback.

## 4. Three-Tier Active AI Intelligence Engine
- Tier 1 (Real-Time Reactive, Fast Model): Grades 5-Question Emergency Unlock attempts against live block/quotas, verifies Proof-of-Work photos/logs, triggers Drift Alerts if >10 continuous mins spent in distraction apps.
- Tier 2 (Live Adaptive Replanning via `/replan/live`, Strategic Model): Fires when a block is missed, user taps "Backup Low / No Light" or "1-Hr Uni Free Gap", or evening quotas lag. Re-optimizes remaining hours before 23:30 (swapping laptop tasks to phone-only DM/copy tasks when power is low) and pushes updated JSON to the APK.
- Tier 3 (Strategic Coaching & Knowledge Base, Strategic Model):
  - 04:30 AM Morning Strategy Lock (Aladhan prayers + unfinished items -> today's roadmap + 1-tap email launch).
  - 23:15 PM Evening Telemetry Audit (Pixel usage durations + quota hits + unlock logs -> blunt diagnosis + 1-2 Tomorrow Rule Adjustments with Accept/Dismiss buttons in APK).
  - Knowledge Base (`/knowledge-base`): Distill raw books, HBS frameworks, and psychology files into structured JSON Playbook Cards (`trigger`, `framework`, `source`, `diagnostic_question`, `prescribed_action`). Never dump raw PDFs into prompts.

## 5. Android APK 4-Tab UI Specification
- UI NAMING & COPY RULE (supersedes the labels used in the rest of this section):
  - The four tabs are named `Today`, `Block`, `Coach`, `Settings`.
  - Plain English only on every user-facing screen, overlay and notification. Never show: "Telemetry", "Hard Lock", "Soft Friction", "Alignment Score", "Enforcer", "Gate", "Bearer Token", "Webhook", or raw Android permission/class names.
  - Use instead: "Focus Shield" (the blocker), "Focus Hours" (strict blocking windows), "Daily Score", "Practice Mode" (Demo/Seed Mode), "App usage access", "Lock screen display", "Uninstall protection", "Add Proof", "Go Back", "I really need this app".
  - Minimal layout: `Today` shows one status pill, a "Right Now" card, a 2x2 goals grid and a collapsed `Today's Schedule`. The 5 unlock questions are shown one at a time (`Step 1 of 5`). All technical fields live on `Settings > AI & Server Setup`.
  - Enforced by `CopyTest` in the Android unit tests. API field names and code identifiers are unchanged.
- Tab 1 — Command Center (Home):
  - Status Banner: Current Prayer Anchor + Live Power Status (`Power ON` / `Load-Shedding Battery Mode` + countdown to next power transition).
  - 4 Mandatory Quota Progress Cards: Snap Lenses (X/20), Auto Emails (X/60 + 1-Tap Launch button), Personalized DMs (X/20), Branding Posts (X/4).
  - Active Mission Card: Pinned single next action, block countdown, proof requirement, quick buttons (`Submit Proof`, `No Light / Swap`, `1-Hr Free Gap`).
  - Prayer-Anchored Daily Roadmap + `Open Notion / Sheet` deep-link button.
- Tab 2 — Discipline & Locks:
  - Lock Schedule (Soft Friction vs Hard Lock) + Blocked App Picker.
  - Proof-of-Work Submission Modal (compressed JPEG <500KB camera photo, count log, or n8n check).
  - 5-Question Anti-Dopamine Emergency Unlock Overlay (`SYSTEM_ALERT_WINDOW`):
    - Enforced 45-second minimum reflection countdown before submit unlocks.
    - Q1: Single specific task inside [App Name] (reject <15 chars or vague words like "check", "quick", "bored").
    - Q2: Category selector: (A) Advances today's #1 quota, (B) Genuine time-sensitive obligation, (C) Impulse/dopamine craving.
    - Q3: Dynamic Delay Cost injecting live block minutes left + incomplete quota ("What concrete harm happens if you wait until [End Time]?").
    - Q4: Exact time-box (3, 5, or 10 min) + exact stop signal.
    - Q5: Honesty Check ("Will you defend this in tonight's 11:15 PM audit, or admit it was avoidance?").
    - Verdict: APPROVE grants single-app time-boxed pass then auto-relocks; CHALLENGE shows blunt AI mirror + prominent "Stay Locked & Win" button + small "Log Breach & Force 5-Min Pass" button.
    - Offline Failsafe: If VPS unreachable -> same 5 questions + mandatory 180-second silent countdown; queues log in Room DB for sync.
- Tab 3 — AI Coach & Data Reports:
  - Structured cards for Morning Strategy, Live Recalibrations, Evening Telemetry Audit, Weekly CEO Review.
  - Each card displays Alignment Score, exact screen drift breakdown, framework insight, Recommended Rule Adjustment (Apply/Dismiss), and `Preview / Open Full Link` button (Notion/Sheet URL).
- Tab 4 — Brain & Settings:
  - n8n Base Webhook URL + Bearer Token + Test Connection button.
  - BYOK "AI API Key (OpenRouter or Claude)" input (masked `sk-or-v1-...` / `sk-ant-...`), saves via `PUT /webhook/os/settings/api-key`, plus `fast_model_id` and `strategic_model_id` fields.
  - Local Demo/Seed Mode toggle (reads `operating_profile.json` so Pixel UI & blocker can be tested before n8n is wired).
  - Android Permission Health Checklist (`UsageStats`, `Overlay`, `DeviceAdmin`, `Ignore Battery Optimizations`).

## 6. Strict API Contracts (APK <-> Self-Hosted n8n)
All endpoints require header `Authorization: Bearer <USER_APP_TOKEN>` and JSON body/response:
1. `GET /webhook/os/dashboard/today` -> Returns `date`, `day_type`, `alignment_score`, `power_state` (`status`, `next_change_pkt`, `alert`), `quotas` (`snap_lenses`, `email_outreach`, `dm_outreach`, `branding_posts`), `active_block` (`id`, `title`, `anchor`, `start_pkt`, `end_pkt`, `lock_mode`, `proof_required`, `next_action`), `roadmap[]`, `source_links` (`notion_url`, `sheet_url`).
2. `POST /webhook/os/telemetry/sync` -> Sends hourly batched `UsageStatsManager` app durations, unlock counts, battery percent. Returns `status` and optional `drift_alert` (`message`, `suggested_action`).
3. `POST /webhook/os/unlock/evaluate` -> Sends `app_package`, `app_name`, `active_block`, `remaining_quotas`, `answers[5]`. Returns `decision` (`APPROVE` or `CHALLENGE`), `approved_minutes`, `coach_feedback`, `rationalization_detected`.
4. `POST /webhook/os/proof/submit` -> Sends `block_id`, `quota_key`, `increment_by`, `note`, `image_base64_optional`. Returns `verified`, `updated_quota`, `coach_note`, `unlock_granted`, `record_url`.
5. `POST /webhook/os/trigger/outreach` -> Fires existing morning 60-email workflow. Returns `started`, `run_id`, `tracking_url`.
6. `POST /webhook/os/replan/live` -> Sends `trigger_reason` (`power_low`, `missed_block`, `uni_free_gap`, `manual`), `current_time_pkt`, `battery_percent`. Returns updated `active_block`, `roadmap[]`, and `source_links`.
7. `PUT /webhook/os/settings/api-key` -> Sends `claude_api_key` (field name kept for both providers; value is an OpenRouter or Anthropic key), `fast_model_id`, `strategic_model_id`. Validates with the provider that matches the key prefix, persists in `os_settings`, returns `saved`, `masked_key`.
8. `POST /webhook/os/coach/decision` -> Sends `report_id`, `adjustment_id`, `action` (`ACCEPT` or `REJECT`). Returns `status`, `roadmap[]`, `message`; accepted changes are stored in `os_settings.active_rule_overrides_json` and applied by the next morning run.
- Ground truth for every field is `android-app/.../data/remote/Dtos.kt` + `OsApi.kt`. Additions already in the app: `coach_reports[]` on #1, `unlock_logs[]` and `blocked_packages[]` on #2. An invalid or missing token returns HTTP `401` `{"error":"unauthorized"}`.

## 7. Phased MVP Build Order & Coding Rules
- Phase 1: Scaffold `/android-app` (Native Kotlin + Jetpack Compose + Room + Retrofit + Dark Black/Violet UI + Permission Onboarding + Local Demo/Seed Mode) AND `.github/workflows/build-apk.yml`. Verify green APK build in GitHub Actions.
- Phase 2: Foreground app watcher service (polls only when screen is ON to save battery), offline Room lock rules, `SYSTEM_ALERT_WINDOW` Hard Lock + 5-Question Gate (45s timer + 180s offline failsafe), `DeviceAdminReceiver`, and 15:45 Power Charge Alert.
- Phase 3: Three importable, legacy-safe n8n workflow JSONs in `/n8n-workflows` (`01_daily_engine_crons`: 04:15 morning plan + 23:15 evening review; `02_apk_core_api`: dashboard, api-key, telemetry, coach decision; `03_apk_active_ai_api`: unlock, proof, replan, outreach), Google Sheets storage with `scripts/init_google_sheet.gs`, Aladhan prayer sync, OpenRouter/Anthropic calls with prompt caching, and `scripts/validate_workflows.py` run in CI.
- Phase 4: Build `/knowledge-base` distillation script to convert raw books/routines into JSON Playbook Cards and load them into n8n.
- Security rule: Never log raw API keys, auth tokens, or personal screen contents to Logcat. Keep `FakeRepository` cleanly isolated behind the Demo Mode toggle.
