#!/bin/bash
# Copyright 2026 Shivang Shukla (amshivang)
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
cd "$(dirname "$0")"
export PATH="$HOME/Library/Android/sdk/platform-tools:/opt/homebrew/bin:/usr/local/bin:$PATH"
serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]]; then
    echo "Enter the USB serial from Android Settings → About phone → Serial number."
    read -r serial
fi
[[ "$serial" =~ ^[A-Za-z0-9._-]+$ ]] || exit 1
if [[ "${1:-}" == --probe && "$serial" != emulator-5556 ]]; then exit 1; fi
if [[ "$(adb -s "$serial" get-state)" != device ]]; then
    echo "Connect USB, enable USB debugging, and authorize this Mac."
    exit 1
fi
mkdir -p ../build
swiftc Relay.swift -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __info_plist -Xlinker Info.plist -o ../build/SwoopRelay
port=$(adb -s "$serial" forward tcp:0 localabstract:gg.amshivang.swoop.setup.v1)
trap 'adb -s "$serial" forward --remove "tcp:$port" >/dev/null 2>&1 || true' EXIT
echo "In Swoop on Android, tap \"Start with Mac\" (or \"Paste and start\"), then follow the prompt to add MG-mac in Muse."
../build/SwoopRelay "$port" "${1:-}"
echo "Check Swoop on Android to confirm the connection."
