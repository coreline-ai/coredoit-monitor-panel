#!/bin/bash
# Exercise only the selected tablet's existing Coredoit reverse mapping.
# Does not unplug the cable or invalidate an already open socket.
set -eu
serial=${1:?USB serial required}
server=${2:-5037}
[[ "$server" = 5037 || "$server" = 5041 ]] || exit 2
adb -P "$server" devices -l | awk -v s="$serial" '$1==s && $2=="device" && / usb:/ {found=1} END {exit !found}'
device=(adb -P "$server" -s "$serial" reverse)
route() {
    "${device[@]}" --list | awk '$2=="tcp:47181"{print $3}'
}
for ((i=1;i<=10;i++)); do
    [[ "$(route)" == tcp:47181 ]] || exit 3
    start=$SECONDS
    "${device[@]}" --remove tcp:47181
    while [[ "$(route)" != tcp:47181 ]]; do
        (( SECONDS-start < 20 )) || exit 4
        sleep 0.5
    done
    echo "$i $((SECONDS-start))"
done
