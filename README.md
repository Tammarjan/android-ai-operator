# Android AI Operator

Android-native controls plus an optional Cloudflare relay and short-lived remote Chromium browser. This is a user-started automation bridge, not an unrestricted root shell.

## Current features

- Android Accessibility Service: Back, tap, swipe/scroll, and focused text entry.
- Password/PIN/OTP-like input fields are blocked from remote text entry where Android exposes those field markers.
- HTTPS navigation in the phone's default browser.
- Root diagnostic only; no remote shell or arbitrary root command execution.
- Cloudflare Worker + D1 authenticated command queue.
- Cloudflare Browser Run headless Chromium session with read, navigate, selector click, safe-field typing, navigation keys and scrolling.
- Browser action responses include rendered visible page text; input values and raw HTML are not returned.

## 1. GitHub repository secrets

Open **Settings → Secrets and variables → Actions**. Configure:

- `CLOUDFLARE_ACCOUNT_ID`
- `CLOUDFLARE_API_TOKEN` — the token must include account-level **Workers Scripts: Edit**, **D1: Edit**, and **Browser Rendering: Edit** permissions for the chosen account.
- `OPERATOR_SHARED_KEY` — a separate random key of at least 32 characters. Never reuse the Cloudflare API token.

Generate the shared key privately in Termux:

```sh
openssl rand -hex 32
```

Add that generated value as `OPERATOR_SHARED_KEY`. Do not paste it into chat, source code, GitHub issues, or logs.

## 2. Deploy Cloudflare Worker + D1 + Browser Run

Open GitHub → Actions → **Deploy Cloudflare Operator Relay** → **Run workflow** → select branch `phase-1-android-accessibility`.

The workflow installs `@cloudflare/puppeteer`, creates or reuses the D1 database `android-ai-operator-queue`, applies the schema, sets the shared key, and deploys the Worker with a `BROWSER` binding.

On success, the workflow log shows the Worker HTTPS URL ending in `.workers.dev`.

Cloudflare Browser Run has a free allowance of **10 browser-minutes per day** and up to 3 concurrent browsers on the Free plan. A browser session is kept alive for up to 2 minutes of inactivity in this app; close it when finished to avoid consuming included browser time. Free usage is limited, not an unlimited always-on cloud browser. See Cloudflare Browser Run pricing:
https://developers.cloudflare.com/browser-run/pricing/

## 3. Connect the Android phone

1. Open GitHub → Actions → **Android APK**.
2. Download and extract artifact `android-ai-operator-debug`; install `app-debug.apk`.
3. Enable Android AI Operator under Android Settings → Accessibility.
4. In the app's **Cloudflare connection** section, enter the deployed Worker URL and the same `OPERATOR_SHARED_KEY`.
5. Tap **Save relay settings**, then **Start remote control**.
6. Keep the persistent Android AI Operator notification active. Tap **Stop remote control** to stop polling.

The phone must have internet access and Accessibility enabled. MIUI battery restrictions may stop background work; allow background/autostart and remove battery restrictions for the app if required.

## ChatGPT hybrid manual bridge (works without ChatGPT API)

The Android app now includes **ChatGPT manual command bridge**. This is the practical path for a personal ChatGPT account that cannot directly call this Worker as a custom tool.

1. Open the app you want to operate and take a screenshot.
2. Send that screenshot to ChatGPT with: "Inspect this screen and return exactly one safe Android AI Operator JSON command. Use normalized coordinates 0..10000 based on the screenshot. Do not guess if a target is unclear. Never handle passwords, OTPs, payments, or security settings."
3. Copy the JSON command ChatGPT returns.
4. Open Android AI Operator, paste it into **ChatGPT manual command bridge**, and tap **Execute ChatGPT command**.
5. Return to the target app, take a fresh screenshot, and send it to ChatGPT for the next action.

The app executes one action at a time. Coordinates are normalized from 0 to 10000 so they scale to the phone display. Accessibility must show **CONNECTED**.

Supported command format (paste exactly one JSON object):
```json
{"action":"tap","payload":{"x":5200,"y":6400}}
```
```json
{"action":"swipe","payload":{"x1":5000,"y1":8000,"x2":5000,"y2":2500,"duration_ms":400}}
```
```json
{"action":"press_back","payload":{}}
```
```json
{"action":"open_url","payload":{"url":"https://example.com"}}
```
```json
{"action":"type_text","payload":{"text":"ordinary non-sensitive text"}}
```

Typing is refused when the focused Android field is marked as password or has common password/PIN/OTP/security-code labels. Do not use remote or manual text entry for credentials, payment details, OTPs, private messages, or security prompts. Review every command before executing it. This manual bridge does not send screenshots or accessibility text to Cloudflare; the user chooses what to share with ChatGPT.

**Important:** This is a human-in-the-loop bridge, not continuous autonomous control. The user manually transfers screenshots and commands between ChatGPT and the phone. Direct automatic ChatGPT-to-phone tool calls are not available in a personal Go chat without a supported integration surface.

## 4. Cloud browser REST endpoints

All endpoints except `/health` require:

`Authorization: Bearer OPERATOR_SHARED_KEY`

- `POST /v1/browser/open` with `{"url":"https://example.com"}` starts a remote browser session and returns a session ID plus rendered visible page text.
- `POST /v1/browser/action` with `{"session_id":"...","action":"read"}` reads the active tab.
- `navigate` accepts an HTTPS URL.
- `click` accepts a CSS selector.
- `type` accepts a CSS selector and text, but blocks password/PIN/OTP/card/security-like fields.
- `press` accepts Enter, Escape, Tab, and basic navigation keys.
- `scroll` accepts bounded horizontal/vertical deltas.
- `GET /v1/browser/status` checks the session.
- `POST /v1/browser/close` closes the session.

The browser only opens public HTTPS URLs; local/private network targets are rejected. Rendered page text is returned to the API caller, so do not use it on banking, payment, private messaging, or other sensitive pages. The browser session is separate from the Chrome session on the Android phone.

## 5. ChatGPT integration limitation

`openapi.yaml` documents the API for compatible clients. It does **not** make the ordinary ChatGPT mobile conversation automatically control the phone.

As of December 4, 2026, personal ChatGPT accounts (including Go) cannot create new custom GPTs/Actions. OpenAI documents custom MCP server connections for Business and Enterprise/Edu workspaces; this is not available as a custom connector for a personal Go account. Therefore this project can expose a secured API, but direct tool invocation from this Go chat requires a supported integration surface or an eligible workspace. ChatGPT subscription access does not itself include free API credits.

## Privacy and safety

- Android accessibility event text stays on the phone and is never uploaded by the Android app.
- Worker stores queued Android commands and short execution results in D1.
- Browser visible page text is returned to the authenticated API caller only when a browser read/action is requested.
- Never send passwords, OTPs, payment data, private messages, or other secrets.
- Shared key is a credential. Keep it private and rotate it if exposed.
- No remote root shell, arbitrary terminal commands, or silent bypass of app security controls.

## Build

GitHub Actions builds the Android debug APK with JDK 17, Android SDK 35, Android Gradle Plugin 8.7.3, and Gradle 8.9.
