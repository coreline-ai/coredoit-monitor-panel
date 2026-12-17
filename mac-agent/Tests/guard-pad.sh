#!/bin/bash
set -eu
cd "$(dirname "$0")/../.."
app=build/GuardPadCheck.app/Contents
mkdir -p "$app/MacOS" build/swift-cache
cat > "$app/Info.plist" <<'PLIST'
<plist version="1.0"><dict><key>CFBundleIdentifier</key><string>com.coredoit.guardpadcheck</string><key>CFBundleName</key><string>GuardPadCheck</string><key>CFBundleExecutable</key><string>GuardPadCheck</string><key>CFBundlePackageType</key><string>APPL</string></dict></plist>
PLIST
swiftc -module-cache-path build/swift-cache mac-agent/Tests/GuardPad.swift -o "$app/MacOS/GuardPadCheck"
codesign --force --sign - build/GuardPadCheck.app
