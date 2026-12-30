# AGENTS.md

Repository guidance for AI coding agents working in `swoop-android`.

## Module boundaries

- `:core` (`core/`): Pure Kotlin/JVM library (`gg.amshivang.swoop.core`). Muse protocol, Noise XX transport, gadget link session, command dispatch, plan parser/executor, pairing logic, and work cues. Test fixtures (`core/src/testFixtures`) provide the standalone fake Muse server.
- `:avatar` (`avatar/`): Android library (`gg.amshivang.swoop.avatar`). Pure-Kotlin 64×64 procedural avatar renderer and pose clock (Compose Foundation only; no NDK or `.so` binaries).
- `:app` (`app/`): Android application (`gg.amshivang.swoop`). Accessibility service, foreground link service, voice recording/TTS, pairing flows (QR, BLE, USB relay, file import), Keystore storage, and Meta Design System Compose UI.
- `mac-relay/`: Standalone macOS Swift CoreBluetooth relay (`Relay.swift`, `Info.plist`, `start.command`) for USB-tethered pairing (`MG-mac` over `localabstract:gg.amshivang.swoop.setup.v1`). Keep `mac-relay/start.command` executable (`100755`).

## Rules and constraints

- **`:core` purity & size**: `core/src/main/kotlin` must not import `android.*` or `androidx.*`, and every `.kt` file under `core/src` must stay `<= 340` lines. Both are enforced by `NoAndroidImportsTest`.
- **SDK 36 pinned dependencies**: `compileSdk = 36`, `targetSdk = 36`, `minSdk = 26`. In `gradle/libs.versions.toml`, `okhttp` (`5.4.0`), `composeBom` (`2026.06.01`), and `activityCompose` (`1.12.4`) are pinned to the newest releases that compile against `android-36`; newer versions require `compileSdk = 37`.
- **R8 keep rules for ML Kit**: `play-services-code-scanner` transitively pulls `firebase-components` `16.1.0`. Keep the rules in `app/proguard-rules.pro` preserving no-arg `<init>()` constructors on `com.google.firebase.components.ComponentRegistrar` implementations and `@androidx.annotation.Keep` `com.google.mlkit.**` classes so `MlKitInitProvider` works in release builds.
- **Robolectric SDK pin**: `app/src/test/resources/robolectric.properties` pins `sdk=35` for `:app:testDebugUnitTest` and Roborazzi screenshot tests.
- **No secrets or sensitive data**: Never commit `local.properties`, signing keystores, SDK tokens (`mgst_...`), pairing records (`*muse-pairing*.json`), pairing QR images, or logs containing screen text, typed text, app names, or coordinates.
- **Device safety**: Run instrumented tests only on an emulator, never on a physical phone from automation.
- **README integrity**: Do not alter release APK SHA-256 checksums or re-add intentionally removed links unless explicitly asked.

## Verification commands

Use `.\gradlew.bat` instead of `./gradlew` on Windows PowerShell.

```sh
# All unit and screenshot tests (:core, :avatar, :app)
./gradlew test

# Full CI check (tests, lint, debug/release APKs, androidTest compilation)
./gradlew test lintDebug :app:assembleDebug :app:assembleRelease :app:compileDebugAndroidTestKotlin --no-daemon

# Fake Muse server for local testing
./gradlew :core:fakeMuse

# Instrumented tests (emulator only)
ANDROID_SERIAL=<emulator> ./gradlew :app:connectedDebugAndroidTest
```
