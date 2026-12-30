# Structure

Created: 2026-12-16

| Path | Contents |
|---|---|
| `core/` | Pure Kotlin/JVM module: Muse protocol port, gadget link session, command logic, plan language, cues. Unit-tested with `./gradlew :core:test`; no Android imports |
| `avatar/` | Pure-Kotlin 64 × 64 procedural avatar pixel renderer (`MusePixel`, `MusePixelEngine`, `MuseSpeakingState`), clock, and pose tests — zero NDK or native `.so` libraries |
| `app/` | Android app module: accessibility service, foreground link service, talking, pairing (QR/CameraX/ZXing, BLE, USB, file), notifications, Meta Design System Compose UI |
| `docs/` | Design and reference documents (`DESIGN.md`, `API-REFERENCE.md`) |
| `gradle/` | Version catalog (`libs.versions.toml`) and the Gradle wrapper |
| `README.md` | Overview and build steps |
| `LICENSE` / `NOTICE` | Apache-2.0 text / copyright and Muse Gadget SDK attribution |
| `THIRD_PARTY_NOTICES.md` | Each file ported from the Muse Gadget SDK and its origin; test-vector sources; build-time libraries |
| `core/src/testFixtures/` | Fake Muse REST and WebSocket server (`fake`), Link Control (`link`), Noise responder (`muse`) |
| `app/src/debug/res/xml/` | Debug-only loopback network policy for the link test |
| `mac-relay/` | One-time Mac Bluetooth relay over USB for Muse and Swoop on the same Android phone |
| `app/src/main/kotlin/gg/amshivang/swoop/ui/theme/` | Meta Design System tokens (`MetaPalette`, `MetaType`, `MetaShape`, `SwoopTheme`) and reusable components (`MetaNav`, `MetaComponents`, `MetaCards`, `MetaIcons`) |
| `app/src/test/kotlin/gg/amshivang/swoop/ui/` | Roborazzi captures and Meta UI interaction tests (`SetupShots`, `DetailsShots`, `ThemeShots`, `Shots`) |
| `app/src/test/kotlin/gg/amshivang/swoop/ui/home/` | Home state and main action tests (`HomeModelTest`, `HomeShots`) |
| `app/src/test/resources/robolectric.properties` | Pinned Robolectric SDK configuration (`sdk=35`) for unit & screenshot tests |
