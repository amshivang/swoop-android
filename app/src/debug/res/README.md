# Debug resources

Resources included only in debug builds.

- `xml/link_test_network.xml` — keeps cleartext HTTP disabled by default while allowing `127.0.0.1` so emulator tests can talk to the local fake Muse server over `adb reverse`.
