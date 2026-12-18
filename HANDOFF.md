# Coredoit Panel 개발 인수인계

2026-12-17 · Android 6.2.4(32) · Mac Agent 6.2.4 · [내부 설치와 복구 검사](docs/remote-pad/verification-624.md)

집에서 쓰지 않던 Android 태블릿을 다시 활용하는 프로젝트다. 태블릿만으로 시계, 액자, 음악 재생, 기기 상태 표시와 분석을 사용할 수 있다. Mac Companion은 선택 기능이다. [README](README.md)에서 실제 화면을, [사용 가이드](docs/guide.md)에서 기능별 조작을 확인할 수 있다.

## 새 Mac에서 먼저 할 일

1. 아래 절차로 클론하고 Android와 Mac의 테스트 및 빌드를 먼저 실행한다. 이 단계는 태블릿 연결이나 기존 등록 해제가 필요 없다.
2. 기존 태블릿에 설치할 계획이면 **서명 키부터 비교**한다. Mac 연결만 시험하려면 태블릿에 이미 설치된 6.2.3을 그대로 사용할 수 있다.
3. 개발용 Mac만 바꾸는 경우 기존 Mac의 페어링을 유지한다. 태블릿이 실제로 제어할 Mac까지 바꿀 때만 새로 등록한다.
4. 먼저 [남은 검증](#남은-검증)에서 한 작업을 고른다. 한글·멀티터치 검사는 사용자가 직접 조작할 수 있을 때 진행한다.

### 저장소 받기

```bash
git clone --branch main https://github.com/coreline-ai/coredoit-monitor-panel.git
cd coredoit-monitor-panel
git status -sb
git log -3 --oneline
git remote -v
```

이미 클론했다면 변경 사항을 확인한 뒤 깨끗한 작업 트리에서 `git switch main`과 `git pull --ff-only origin main`을 실행한다. 이전 Mac의 경로를 재현할 필요는 없다. 이후 명령은 저장소 루트에서 실행한다.

| 기준 커밋 | 내용 |
| --- | --- |
| [9165e04](https://github.com/coreline-ai/coredoit-monitor-panel/commit/9165e04947c24e730a674ffffeee903958d396e7) | 인터랙티브 소개 페이지와 디자인 문서 |
| [c09324d](https://github.com/coreline-ai/coredoit-monitor-panel/commit/c09324d20c9bfc0d300c913404ba18b37fcc763d) | 6.2.3 USB·Wi-Fi 자동 전환, 설정, 검사 기록 |
| [b30bf27](https://github.com/coreline-ai/coredoit-monitor-panel/commit/b30bf274e16bb3a5f05c766e03d2e0d1526983da) | 6.2.2 단축 안정성 측정 결과 |

위 커밋은 이 문서를 작성한 시점의 기능 기준이다. 최신 작업은 `git log`로 확인한다. [dev-plan](dev-plan/)의 과거 계획과 버전별 문서에 남은 경로는 해당 시점의 기록이다.

### 개발 환경과 첫 빌드

- **Android** · JDK 17 또는 21, Android SDK Platform 36, Build-Tools, Platform-Tools를 준비한다. [앱 빌드 설정](app/build.gradle)은 최소 API 29, 대상 API 36, JVM 17이다. Gradle 8.13 Wrapper가 포함돼 있다. 최초 빌드에는 의존성을 내려받을 네트워크가 필요하다.
- **Mac** · macOS 13 이상, Xcode와 명령줄 도구, Swift 컴파일러, Python 3을 준비한다. Agent는 빌드하는 Mac의 CPU 아키텍처로 만들어진다. 기존 실기 검증은 Apple Silicon에서 진행했다.
- **웹** · [web/README.md](web/README.md)를 참고한다. 정적 HTML·CSS·JavaScript로 구성돼 있어 npm 설치가 필요 없다.

```bash
# SDK 위치가 다르면 실제 설치 경로를 사용한다. JDK 21 사용 시 17을 21로 바꾼다.
export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
java -version
adb version
xcrun --find swiftc
/usr/bin/python3 --version
./gradlew --version
./gradlew :app:testDebugUnitTest :app:assemblePersonal :app:lintPersonal
bash mac-agent/test.sh
bash mac-agent/build.sh
bash mac-agent/package.sh
```

| 결과물 | 위치와 확인법 |
| --- | --- |
| 개인용 APK | `app/build/outputs/apk/personal/app-personal.apk` |
| Android 결과 | `app/build/reports/tests/testDebugUnitTest/index.html`, `app/build/reports/lint-results-personal.html` |
| Mac 앱 | `build/v6.2.4/Coredoit Mac Agent.app` · 같은 경로의 앱이 실행 중이면 빌드 전에 종료한다. |
| 개인용 ZIP | `build/Coredoit-Panel-6.2.4-<아키텍처>.zip` · 패키지 스크립트가 버전, 서명, 압축 무결성을 검사하고 SHA-256을 출력한다. |

빌드 결과물은 Git에 포함되지 않는다. 로컬 서명 앱은 Apple 공증을 받지 않았다. 준비 상태만 확인할 때는 `bash mac-agent/notarize.sh --check`를 사용한다. 기존 Mac에서는 Developer ID Application 인증서가 없어 제출하지 않았다.

## 태블릿 데이터와 등록 정보 보존

### Android 업데이트

`personal`과 `debug`는 패키지명 `com.coredoit.panel`과 로컬 디버그 서명을 사용한다. 새 Mac에서 자동 생성된 키는 기존 키와 다를 수 있다. 기존 Mac과 새 Mac에서 각각 `./gradlew :app:signingReport`를 실행하고 **personal 변형의 인증서 SHA-256**을 비교한다. 원본 APK가 있다면 Android Build-Tools의 `apksigner verify --print-certs`로 실제 서명도 확인한다.

- 서명이 다르거나 확인할 수 없으면 기존 설치를 유지한다. 기존 서명 환경에서 APK를 빌드하거나, 소유자가 보관한 서명 키를 안전한 별도 경로로 이전해 확인한다. 기본 키 위치는 보통 `~/.android/debug.keystore`다. 새 Mac에 다른 프로젝트용 키가 있다면 덮어쓰지 않는다.
- `INSTALL_FAILED_UPDATE_INCOMPATIBLE`이 발생해도 앱 제거 또는 데이터 초기화를 하지 않는다. 분석 기록, 갤러리 선택, 미디어 접근 권한, Mac 등록 정보가 사라질 수 있다.
- 서명이 일치하고 설치 버전도 호환될 때만 다음 명령을 사용한다. 태블릿에서 새 Mac의 USB 디버깅 요청을 직접 확인한다.

```bash
adb devices -l
SERIAL='대상_태블릿_일련번호'
adb -s "$SERIAL" install -r app/build/outputs/apk/personal/app-personal.apk
adb -s "$SERIAL" shell am start -n com.coredoit.panel/.MainActivity
```

기본 ADB 서버는 5037이다. 이전 환경에서는 5041도 사용했다. 이미 실행 중인 보조 서버에 기기가 붙어 있다면 `adb -P 5041 devices -l`로 확인하고 해당 명령에만 `-P 5041`을 지정한다.

### Mac 연결 대상 변경

Android 앱 서명 키, 태블릿의 Android Keystore 등록 키, Mac 키체인의 TLS 인증서는 서로 다른 용도다. Git 클론으로 키체인, 태블릿 등록, macOS 접근 권한, 개인 CLI 설정이 복제되지 않는다.

```bash
bash mac-agent/install.sh --install
bash mac-agent/install.sh --enable
bash mac-agent/install.sh --status
```

외장 SSD에서는 소스와 빌드 산출물만 다룬다. 실행은 내부 설치본을 사용한다. 등록 후 마지막 공유 방식 재개를 켜고 [복구 도구 안내](docs/mac-companion.md)를 확인한다.

1. 기존 등록은 Mac 한 대와 태블릿 한 대 기준이다. 변경이 확정되면 이전 Mac에서 공유를 중지하고 [등록 해제 절차](docs/mac-companion.md)를 확인한다. 태블릿에서는 **Mac → 연결 해제 → 이 태블릿의 등록 정보 삭제**를 사용한다. 이전 Mac으로 돌아가려면 다시 등록해야 한다.
2. 새 Mac에서 **로컬 네트워크 → 공유 시작 → 태블릿 초대**를 선택한다. 태블릿의 Mac Companion에서 QR 또는 같은 네트워크의 Wi-Fi 검색으로 연결하고 두 화면의 코드가 일치할 때만 양쪽에서 승인한다. 인증서 불일치는 연결 대상부터 확인한다.
3. 데이터 케이블을 연결하고 Mac의 **USB 자동 복구 → 기기 찾기**에서 대상 태블릿을 선택한다. 태블릿은 **Mac → 설정 → 자동 · USB 우선**으로 둔다. Mac의 USB 전용 공유에서는 Wi-Fi 대체 경로를 사용할 수 없다.
4. 모니터링만 사용한다면 원격 입력을 꺼 둔다. 입력 검사에는 새 앱 경로의 macOS 손쉬운 사용 승인과 Agent의 이번 연결용 마우스·키보드 허용이 각각 필요하다. 앱 서명이 바뀌면 설정 목록에 허용으로 보여도 Agent에서 다시 확인해야 한다. 경로가 전환되면 세션 입력 권한은 해제된다.
5. AI 사용량은 선택 기능이다. 새 Mac의 각 CLI 로그인과 **AI 진단 · Claude 수집기 관리**를 확인한다. Claude 수집기는 독립 실행과 기존 상태 표시줄 병행을 지원한다. 개인 설정 변경 전 [설치·복원 안내](docs/mac-companion.md)를 읽는다. Codex 한도와 ChatGPT 일반 대화 한도, Grok 세션 토큰과 계정 한도를 구분한다.

## 기능별 코드 지도

Android 파일은 [Kotlin 소스 디렉터리](app/src/main/java/com/coredoit/panel/) 기준이다. Mac 파일은 [Swift 소스 디렉터리](mac-agent/Sources/) 기준이다.

| 영역 | 먼저 읽을 파일 | 수정 후 확인 |
| --- | --- | --- |
| 앱 진입·대시보드·자동화 | `MainActivity.kt`, `Panel.kt`, `Modes.kt`, `Rules.kt`, `Editor.kt`, `FreeGrid.kt` | 회전, 카드 배치 저장, 충전·유휴·야간 화면 전환 |
| 권한·측정·배터리 | `AccessWizard.kt`, `DeviceProfile.kt`, `Metrics.kt`, `BatteryWatchService.kt`, `BatteryJournal.kt`, `OverlayService.kt` | 선택 권한 거부, 백그라운드 측정 상태, 플로팅 표시 |
| 저장공간·분석 | `FullScan.kt`, `ScanSession.kt`, `ScanCache.kt`, `AnalysisPanel.kt`, `StorageDays.kt` | 부분 권한, 캐시 재사용, 날짜별 기록 보존 |
| 액자·사진·배경 음악 | `Gallery.kt`, `GalleryProfiles.kt`, `GallerySource.kt`, `GallerySound.kt` | 선택 이미지와 폴더 두 방식, 재실행 후 접근, 배경 음악 |
| 독립 음악 플레이어 | `MusicDeck.kt`, `MusicService.kt`, `MusicLibrary.kt`, `FullPlayer.kt`, `PlayerArtwork.kt` | Media3 재생, 전체 화면·흐림, 액자 음악과의 전환 |
| Mac 화면과 통신 | `MacPage.kt`, `MacDashboard.kt`, `MacSession.kt`, `MacRules.kt`, `MacDiscovery.kt`, `MacTransport.kt`, `MacWire.kt` | 수동 해제, USB·Wi-Fi 전환, 인증서 대조, 오래된 응답 무시 |
| 입력·진단 | `RemotePad.kt`, `RemoteTouch.kt`, `RemoteKeyboard.kt`, `RemoteHybrid.kt`, `RemoteNumberPad.kt`, `RemoteStream.kt`, `RemoteDiagnostics.kt` | 제스처 구분, 한글 조합, 지연, 세션 전환 후 권한 폐기 |
| Mac Agent | `PanelAgent.swift`, `Agent.swift`, `Identity.swift`, `Wire.swift`, `USBBridge.swift`, `RemoteInput.swift`, `Controls.swift` | 공유 방식, 등록, 입력 승인, 잠자기 복귀, [USB 도구](mac-agent/usb.sh) |
| AI 사용량 | `AiDashboard.kt`, `AiUsage.kt`, `UsageMeter.swift`, [usage.py](mac-agent/usage.py) | CLI 미설치, 만료, 사용량 미제공 시 표시와 복원 |
| 소개 웹·브랜드 | [web](web/), [디자인 가이드](docs/web-design-guide.md), [브랜드](branding/README.md), [사진 출처](docs/photos.md) | 브라우저에서 사진·원격 입력·연결 전환 체험, 모바일 배치, 자산 출처 |

통신은 [프로토콜](protocol/README.md)과 [샘플](protocol/sample.json)을 참고한다. USB는 ADB reverse로 태블릿의 `127.0.0.1:47181`을 Mac에 전달한다. 로컬 네트워크 경로는 Bonjour 검색을 사용한다. 두 경로 모두 등록된 인증서와 서명을 검증한다. 통신 변경은 Android와 Swift 양쪽에서 확인한다.

웹 미리보기는 `python3 -m http.server 8000 --bind 127.0.0.1 --directory web` 실행 후 [로컬 페이지](http://127.0.0.1:8000/)를 연다. 화면의 연결·입력은 브라우저 시뮬레이션이다. 웹 변경만으로 실제 기기 연결 검증을 대체할 수 없다.

## 남은 검증

[6.2.3 실기 기록](docs/remote-pad/verification-623.md) 기준으로 Android 단위 검사 228개가 통과했고 Personal Lint는 오류 0개, 경고 10개였다. 태블릿 6.2.3과 실행 중인 **Mac Agent 6.2.2**에서 케이블 분리 후 Wi-Fi 전환 및 재연결 후 USB 복귀를 확인했다. 패키지의 Mac Agent 6.2.3은 빌드·서명·압축만 확인했다.

| 순서 | 다음 작업 | 완료 판단 |
| --- | --- | --- |
| 1 | 새 Mac의 내부 Agent 6.2.4와 태블릿 연결 | 코드 대조 후 대시보드 갱신, 케이블 분리·복귀 양방향, 전용 모드와 직접 해제 동작 확인 |
| 2 | 한글·멀티터치 실기 | 임시 문서에 ‘한글 확인’과 받침·영문 혼합을 전송해 원문 대조. 추가 제스처를 켜고 두 손가락 탭·스크롤·확대·축소 구분. 완료 후 두 입력 허용 해제 |
| 3 | 무선 지연 재측정 | 원격 입력 → 연결 진단에서 100회씩 3회. 목표는 중앙값 50ms 이하, p95 100ms 이하. 직전 p95는 40·67·74ms였으며 환경에 따라 변동 |
| 4 | 장시간 메모리 추적 | 6.2.3의 5분 표본 21개에서 연결 유지, 태블릿 PSS 약 7.5MiB 증가. 같은 화면과 주기로 장기 추세와 재시작·누락을 함께 확인 |
| 5 | 배포 준비 | 버전 일치, 로컬 패키지 검사, 외부 배포 시 Developer ID 서명과 공증 별도 확인 |

[6.2.2 기록](docs/remote-pad/verification-622.md)의 실제 잠자기 복귀와 918자 입력은 이전 조합의 결과다. 사용자 요청으로 1,200자 연속 입력은 918자에서 종료했고 8시간 측정은 1시간 43분으로 단축했다. 장시간 원격 입력과 실제 잠자기는 자동으로 재개하지 않는다.

### 검사 도구와 주의점

- [단위 검사](app/src/test/java/com/coredoit/panel/)와 [Mac 검사](mac-agent/Tests/)를 먼저 사용한다. `./gradlew :app:assemblePadQa`로 별도 패키지 `com.coredoit.panel.padqa`를 만들 수 있다. 네트워크 권한이 없어 실제 Mac 입력 전달은 검사하지 않는다. [수동 검사 방법](docs/remote-pad/verification-621.md)을 참고한다.
- [GuardPad](mac-agent/Tests/GuardPad.swift)와 [숫자 검사](mac-agent/Tests/guard_digits.py)는 임시 숫자 문서와 IM-H842 가로 화면 좌표에 의존한다. 다른 해상도에서 그대로 실행하면 엉뚱한 버튼을 누를 수 있다. 한글 검사는 별도 빈 문서를 사용한다.
- [USB 반복 검사](mac-agent/Tests/usb_cycles.sh)는 선택 기기의 포트 매핑을 제거한다. 실제 케이블 분리 결과와 구분한다.
- 연결 상태를 수집할 때는 위에서 지정한 `SERIAL`을 확인하고 `bash mac-agent/soak.sh "$SERIAL" 300 15`로 5분간 관측한다. 출력된 파일을 `python3 mac-agent/soak_report.py 파일경로`로 분석한다. 5041 서버를 사용하면 명령 앞에 `ADB_SERVER_PORT=5041`을 붙인다. 8시간 측정 인자는 `28800 60`이다. 표본 사이의 짧은 단절까지 확인하는 검사는 아니다.

## 다음 커밋 전에

- 버전을 바꾸면 [app/build.gradle](app/build.gradle)의 versionName·versionCode와 [Info.plist](mac-agent/Info.plist)의 CFBundleShortVersionString·CFBundleVersion을 맞춘다. [START.txt](mac-agent/START.txt), README, 검증 기록도 함께 갱신한다.
- `git status -sb`, `git diff --check`, `git diff --cached --stat`으로 변경 범위를 검토한다. 기존 프로젝트 커밋 작성자 표기는 `coredoit`이다. 새 Mac의 Git 인증과 작성자 설정은 별도로 확인한다.
- 키스토어, 인증서, CLI 인증 정보, 개인 설정 백업, 장치 일련번호, 원본 측정 로그는 커밋하지 않는다. 스크린샷에 개인 앱 이름이나 네트워크 주소가 보이는지도 확인한다.
- 다음 인수인계에는 실제 설치 조합, 재현 방법, 검증하지 못한 범위와 관련 커밋을 남긴다.
