#!/bin/bash
# One-shot operations are also used by the Mac Agent. Never restart a shared adb server.
set -eu
export PATH="$PATH:$HOME/Library/Android/sdk/platform-tools:$HOME/.local/bin:/opt/homebrew/bin:/usr/local/bin"
command -v adb >/dev/null || { echo 'adb 설치 필요'; exit 1; }
port=tcp:47181
scan() {
    local server
    for server in 5037 5041; do
        # Do not start a second daemon that could claim unrelated devices.
        if [[ "$server" == 5041 ]] && ! nc -z -w 1 127.0.0.1 5041 2>/dev/null; then continue; fi
        adb -P "$server" devices -l 2>/dev/null | awk -v server="$server" '
            $1 ~ /^[[:alnum:]][[:alnum:]_.-]*$/ && / usb:/ {
                model="Android"
                for(i=3;i<=NF;i++) if($i ~ /^model:/) model=substr($i,7)
                print $1,server,$2,model
            }'
    done
}
if [[ "${1:-}" == --scan ]]; then scan; exit; fi
once=false
if [[ "${1:-}" == --ensure ]]; then once=true; shift; fi
if [[ $# != 1 || ! "$1" =~ ^[[:alnum:]][[:alnum:]_.-]*$ ]]; then
    echo 'Usage: usb.sh SERIAL'; exit 2
fi
serial=$1
ensure() {
    local rows server state mapping
    rows=$(scan | awk -v id="$serial" '("x"$1)==("x"id)')
    if [[ -z "$rows" ]]; then echo 'USB 연결 대기 · 케이블 확인'; return 1; fi
    if [[ "$rows" == *$'\n'* ]]; then echo 'USB 기기 중복 · 연결 확인'; return 1; fi
    read -r _ server state _ <<<"$rows"
    case "$state" in
        device) ;;
        unauthorized) echo '태블릿에서 USB 디버깅을 승인하세요'; return 1 ;;
        *) echo 'USB 기기 응답 대기'; return 1 ;;
    esac
    local device=(adb -P "$server" -s "$serial")
    mapping=$("${device[@]}" reverse --list 2>/dev/null) || { echo 'USB 경로 확인 대기'; return 1; }
    mapping=$(awk -v p="$port" '$2==p {print $3}' <<<"$mapping")
    if [[ "$mapping" == "$port" ]]; then echo 'USB 준비됨'; return 0; fi
    if [[ -n "$mapping" ]]; then echo 'USB 포트 사용 중 · 기존 연결 유지'; return 1; fi
    if "${device[@]}" reverse --no-rebind "$port" "$port" >/dev/null 2>&1; then
        echo 'USB 준비됨'; return 0
    fi
    echo 'USB 전달 재시도 중'; return 1
}
if $once; then ensure; exit; fi
echo 'USB 자동 복구 중 · Enter로 검사 종료'
last=''
while true; do
    status=$(ensure || true)
    if [[ "$last" != "$status" ]]; then echo "$status"; last=$status; fi
    if read -r -t 3; then break; else result=$?; fi
    if ((result < 128)); then break; fi
done
