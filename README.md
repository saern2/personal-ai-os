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
2. Demo Mode is on by default: the dashboard, lock schedule and gate grading run on the phone from `context/operating_profile.json`.
3. In **Locks**, choose the apps to block, then use **Test the Gate** to try the 5-Question Emergency Unlock without blocking anything.
4. When n8n is ready, enter its HTTPS address and bearer token in **Settings**, tap **Test Connection**, and turn Demo Mode off.

## Safety

Phone, launcher and Settings are never blocked. Hard Lock runs only inside execution blocks and never during a Masjid window. If n8n is unreachable, the gate falls back to a 180-second countdown and still opens.
