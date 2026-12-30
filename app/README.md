# app

The Android application module (`gg.amshivang.swoop`), built with Jetpack Compose, Material 3, and Android SDK 36 (`minSdk = 26`). It wires `:core` and `:avatar` into the foreground link service, Accessibility Service, voice controls, pairing screens, and UI.

## What is inside

- `src/main/kotlin/gg/amshivang/swoop/a11y/` — Accessibility Service, screen tree reader, gesture driver, screenshotter, text entry, floating cursor, and automatic PayPay stop
- `src/main/kotlin/gg/amshivang/swoop/link/` — foreground link service, OkHttp transport, and local pairing storage
- `src/main/kotlin/gg/amshivang/swoop/pairing/` — BLE peripheral pairing, Mac USB relay pipe, QR image decoder, and JSON pairing import
- `src/main/kotlin/gg/amshivang/swoop/talk/` — voice recording, reply speech, Quick Settings tile, and talk trigger
- `src/main/kotlin/gg/amshivang/swoop/cue/` — notifications, tones, and work status cues
- `src/main/kotlin/gg/amshivang/swoop/ui/` — onboarding, Home screen, Details tabs (Overview, Diagnostics, Privacy), QR scanners (Play Services + CameraX/ZXing), and manual pairing
- `src/debug/` — test target activity and localhost cleartext network config for debug builds only
- `src/test/` — JVM unit tests and Robolectric/Roborazzi screenshot tests
- `src/androidTest/` — instrumented tests for Accessibility commands, cursor, link round-trips, and Mac relay

## Commands

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
./gradlew :app:compileDebugAndroidTestKotlin
./gradlew :app:lintDebug
```

Release builds enable R8 minification using `proguard-rules.pro`, which keeps ML Kit and Firebase `ComponentRegistrar` constructors required by `play-services-code-scanner`.
