# personal-ai-os
Personal AI Focus & Execution OS: a native Android app (`/android-app`, Kotlin + Jetpack Compose) backed by a self-hosted n8n. See `CLAUDE.md` for the full specification.

## Get the APK

Every push runs `.github/workflows/build-apk.yml` (unit tests, then `assembleDebug`).

1. Open the repository's **Actions** tab and pick the latest green **Build debug APK** run.
2. Download the `personal-ai-os-debug-apk` artifact and unzip it.
3. Copy `app-debug.apk` to the Pixel and install it (allow "Install unknown apps" for your file manager).

All builds are signed with the same debug key, so a new APK installs over the old one.

## First run

1. Walk the permission checklist. If a switch shows "Restricted setting", open App info, tap the ⋮ menu and choose "Allow restricted settings".
2. Practice Mode is on by default: the app runs on the phone from `context/operating_profile.json`.
3. In **Block**, choose the apps to block, then tap **Test Block Screen** to try the block screen and the 5 unlock questions without blocking anything.
4. Set up the server with the 5-minute checklist in [`n8n-workflows/README.md`](n8n-workflows/README.md), then open **Settings > AI & Server Setup**, enter the server address, access key and your AI key (OpenRouter or Claude), tap **Test Connection**, and turn Practice Mode off.

## Safety

Phone, launcher and Settings are never blocked. Apps are kept closed only during Focus Hours and never during a prayer window. If n8n is unreachable, the unlock questions fall back to a 180-second countdown and still open the app.
