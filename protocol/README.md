# Coredoit Companion v1

Mac에서 Android로 보내는 UTF-8 JSON 한 건이 WebSocket 텍스트 프레임 하나에 대응한다. 전송은 WSS, 포트는 47181이다. Bonjour 형식은 `_coredoit._tcp`다. 연결 주소와 서비스 이름은 신원 증명이 아니다.

## 연결 순서

1. 공유 시작 시 Mac은 Keychain에서 인증서와 키를 읽거나 생성한다. USB 전용은 루프백에 한정한다. 로컬 네트워크를 선택하면 LAN 리스너와 Bonjour를 시작한다.
2. 최초 등록에 앞서 Mac에서 120초짜리 초대를 연다. 선택적으로 QR에 `panel1|IPv4|인증서 SHA-256|초대 UUID`를 담는다. QR로 접속하면 인증서 지문을 먼저 검증한다. 수동 등록은 일치 코드 확인 전까지 임시 연결로 취급한다.
3. 서버의 `hello`에는 연결마다 새로 생성한 UUID인 `nonce`가 있다. Android는 Android Keystore의 P-256 키로 UTF-8 문자열 `Panel-v1|인증서 SHA-256 소문자 hex|nonce|공개키`에 SHA256withECDSA 서명을 한다. 공개키는 비압축 X9.63, 서명은 DER이고 둘 다 표준 Base64로 보낸다.
4. `auth`에 `key`, `signature`, `ticket`을 넣는다. 수동 연결이면 ticket은 빈 문자열이다. 미등록 키는 초대 중에 한 건만 승인 대기할 수 있다. 두 화면에서 서명 대상의 SHA-256 앞 12자리(16진수)를 대조한다. 일치하는 경우에만 양쪽에서 승인한다.
5. Mac은 승인된 공개키 하나를 저장하고 `ready`의 `session`에 nonce를 넣는다. Android는 사용자 확인과 ready를 모두 받은 뒤 인증서 지문을 저장한다. 이후에는 인증서와 등록 키 서명을 매번 확인한다. 서버 인증서 오류 시 자동 재시도를 중단한다.
6. 기본 1초마다 [sample](sample.json)을 보낸다. `v`가 다르면 종료하며 추가 필드는 건너뛴다. 누락된 선택 필드는 미지원 또는 수집 대기다. 다른 세션, 같거나 작은 seq는 무시한다. sleep 메시지는 명시적인 Mac 잠자기다. Ping/Pong은 앱 메시지로 처리하지 않는다.

4.3.0 Agent는 `ready.adaptive=true`로 주기 조정 지원을 알린다. 이 경우에만 태블릿은 `probe`에 세션, 단조 시각 token, interval(1·3·5초)을 담는다. Agent는 등록 기기와 세션 검증 후 `echo`에 같은 token과 세션을 반환한다. Bonjour 이름 뒤의 인증서 지문 앞 12자는 재탐색 필터로만 사용하고 전체 인증서 지문을 다시 검증한다.

## 측정 및 조작

| 필드 | 의미 |
| --- | --- |
| time, seq | Unix 밀리초, 연결별 증가 순번. 지연 판정은 수신 기기의 단조 시계 사용 |
| cpu, cores, ram | 전체 CPU·코어별 CPU·물리 메모리 추정 점유율(%) |
| memoryGB, swap, pressure | 메모리 용량(GiB), 사용 스왑(바이트), 지원되는 메모리 압력 |
| down, up | en 계열 인터페이스의 수신·송신 바이트/초. 첫 구간 등은 생략 |
| volumes | 내장·외장 구분, 용량과 여유 바이트. 파일명과 볼륨 이름 제외 |
| thermal, battery, charging, cycles | 시스템 열 상태, 잔량(%), 충전 여부, 충전 사이클 |
| apps, appCPU | 별도 허용된 경우에만 앱 메모리·CPU 상위 목록. 앱 CPU는 한 코어 사용량이 100% |
| performance, efficiency, gpu, gpuLoad | 성능·효율 코어 수, GPU 이름 및 사용률(%) |
| volumes[].disk, read, write | macOS 디스크 식별자 및 디스크 단위 읽기·쓰기 바이트/초 |
| icons, buttons | 승인된 상위 앱 또는 실행 버튼 아이콘. 변경 시 PNG 전달 |
| artist, position, duration | Music 아티스트와 재생 위치·길이(초) |
| title, art | 동의한 Music 재생 정보와 변경된 표지의 축소 JPEG |
| actions | 해당 시점의 조작 ID·이름·그룹. 기본은 빈 배열 |

태블릿은 `command`에 session, 증가하는 id, action, 필요한 경우 정수 value를 담는다. 화면 잠금·잠자기는 태블릿에서 확인한 뒤 confirmed를 보낸다. Mac은 수신 시점의 권한과 지원 목록을 다시 검사한다. 응답 `result`에는 id와 ok가 있다. ok는 요청 처리 여부이며 장치 상태는 다음 표본으로 확인한다. 태블릿은 요청 하나만 대기하며 4초가 지나면 자동 재전송하지 않는다.

Mac 수신 한도는 메시지당 4096바이트이고 Android는 JSON 파싱 전에 192 Ki 문자로 제한한다. 키·서명·초대·실제 명령 기록은 테스트 자료에 포함하지 않는다. 최초 수동 등록에서는 인증서의 자체 서명만으로 상대를 신뢰할 수 없어 양쪽 코드 대조가 필수다.

## 5.0.0 AI 표본

v1 sample의 선택 필드 ai는 공유 동의가 있을 때만 보낸다. 미포함은 비공유 또는 구버전으로 취급하고 AI 이력을 삭제한다. 빈 객체는 첫 수집 대기, error=true는 수집기 실패다. claude, codex, grok 각 항목의 at은 Unix 초다. windows의 minutes는 기간, used는 0~100 백분율, reset은 선택적인 Unix 초다. grok.tokens는 최근 세션 토큰 수다. state는 waiting, missing, old, error 중 하나다. 대화·경로·세션 식별자·계정 식별자·인증 정보를 담지 않는다.

5.0.1에서는 claude.contextTokens가 선택적으로 추가된다. 최근 context_window의 total_input_tokens와 total_output_tokens 합계이며 계정 한도가 없을 때만 태블릿에 표시한다. timeout은 조회 제한 시간이 지나 다음 수집을 기다리는 상태다.
