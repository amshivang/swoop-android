#!/bin/bash
# Copyright 2026 Shivang Shukla (amshivang)
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
cd "$(dirname "$0")"
export PATH="$HOME/Library/Android/sdk/platform-tools:/opt/homebrew/bin:/usr/local/bin:$PATH"
serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]]; then
    echo "Enter the USB serial from Android Settings → About phone → Serial number."
    echo "Android の「デバイス情報」でシリアル番号を確認して入力してください。"
    read -r serial
fi
[[ "$serial" =~ ^[A-Za-z0-9._-]+$ ]] || exit 1
if [[ "${1:-}" == --probe && "$serial" != emulator-5556 ]]; then exit 1; fi
if [[ "$(adb -s "$serial" get-state)" != device ]]; then
    echo "Connect USB and authorize this Mac. USB デバッグを許可してください。"
    exit 1
fi
mkdir -p ../build
swiftc Relay.swift -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __info_plist -Xlinker Info.plist -o ../build/SwoopRelay
port=$(adb -s "$serial" forward tcp:0 localabstract:gg.amshivang.swoop.setup.v1)
trap 'adb -s "$serial" forward --remove "tcp:$port" >/dev/null 2>&1 || true' EXIT
echo "Android で「貼り付けて開始」を押し、案内に従って Muse で MG-mac を追加してください。"
../build/SwoopRelay "$port" "${1:-}"
echo "Check Swoop on Android. Android の Swoop で接続を確認してください。"
