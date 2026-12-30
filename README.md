# Swoop for Android

An Android app that lets you talk to Muse and have Muse operate your phone through an Accessibility Service. It connects directly to your own Muse VM as a gadget using the Muse Gadget SDK protocol (Noise XX over WebSocket).

Swoop has no server of its own. Voice, screen trees, and screenshots go only to your Muse VM when you use it. Pairing credentials stay on the phone.

## What it does

- Connects to your Muse VM as the `swoop-android` gadget and exposes `phone.*` tools
- Reads the screen tree, captures screenshots, taps, scrolls, types, and launches apps through Android Accessibility (no root, no external HID hardware, no OCR)
- Provides a 64x64 floating avatar rendered in pure Kotlin, with optional spoken replies after each voice turn
- Stops automatically when PayPay opens and posts a notification to turn Accessibility back on after payment
- Lets you pause access from Home and block specific apps under the Privacy tab

## How it is built

- `app/` — Android app (`gg.amshivang.swoop`): Jetpack Compose UI, Accessibility Service, link service, voice controls, and pairing flows
- `core/` — Pure Kotlin/JVM library: Muse protocol, Noise XX transport, gadget link session, command dispatch, and plan execution (no Android imports)
- `avatar/` — Pure-Kotlin 64x64 procedural avatar renderer and pose clock (no NDK or native `.so` libraries)
- `mac-relay/` — Small macOS Swift Bluetooth LE relay for USB-tethered pairing

Requires Android 8.0 (API 26) or newer. Built against Android SDK 36 (`compileSdk = 36`, `targetSdk = 36`).

## Install

