#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")/.."
version="$(sed -n "s/.*versionName = '\([^']*\)'.*/\1/p" app/build.gradle)"
[[ "$version" == "$(plutil -extract CFBundleShortVersionString raw mac-agent/Info.plist)" ]]
[[ -n "$version" ]]
grep -Fq "\"versionName\": \"$version\"" app/build/outputs/apk/personal/output-metadata.json
name="Coredoit-Panel-$version-$(uname -m)"
stage="$(mktemp -d "$PWD/build/package.XXXXXX")"
dest="$stage/$name"
mkdir -p "$dest"
app="build/v$version/Coredoit Mac Agent.app"
cmp mac-agent/Info.plist "$app/Contents/Info.plist"
cmp mac-agent/usb.sh "$app/Contents/Resources/usb.sh"
cmp mac-agent/usage.py "$app/Contents/Resources/usage.py"
code="$(plutil -extract CFBundleVersion raw mac-agent/Info.plist)"
/usr/bin/python3 -I - "$code" "$version" <<'PYCODE'
import json,sys
with open("app/build/outputs/apk/personal/output-metadata.json") as f:
    element=json.load(f)["elements"][0]
if (str(element["versionCode"]),element["versionName"],element["outputFile"])!=(sys.argv[1],sys.argv[2],"app-personal.apk"):
    raise SystemExit("APK version mismatch")
PYCODE
ditto "$app" "$dest/Coredoit Mac Agent.app"
codesign --verify --strict "$dest/Coredoit Mac Agent.app"
cp app/build/outputs/apk/personal/app-personal.apk "$dest/Coredoit-Panel-$version.apk"
cp mac-agent/usage.py "$dest/"
cp mac-agent/usb.sh "$dest/"
cp mac-agent/install.sh "$dest/"
cp mac-agent/START.txt "$dest/"
ditto -c -k --norsrc --keepParent "$dest" "build/$name.zip"
unzip -tq "build/$name.zip"
shasum -a 256 "build/$name.zip"
