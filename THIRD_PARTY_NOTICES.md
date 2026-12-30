# Third-party notices

Created: 2026-12-16

Code and data this repository is based on. Swoop for Android is Copyright 2026 Shivang Shukla (amshivang) and
licensed under the Apache License 2.0 ([LICENSE](LICENSE)).

## Muse Gadget SDK (Meta Platforms, Inc., Apache-2.0)

<https://github.com/facebookincubator/muse-gadget-sdk> (commit `6a1630e`).
Copyright (c) Meta Platforms, Inc. and affiliates. The license text is the same Apache License 2.0 as [LICENSE](LICENSE).

Portions of the protocol, gadget link, pairing logic, and 64 × 64 procedural pixel avatar renderer are translated
from the Muse Gadget SDK and modified for Swoop for Android. Each ported file carries a header naming its SDK
sources and stating that it was modified.

| File in this repository | Based on |
|---|---|
| `core/src/main/kotlin/.../muse/MuseNoiseException.kt`, `MuseProto.kt`, `MuseEnvelopes.kt`, `MuseNoiseFrame.kt`, `MuseCipherState.kt`, `MuseNoiseHandshake.kt` | `linux/src/musegadget/noise/`, translated and modified |
| `core/src/main/kotlin/.../muse/MuseTransport.kt`, `MuseControl.kt` | `linux/src/musegadget/noise/` and `link_client.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MuseHosts.kt` | `linux/src/musegadget/server_hosts.py` and `ble_setup.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MusePairingRecord.kt` | `linux/src/musegadget/muse_api.py` and `ble_setup.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MuseBleFraming.kt` | `linux/src/musegadget/ble_framing.py`, translated and modified |
| `core/src/main/kotlin/.../muse/MusePairingSession.kt` | `linux/src/musegadget/pairing.py`, translated and modified |
| `core/src/main/kotlin/.../link/GadgetSession.kt`, `GadgetConnection.kt`, `MuseApi.kt` | `linux/src/musegadget/link_client.py` and `muse_api.py`, translated and modified |
| `core/src/main/kotlin/.../pairing/PairingResponder.kt` | `linux/src/musegadget/ble_setup.py` and `linux/src/musegadget/data/ble_helper.swift` from the unmerged pull request #702 (not in commit `6a1630e`), adapted |
| `avatar/src/main/kotlin/.../MusePixel.kt`, `MusePixelEngine.kt`, `MuseSpeaking.kt` | `esp32/avatar/muse_pixel.c`, `esp32/components/muse/muse_pixel.h`, `esp32/components/muse/muse_speaking.h`, `esp32/components/muse/muse_state.h`, translated to pure Kotlin and modified |
| `core/src/test/kotlin/.../muse/MuseProtocolTest.kt`, `pairing/PairingResponderTest.kt` | The SDK's test vectors `link_pairing_v5.json` and `vm-select-v1.json`, copied |
| `core/src/test/kotlin/.../muse/MuseNoiseXXResponder.kt` | `linux/src/musegadget/noise/`, translated and modified (test only) |

## cacophony test vectors (public domain)

<https://github.com/haskell-cryptography/cacophony>, `vectors/cacophony.txt`, released into the public domain
(The Unlicense). The `Noise_XX_25519_AESGCM_SHA256` entry is copied into
`core/src/test/kotlin/.../muse/NoiseVectorTest.kt`.

## Libraries and fonts fetched or bundled at build time

| Library / Asset | License |
|---|---|
| Bouncy Castle `bcprov-jdk18on` | MIT License |
| kotlinx-coroutines, kotlinx-serialization | Apache-2.0 |
| OkHttp (`okhttp`, `mockwebserver3`) | Apache-2.0 |
| AndroidX / Jetpack Compose / CameraX (`camera-core`, `camera-camera2`, `camera-lifecycle`, `camera-view`) | Apache-2.0 |
| ZXing Core (`com.google.zxing:core`) | Apache-2.0 |
| Google Play services Code Scanner (`com.google.android.gms:play-services-code-scanner`) | Android Software Development Kit License |
| Montserrat font family (`app/src/main/res/font/montserrat_*.ttf`) | SIL Open Font License 1.1 (OFL-1.1) |
| JUnit 4 / JUnit Jupiter (tests only) | Eclipse Public License 2.0 |
| Robolectric (tests only) | MIT License |
| Roborazzi (tests only) | Apache-2.0 |

## Avatar renderer

The `:avatar` module contains a pure-Kotlin port of the Muse Gadget SDK 64 × 64 procedural pixel renderer from
commit `6a1630e38ee1444b648beea70b02a2ef10bc9ac1` under Apache-2.0 (`MusePixelEngine.kt`, `MuseSpeaking.kt`, and
`MusePixel.kt`), with isolated per-renderer engine instances and zero native `.so` or NDK binaries. See
[avatar/README.md](avatar/README.md) and [NOTICE](NOTICE) for attribution.

## Bouncy Castle 1.87

MIT License (https://opensource.org/licenses/MIT)

Copyright (c) 2000-2026 The Legion of the Bouncy Castle Inc. (https://www.bouncycastle.org).
Permission is hereby granted, free of charge, to any person obtaining a copy of this software and
associated documentation files (the "Software"), to deal in the Software without restriction,
including without limitation the rights to use, copy, modify, merge, publish, distribute,
sub license, and/or sell copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions: The above copyright notice and this
permission notice shall be included in all copies or substantial portions of the Software.

**THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT
NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM,
DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT
OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.**
