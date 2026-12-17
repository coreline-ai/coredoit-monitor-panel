#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
bash mac-agent/Tests/usb_bridge.sh
/usr/bin/python3 -I mac-agent/Tests/usage_test.py
/usr/bin/python3 -I mac-agent/Tests/soak_test.py
mkdir -p build/swift-cache
sources=()
for f in mac-agent/Sources/*.swift; do
    if [[ "$f" != */PanelAgent.swift ]]; then sources+=("$f"); fi
done
test=main
if [[ "${1:-}" == usb ]]; then test=USB; fi
swiftc -module-cache-path build/swift-cache -target "$(uname -m)-apple-macos13.0" "${sources[@]}" "mac-agent/Tests/$test.swift" -o "build/test-$test"
"build/test-$test" "${@:2}"
