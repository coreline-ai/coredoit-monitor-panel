#!/bin/bash
# Usage: mac-agent/soak.sh SERIAL [duration_seconds [interval_seconds]]
# Passive sampling only. Keep the selected tablet connected via adb.
set -eu
cd "$(dirname "$0")/.."
serial=${1:?Specify tablet serial}
duration=${2:-28800}
period=${3:-60}
[[ "$serial" != -* && "$duration" =~ ^[0-9]+$ && "$period" =~ ^[1-9][0-9]*$ ]] || exit 2
server=${ADB_SERVER_PORT:-5037}
[[ "$server" == 5037 || "$server" == 5041 ]] || exit 2
device=(adb -P "$server" -s "$serial")
[[ "$("${device[@]}" get-state)" == device ]] || exit 3
mkdir -p build
report=$(mktemp "$PWD/build/mac-soak.XXXXXX")
echo "$report"
echo 'elapsed_s,agent_pid,agent_rss_kib,tcp_established,tablet_pss_kib,battery_pct,temp_tenths_c,charging_source' > "$report"
SECONDS=0
while true; do
    elapsed=$SECONDS
    pid=$(pgrep -x PanelAgent | head -1)
    rss=""
    tcp=0
    if [[ -n "$pid" ]]; then
        rss=$(ps -p "$pid" -o rss= | tr -d ' ')
        # Network.framework flows may be absent from lsof even when live.
        tcp=$(netstat -anv -p tcp | awk -v pid="$pid" '
            $1 ~ /^tcp/ {seen=1}
            $4 ~ /[.]47181$/ && $6=="ESTABLISHED" && $0 ~ ("PanelAgent:" pid "([^0-9]|$)") {live=1}
            END {if(seen) print live+0}')
    fi
    mem=$("${device[@]}" shell dumpsys meminfo com.coredoit.panel 2>/dev/null | awk '/TOTAL PSS:/{print $3;exit}')
    battery=$("${device[@]}" shell dumpsys battery 2>/dev/null | awk '/ level:/{l=$2} / temperature:/{t=$2} /powered: true/{p=$1} END{print l "," t "," p}')
    echo "$elapsed,$pid,$rss,$tcp,$mem,$battery" >> "$report"
    if ((elapsed>=duration)); then break; fi
    delay=$((duration-SECONDS))
    if ((delay>period)); then delay=$((period-(SECONDS-elapsed))); fi
    if ((delay>0)); then sleep "$delay"; fi
done
