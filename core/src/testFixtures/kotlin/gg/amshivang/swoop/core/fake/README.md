# core/fake testFixtures

In-memory and loopback fake Muse backend for tests. All tokens are fake.

- `FakeMuse.kt` — in-memory Muse REST API (`/fetch_vms`, `/device_token/refresh`) and Noise endpoint backed by `FakeMuseVm`
- `FakeMuseServer.kt` — serves `FakeMuse` over HTTP and WebSocket (`/v1/noise`) on `127.0.0.1` for socket and emulator tests
- `FakeMuseControl.kt` — `/fake/` JSON control API (`POST /fake/reset`, `GET /fake/registered`, `POST /fake/invoke`) so tests can drive Muse's side
- `FakeMuseMain.kt` — standalone entry point run by `./gradlew :core:fakeMuse` (`FakeMuseMainKt [port] [max-minutes]`)