Download `swoop-android-v1.0.0.apk` and `SHA256SUMS.txt` from [Releases](https://github.com/amshivang/swoop-android/releases) (`v1.0.0`, debug-signed for sideloading).

Verify the checksum before installing:

```sh
sha256sum -c SHA256SUMS.txt
```

Expected SHA-256 for `swoop-android-v1.0.0.apk`:

```sh
4e73fd988bc7427a608913e1057a40db605244a3d20dd6555549973991c19b49
```

Install over ADB if you prefer:

```sh
adb install swoop-android-v1.0.0.apk
```

On Android 13 and newer, sideloaded apps have restricted Accessibility settings by default. If the Swoop toggle is greyed out in Accessibility settings:

1. Open Settings -> Apps -> Swoop.
2. Open the top-right menu and choose "Allow restricted settings".
3. Return to Settings -> Accessibility and enable Swoop.

## Setup

On first launch, Swoop walks through nine short steps: Welcome, Disclosure (consent is required before opening system settings), Accessibility, Microphone, Notifications, Battery, Pairing, Shortcut button, and Start.

After setup, the Home screen shows current link status, a floating avatar toggle, a pause/resume switch, and the last conversation. Open the details screen for three tabs:

- **Overview** — connection status, spoken replies, floating avatar, new voice chat, and forgetting the current pairing
- **Diagnostics** — capability checks (Accessibility, screenshots, IME typing, pure-Kotlin 64x64 avatar engine, display metrics) and an interactive tap and type self-test
- **Privacy** — search installed apps and manage blocked apps

## Pair with Muse

Pick whichever method fits your setup:

- **Swoop Muse Pair QR ([Windows — Swoop Muse Pair](https://github.com/amshivang/swoop-android/releases/download/v1.0.0/Swoop-Muse-Pair.exe), [original Windows](https://museearth.ai/download/muse-pair-windows), or [macOS](https://museearth.ai/download/muse-pair))** — on Windows, download `Swoop-Muse-Pair.exe` from [Releases](https://github.com/amshivang/swoop-android/releases/tag/v1.0.0) (see [Swoop Muse Pair (Windows)](#swoop-muse-pair-windows) below for what it does and the SmartScreen warning). On macOS, download `Muse-Pair-macOS.dmg`. Enter your SDK token (`mgst_...`) from [gadgets.muse.ai](https://gadgets.muse.ai/settings/sdk-tokens), add the gadget in Muse, and scan the QR code. Swoop tries the Google Play Services barcode scanner first and falls back to a built-in CameraX + ZXing scanner when Play Services is unavailable. You can also pick a QR image or paste the QR JSON payload directly.
- **Mac USB relay** — connect the phone over USB and run `mac-relay/start.command` on a Mac with Bluetooth so the Mac advertises `MG-mac` on the phone's behalf.
- **Bluetooth LE (second device)** — paste your SDK token (`mgst_...`), allow Nearby devices, and add the gadget from Muse on another phone or tablet.
- **Pairing JSON file** — import an existing pairing JSON record directly.

Treat pairing QR codes and JSON payloads as account credentials. Do not share them.

## Swoop Muse Pair (Windows)

`Swoop-Muse-Pair.exe` is an English, Meta-styled build of the Windows Muse Pair helper made for pairing Swoop Android over Bluetooth LE. The original `MuseEarthPair.exe` ships with a Japanese UI and a MuseEarth option; this build translates the UI to English, removes the MuseEarth option and prompt line, and keeps the pairing flow focused directly on MuseDive/Swoop.

### What it does

- Takes your free Muse SDK token (`mgst_...`) from [gadgets.muse.ai](https://gadgets.muse.ai/settings/sdk-tokens)
- Temporarily renames your Windows PC's Bluetooth adapter so the official Muse mobile app (iPhone / Android) can discover it as a gadget
- Guides you step by step inside the Muse app (`Settings -> Devices -> Developer Mode -> Allow Community Devices`, then tap `Use current connection` on the Wi-Fi screen)
- Generates a pairing QR code on your PC screen for Swoop Android to scan
- Automatically restores your PC's original Bluetooth name when pairing finishes or when you close the window

### Download

Download [Swoop-Muse-Pair.exe](https://github.com/amshivang/swoop-android/releases/download/v1.0.0/Swoop-Muse-Pair.exe) from [Releases (`v1.0.0`)](https://github.com/amshivang/swoop-android/releases/tag/v1.0.0).

Verify the checksum on Windows PowerShell before running:

```powershell
certutil -hashfile Swoop-Muse-Pair.exe SHA256
```

Expected SHA-256 for `Swoop-Muse-Pair.exe`:

```sh
35d2021dce0a0555062c30d26cbd584b163b4282da7efe68d4d3bc34a68bf9ec
```

### Windows warnings when running it

Because `Swoop-Muse-Pair.exe` is unsigned (same as the original `MuseEarthPair.exe`), Windows will show two standard prompts:

1. **Windows Defender SmartScreen (`"Windows protected your PC"`)** — click **More info**, then click **Run anyway**.
2. **User Account Control (UAC, publisher shown as `Unknown`)** — shown during pairing so Windows allows temporarily changing your PC's Bluetooth name. Click **Yes** to continue. Bluetooth mice or headphones may disconnect for a few seconds and reconnect automatically; your original Bluetooth name is restored when pairing ends or the window closes.

Only download `Swoop-Muse-Pair.exe` from this repository's official Releases page.

### How to use it

1. Run `Swoop-Muse-Pair.exe` (click **More info** -> **Run anyway** on SmartScreen if prompted).
2. Click **Get SDK Token (Free)** to copy your `mgst_...` token from [gadgets.muse.ai](https://gadgets.muse.ai/settings/sdk-tokens), paste it into the box, and click **Start Pairing**.
3. Follow the on-screen steps in the official Muse app on your phone (choose **Use current connection** on the Wi-Fi screen).
4. Once the QR code appears, scan it inside Swoop Android.

## Build from source

Requirements:

- JDK 17
- Android SDK with platform `android-36` (`ANDROID_HOME` set, or `sdk.dir` in `local.properties`)
- No NDK or C++ toolchain is needed

```sh
git clone https://github.com/amshivang/swoop-android.git
cd swoop-android
./gradlew :app:assembleDebug
```

On Windows PowerShell, use `.\gradlew.bat` instead of `./gradlew`.

Debug APKs are written to `app/build/outputs/apk/debug/app-debug.apk`. Release builds run R8 minification (`./gradlew :app:assembleRelease`) and require your own signing config.

## Tests

Run all unit and screenshot tests across `:core`, `:avatar`, and `:app` (278 tests total):

```sh
./gradlew test
```

Run lint checks:

```sh
./gradlew lintDebug
```

Instrumented emulator tests live in `app/src/androidTest/`. They use the standalone test server in `:core` (`./gradlew :core:fakeMuse`).

## Docs

- [docs/README.md](docs/README.md) — documentation index
- [docs/STRUCTURE.md](docs/STRUCTURE.md) — repository layout
- [docs/API-REFERENCE.md](docs/API-REFERENCE.md) — tools Swoop registers with Muse

## License

Apache License 2.0. See [LICENSE](LICENSE), [NOTICE](NOTICE), and [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Support

If Swoop is useful to you, you can support my work on [Buy Me a Coffee](https://buymeacoffee.com/amshivang).
