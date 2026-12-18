#!/bin/bash
# Install for the current GUI user. No root daemon and no automatic input grants.
set -euo pipefail
cd "$(dirname "$0")"
name="Coredoit Mac Agent.app"
app="/Applications/$name"
label=com.coredoit.panel.agent.recovery
domain="gui/$(id -u)"
target="$domain/$label"
dir="$HOME/Library/LaunchAgents"
plist="$dir/$label.plist"
exe="$app/Contents/MacOS/PanelAgent"
check() {
    [[ -d "$1" && ! -L "$1" && -x "$1/Contents/MacOS/PanelAgent" ]]
    [[ "$(plutil -extract CFBundleIdentifier raw "$1/Contents/Info.plist")" == com.coredoit.panel.agent ]]
    codesign --verify --strict "$1"
}
case "${1:---install}" in
    --install)
        src="$PWD/$name"
        if [[ ! -d "$src" ]]; then
            version=$(plutil -extract CFBundleShortVersionString raw Info.plist)
            src="$PWD/../build/v$version/$name"
        fi
        check "$src"
        [[ -w /Applications && ! -L "$app" ]] || { echo "Check /Applications permissions and destination"; exit 1; }
        if pgrep -x PanelAgent >/dev/null; then echo 'Quit Coredoit Mac Agent first.'; exit 1; fi
        stage=$(mktemp -d "/Applications/.coredoit.XXXXXX")
        ditto "$src" "$stage/$name"
        check "$stage/$name"
        if [[ -e "$app" ]]; then
            check "$app"
            backup="$HOME/Library/Application Support/Coredoit Panel/Backups"
            mkdir -p "$backup"
            previous=$(mktemp -d "$backup/previous.XXXXXX")
            mv "$app" "$previous/$name"
            echo "Previous app: $previous/$name"
        fi
        if ! mv "$stage/$name" "$app"; then
            if [[ -n "${previous:-}" ]]; then mv "$previous/$name" "$app"; fi
            exit 1
        fi
        rmdir "$stage"
        check "$app"
        echo "Installed: $app"
        echo "Optional login and crash recovery: bash install.sh --enable"
        ;;
    --enable)
        check "$app"
        if launchctl print "$target" >/dev/null 2>&1; then
            launchctl kickstart "$target"
            exit
        fi
        if pgrep -x PanelAgent >/dev/null; then echo 'Quit Coredoit Mac Agent first.'; exit 1; fi
        mkdir -p "$dir"
        umask 077
        tmp=$(mktemp "$dir/.coredoit.XXXXXX")
        cat >"$tmp" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>Label</key><string>$label</string>
<key>ProgramArguments</key><array><string>$exe</string><string>--supervised</string></array>
<key>LimitLoadToSessionType</key><string>Aqua</string>
<key>RunAtLoad</key><true/>
<key>KeepAlive</key><dict><key>SuccessfulExit</key><false/></dict>
<key>ThrottleInterval</key><integer>15</integer>
</dict></plist>
PLIST
        plutil -lint "$tmp"
        mv "$tmp" "$plist"
        launchctl enable "$target"
        launchctl bootstrap "$domain" "$plist"
        ;;
    --disable)
        if launchctl print "$target" >/dev/null 2>&1; then launchctl bootout "$target"; fi
        if [[ -f "$plist" ]]; then mv "$plist" "$plist.disabled"; fi
        ;;
    --status)
        check "$app"
        launchctl print "$target" | grep -E 'state =|pid =|runs =|last exit|program ='
        ;;
    *) echo "Usage: bash install.sh [--install|--enable|--disable|--status]"; exit 2 ;;
esac
