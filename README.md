# Android AI Operator

A free, Android-native automation companion. The first milestone provides an on-device Accessibility Service and a basic root diagnostic. It does not connect to a cloud AI or transmit screen content.

## Phase 1 features

- Accessibility service registration and connection status
- Local UI event preview (package name, event type, short visible event text)
- User-triggered Back, Home, and Recents actions
- Root access diagnostic through the Magisk `su` prompt
- GitHub Actions debug APK build

## Build

The workflow in `.github/workflows/android.yml` builds a debug APK with JDK 17, Android SDK 35, Android Gradle Plugin 8.7.3, and Gradle 8.9.

Open the repository's **Actions** tab, select **Android APK**, and download the `android-ai-operator-debug` artifact from a successful run.

## Install and enable

1. Install `app-debug.apk` on the Android device.
2. Open **Android AI Operator**.
3. Tap **Enable Accessibility Service**.
4. In Android Settings > Accessibility > Downloaded apps, enable **Android AI Operator**.
5. Return to the app and tap **Refresh service status**.
6. Tap **Test root access** and approve the Magisk prompt if shown.

## Privacy and safety

- Phase 1 does not make network requests and does not upload screen content.
- Accessibility access is explicit and must be enabled by the device owner in Android Settings.
- Root is only tested with `su -c id`; this milestone does not expose a remote shell.
- Do not use this app to collect passwords, OTPs, private messages, or bypass app security controls.

## Roadmap

1. On-device accessibility foundation (current)
2. Explicitly paired local command queue with authentication and a strict action allowlist
3. Optional Cloudflare relay with encrypted pairing and revocation
4. Browser workflows with user confirmation for sensitive actions

Cloud AI inference is not included. No paid AI API is required for the current milestone.
