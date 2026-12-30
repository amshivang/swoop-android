# core testFixtures

Reusable test doubles published by `:core` via Gradle's `java-test-fixtures` plugin. They let `:core` unit tests and `:app` emulator tests exercise real protocol flows without hitting live Muse servers.

- `fake/` — fake Muse cloud, loopback HTTP/WebSocket server, control API, and CLI runner
- `link/` — fake Muse VM link peer and multipart upload parser
- `muse/` — server-side Noise XX handshake responder
