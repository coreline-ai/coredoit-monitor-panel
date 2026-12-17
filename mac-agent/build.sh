#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
version="$(plutil -extract CFBundleShortVersionString raw mac-agent/Info.plist)"
app="build/v$version/Coredoit Mac Agent.app"
if pgrep -f -x "$PWD/$app/Contents/MacOS/PanelAgent( --settings)?" >/dev/null; then
    echo "Agent is running. Quit this version before rebuilding." >&2
    exit 1
fi
mkdir -p "$app/Contents/MacOS" build/swift-cache
mkdir -p "$app/Contents/Resources"
cp mac-agent/usb.sh mac-agent/usage.py "$app/Contents/Resources/"
cp mac-agent/Info.plist "$app/Contents/"
swiftc -module-cache-path build/swift-cache -target "$(uname -m)-apple-macos13.0" -O mac-agent/Sources/*.swift -o "$app/Contents/MacOS/PanelAgent"
if [[ -n "${DEVELOPER_ID_APPLICATION:-}" ]]; then
    codesign --force --options runtime --timestamp -s "$DEVELOPER_ID_APPLICATION" "$app"
else
    codesign --force -s - "$app"
fi
codesign --verify --strict "$app"
