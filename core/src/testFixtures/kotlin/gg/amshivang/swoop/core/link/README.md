# core/link testFixtures

Test helpers for exercising gadget links and file uploads.

- `FakeMuseVm.kt` — Muse VM peer that completes the Noise handshake, records incoming control messages, and lets tests respond with control messages or raw frames
- `MultipartUpload.kt` — parses multipart `/fs/upload` form payloads created by `UploadForm` into target path and file bytes
