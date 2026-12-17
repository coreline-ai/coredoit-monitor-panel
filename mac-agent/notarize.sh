#!/bin/bash
# No submission unless --submit and an explicit Keychain profile are supplied.
set -euo pipefail
cd "$(dirname "$0")/.."
version="$(plutil -extract CFBundleShortVersionString raw mac-agent/Info.plist)"
app="build/v$version/Coredoit Mac Agent.app"
codesign --verify --strict "$app"
cmp mac-agent/Info.plist "$app/Contents/Info.plist"
cmp mac-agent/usb.sh "$app/Contents/Resources/usb.sh"
cmp mac-agent/usage.py "$app/Contents/Resources/usage.py"
xcrun --find notarytool >/dev/null
xcrun --find stapler >/dev/null
identities="$(security find-identity -v -p codesigning)"
if ! grep -q '"Developer ID Application:' <<< "$identities"; then
    echo "Developer ID Application certificate unavailable. No upload." >&2
    exit 3
fi
if [[ "${1:-}" == --check ]]; then
    echo "Local signing tools and identity available. No upload."
    exit 0
fi
if [[ $# != 3 || $1 != --submit || ! $2 =~ ^[A-Fa-f0-9]{40}$ || -z "$3" ]]; then
    echo 'Usage: notarize.sh --check | --submit SIGNING_SHA1 KEYCHAIN_PROFILE' >&2
    exit 2
fi
grep -Fi "$2" <<< "$identities" | grep -q '"Developer ID Application:'
stage="$(mktemp -d "$PWD/build/notary.XXXXXX")"
target="$stage/Coredoit Mac Agent.app"
ditto "$app" "$target"
codesign --force --timestamp --options runtime --sign "$2" "$target"
codesign --verify --strict "$target"
ditto -c -k --keepParent "$target" "$stage/upload.zip"
xcrun notarytool submit "$stage/upload.zip" --keychain-profile "$3" --wait
xcrun stapler staple "$target"
xcrun stapler validate "$target"
spctl --assess --type execute "$target"
ditto -c -k --keepParent "$target" "$stage/Coredoit-Mac-$version.zip"
echo "$stage/Coredoit-Mac-$version.zip"
