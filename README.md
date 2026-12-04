# Android AI Operator

A free, Android-native automation companion. The current Android APK is the on-device foundation; the Cloudflare relay is a separate, opt-in command transport. It is not yet a complete ChatGPT-connected operator.

## Android Phase 1

- Accessibility service registration and connection status
- Local UI event preview
- User-triggered Back, Home, and Recents actions
- Root diagnostic through Magisk `su`
- GitHub Actions debug APK build

## Cloudflare relay deployment

The workflow `.github/workflows/deploy-cloudflare-relay.yml` provisions a Cloudflare D1 command queue and deploys the Worker.

Required GitHub repository Actions secrets:

- `CLOUDFLARE_ACCOUNT_ID`
- `CLOUDFLARE_API_TOKEN` — token needs Account D1:Edit and Workers Scripts:Edit permissions for the selected account
- `OPERATOR_SHARED_KEY` — a separate random secret of at least 32 characters; do not reuse the Cloudflare API token

Generate a shared key locally in Termux with:

```sh
openssl rand -hex 32
```

Add the generated value as the repository secret `OPERATOR_SHARED_KEY`. Do not paste it into chat, source code, issues, or logs.

Then open GitHub → Actions → **Deploy Cloudflare Operator Relay** → **Run workflow**, and select branch `phase-1-android-accessibility`. On success, the Worker URL will be shown in the deployment log and will end in `.workers.dev`.

The relay API is described in `openapi.yaml`. It supports authenticated command enqueueing, device polling, and result reporting. The Android app does not yet poll this relay, so deployment alone does not remotely control the phone.

## Build Android APK

Open GitHub → Actions → **Android APK**, then download the `android-ai-operator-debug` artifact from a successful run.

## Privacy and safety

- The Phase 1 Android APK does not make network requests or upload screen content.
- Accessibility access must be explicitly enabled by the device owner.
- Root is currently tested only with `su -c id`; the app does not expose a remote root shell.
- The relay accepts only a small action allowlist. Never send passwords, OTPs, payment credentials, private messages, or unrestricted shell commands.
- Treat the shared key like a password. Rotate it immediately if exposed.

## What remains

1. Add secure pairing and a background command poller to the Android app.
2. Add execution and result reporting for the allowlisted actions.
3. Configure a ChatGPT Action (where custom GPT Actions are available) using `openapi.yaml` and the Worker URL. A normal ChatGPT conversation does not automatically gain access to this API.
4. Add user confirmation for sensitive actions.

No paid AI API is required for the relay itself. ChatGPT model/API access is separate; a ChatGPT subscription does not include free API credits.
