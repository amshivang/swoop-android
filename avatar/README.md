# avatar

Android library module (`gg.amshivang.swoop.avatar`) that renders Swoop's 64x64 floating avatar in pure Kotlin and Jetpack Compose. It does not use the NDK or ship any native `.so` libraries.

## What is inside

- `MusePixel.kt` — pure-Kotlin 64x64 pixel renderer where each `Renderer` keeps its own engine state
- `MusePixelEngine.kt` — rasterizer, palette blending, gaze, and gesture state
- `MuseClock.kt` — frame pacing at 25 frames per second and short hop animation triggers
- `MusePose.kt` — avatar modes (`BOOT`, `IDLE`, `LISTENING`, `THINKING`, `SPEAKING`, `ERROR`, `OFF`) and pose inputs
- `MuseSpeaking.kt` — interruptible speaking choreography driven by time and audio level
- `MuseAvatar.kt` — Compose wrapper that displays the rendered avatar

## Tests

```sh
./gradlew :avatar:test
```
