#!/bin/bash
set -euo pipefail
if [[ $# != 1 || $1 == -* ]]; then echo 'Usage: mac-agent/usb.sh SERIAL'; exit 2; fi
device=(adb -s "$1")
port=tcp:47181
"${device[@]}" reverse --no-rebind "$port" "$port"
cleanup() {
    if "${device[@]}" reverse --list | awk '$2=="tcp:47181" && $3=="tcp:47181" { ok=1 } END {exit !ok}'; then
        "${device[@]}" reverse --remove "$port"
    fi
}
trap cleanup EXIT
echo 'USB 연결 중 · 종료하려면 Enter'
read -r || true
