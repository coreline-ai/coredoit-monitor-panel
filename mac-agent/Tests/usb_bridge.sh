#!/bin/bash
set -eu
cd "$(dirname "$0")/../.."
tmp=$(mktemp -d)
trap 'rm -f "$tmp/adb" "$tmp/nc" "$tmp/log"; rmdir "$tmp"' EXIT
export PATH="$tmp:$PATH" LOG="$tmp/log"
cat >"$tmp/adb" <<'MOCK'
#!/bin/bash
if [[ "$3" == devices ]]; then
    echo "other device usb:2 model:Other"
    echo "wifi:1234 device model:Wifi"
    if [[ "$2" == 5041 && "$STATE" != missing ]]; then echo "tab $STATE usb:1 model:Tablet"; fi
    exit 0
fi
echo "$*" >> "$LOG"
[[ "$2 $3 $4" == "5041 -s tab" ]] || exit 4
if [[ "$6" == --list ]]; then
    [[ -z "$MAP" ]] || echo "UsbFfs tcp:47181 $MAP"
    exit 0
fi
[[ "$6 $7 $8" == "--no-rebind tcp:47181 tcp:47181" ]]
MOCK
printf '#!/bin/bash\nexit 0\n' >"$tmp/nc"
chmod +x "$tmp/adb" "$tmp/nc"
export STATE=device MAP=tcp:47181
test "$(bash mac-agent/usb.sh --ensure tab)" = "USB 준비됨"
test "$(wc -l <"$LOG")" -eq 1
MAP=tcp:42
if bash mac-agent/usb.sh --ensure tab; then exit 1; fi
MAP=''
for STATE in missing unauthorized offline; do
    if bash mac-agent/usb.sh --ensure tab; then exit 1; fi
done
STATE=device
bash mac-agent/usb.sh --ensure tab
test "$(grep -c -- --no-rebind "$LOG")" -eq 1
! grep -Eq 'remove|other|kill-server' "$LOG"
echo 'USB target isolation, recovery, permission and conflict checks passed'
