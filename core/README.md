# core

Pure Kotlin/JVM module containing Swoop's protocol, session, command, pairing, cue, and plan logic. It has no Android dependencies (`NoAndroidImportsTest` enforces this).

## Packages

- `command/` — phone action definitions, screen item parsing, scrolling, text typing, command gate, trace log, and dispatcher
- `cue/` — work cue and finish notice state
- `link/` — Muse REST API, endpoints, Noise gadget connection/session, registered `phone.*` tools, uploads, and voice turns
- `muse/` — Muse Gadget SDK protocol port: BLE framing, Noise XX handshake and cipher state, protobuf/JSON envelopes, pairing records, and transport
- `pairing/` — pairing file import, validation checks, BLE responder, and Mac USB relay framing
- `plan/` — step plan model, parser, executor, and run report

It also publishes `testFixtures` with an in-memory and loopback fake Muse server used by `:core` tests and `:app` emulator tests.

## Commands

```sh
./gradlew :core:test
./gradlew :core:fakeMuse
```

`fakeMuse` starts `FakeMuseServer` on `127.0.0.1:18556` and prints `FAKE_MUSE_READY port=18556`.
