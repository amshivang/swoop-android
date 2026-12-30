# mac-relay

A small macOS Swift tool that advertises `MG-mac` over your Mac's Bluetooth LE and relays pairing packets over USB (`adb forward`) to Swoop on your Android phone. Use it if your phone does not pair directly over BLE.

## Files

- `Relay.swift` — CoreBluetooth peripheral advertising `MG-mac` and TCP socket relay (`--probe` runs a framing check)
- `Info.plist` — embedded bundle metadata and Bluetooth usage description
- `start.command` — compiles `Relay.swift` to `build/SwoopRelay`, forwards `localabstract:gg.amshivang.swoop.setup.v1`, and runs the relay

## Usage

Requires macOS with Bluetooth, Xcode Command Line Tools (`swiftc`), and `adb`.

1. Connect the Android phone over USB and authorize USB debugging.
2. Run (if `ANDROID_SERIAL` is omitted, `start.command` prompts for it):

```sh
ANDROID_SERIAL=<your-serial> ./start.command
```

3. In Swoop on Android, start USB relay pairing and add `MG-mac` in the Muse app while keeping USB connected.
