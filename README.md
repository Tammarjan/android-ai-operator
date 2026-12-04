# Android AI Operator

An Android-native automation companion with an optional Cloudflare command relay. This is a user-started remote-control bridge, not an unrestricted remote root shell.

## Current capabilities

- Android Accessibility Service: Back, tap, swipe/scroll, and focused text entry.
- HTTPS navigation: open a user-requested HTTPS URL in the installed browser.
- Root diagnostic: checks Magisk access only; no remote root commands.
- Optional Cloudflare Worker + D1 queue, deployed by GitHub Actions.
- Command allowlist and bearer-key authentication.
- No screen text, accessibility event content, passwords, OTPs, or app data are uploaded.

## 1. Deploy Cloudflare relay

The GitHub Actions workflow `.github/workflows/deploy-cloudflare-relay.yml` creates (or reuses) a D1 database and deploys the Worker.

Repository → Settings → Secrets and variables → Actions must contain:

- `CLOUDFLARE_ACCOUNT_ID`
- `CLOUDFLARE_API_TOKEN` — Cloudflare API token with Account D1:Edit and Workers Scripts:Edit permissions.
- `OPERATOR_SHARED_KEY` — random secret, minimum 32 characters.

Generate the shared key in Termux (keep it private):

```sh
openssl rand -hex 32
```

Add the generated value to GitHub as `OPERATOR_SHARED_KEY`. Use the exact same key in the Android app and ChatGPT Action authentication. Never paste it into a public issue, commit, or chat.

Then open GitHub → Actions → **Deploy Cloudflare Operator Relay** → **Run workflow** and select branch `phase-1-android-accessibility`. The successful deployment log shows the Worker HTTPS URL, ending in `.workers.dev`.

## 2. Install and connect Android

1. Open GitHub → Actions → **Android APK**.
2. Download and extract artifact `android-ai-operator-debug`; install `app-debug.apk`.
3. Enable Android AI Operator under Android Settings → Accessibility.
4. In the app's **Cloudflare connection** section, enter the deployed Worker URL and the same `OPERATOR_SHARED_KEY`.
5. Tap **Save relay settings**, then **Start remote control**.
6. Keep the persistent Android AI Operator notification visible. Tap **Stop remote control** to end polling.

The phone must have internet access and the Accessibility Service must remain enabled. MIUI battery restrictions may stop background operation; allow background/autostart for the app if needed.

## 3. Connect an action-capable ChatGPT experience

Use `openapi.yaml` as the Action schema in a GPT/ChatGPT experience that supports custom Actions. Replace the example server URL with your actual Worker URL. Configure API-key authentication as **Bearer** and provide `OPERATOR_SHARED_KEY`.

A normal ChatGPT conversation does not automatically gain access to this API. Availability of custom Actions depends on the ChatGPT account and product interface. No ChatGPT API key is used by this relay; model/API access is separate and is not included as free API credit with a ChatGPT subscription.

## Supported actions

- `press_back`: Android Back.
- `tap`: tap screen coordinates in physical pixels.
- `swipe` / `scroll`: gesture between screen coordinates.
- `type_text`: set text in the currently focused accessibility input (maximum 500 characters).
- `open_url`: open HTTPS URL only.

The phone executes commands only while the user has manually started the relay service. Do not use remote typing for passwords, OTPs, banking credentials, or other secrets. Review the active screen before sensitive operations.

## Privacy and safety

- Accessibility event text remains on-device and is never sent to the relay.
- The Worker stores queued command payloads and compact execution results in D1.
- HTTPS is required; the API key must remain private and should be rotated if exposed.
- There is no remote shell, arbitrary terminal execution, or automatic root access.
- The user can stop relay polling at any time from the Android app.

## Build

GitHub Actions builds a debug APK using JDK 17, Android SDK 35, Android Gradle Plugin 8.7.3, and Gradle 8.9.
