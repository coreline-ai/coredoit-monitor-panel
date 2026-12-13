<p align="center">
  <a href="https://coredoit.com/"><img src="branding/logo.svg" width="76" height="76" alt="Coredoit"></a>
</p>

<h1 align="center">Coredoit Panel</h1>

<p align="center">
  <strong>안드로이드 태블릿에서 바로 보는 성능·배터리·저장공간 대시보드</strong><br>
  PC나 루팅 없이 기기 상태를 확인하고, 어떤 앱과 파일이 공간을 차지하는지 살펴보세요.
</p>

<p align="center">
  <kbd>v2.5.0</kbd> &nbsp; <kbd>Android 10+</kbd> &nbsp; <kbd>Kotlin</kbd> &nbsp; <kbd>Jetpack Compose</kbd>
</p>

<p align="center">
  <a href="#v250-주요-변경점">v2.5.0 주요 변경점</a> ·
  <a href="#시작하기">시작하기</a> ·
  <a href="#자동-분석">자동 분석</a> ·
  <a href="#권한과-데이터">권한과 데이터</a> ·
  <a href="#개발과-검증">개발과 검증</a> ·
  <a href="docs/guide.md">사용 가이드</a>
</p>

<img src="docs/assets/dashboard.svg" width="100%" alt="배터리, 메모리, 저장공간, CPU 사용률, GPU 클럭, 네트워크를 한 화면에 배치한 대시보드 예시">

<p align="center"><sub>기본 가로 배치를 재현한 예시입니다. 측정값은 예시 데이터이며 기기마다 지원하는 센서가 다릅니다.</sub></p>

## v2.5.0 주요 변경점

v2.3.1 이후의 분석 안정화, 배터리 측정, 저장공간 분석을 하나의 앱에 통합했습니다. **중간 버전을 따로 설치하거나 새 권한을 허용할 필요가 없습니다.**

| 궁금한 점 | 확인할 화면 | 새로 볼 수 있는 정보 |
| --- | --- | --- |
| 어떤 앱 때문에 여유 공간이 줄었나요? | [분석 → 용량 변화](docs/guide.md#용량-변화와-정리-순서) | 7·30·90일 사용량과 캐시를 제외한 앱 데이터 증가량 |
| 큰 파일 중 무엇부터 확인할까요? | [분석 → 파일 분석](docs/guide.md#큰-파일과-중복-검사) | 100 MB~5 GB 크기 필터, 30~365일 수정일 필터, 내용이 같은 파일 그룹 |
| 충전 속도와 배터리 소모가 달라졌나요? | [배터리 → 충전 비교 · 화면별 소모](docs/guide.md#배터리와-네트워크) | 충전 구간별 평균 전력과 잔량 변화, 화면이 켜지거나 꺼진 동안의 소모량 |
| 측정 기록이 왜 끊겼나요? | [설정 → 개발자 진단](docs/guide.md#개발자-진단) | 측정 지연·읽기 실패, 앱 CPU·메모리 사용량, 분석 시간과 조회 결과 재사용 횟수 |

> [!NOTE]
> **예측 보류**는 측정 오류가 아닙니다. 저장공간 소진 예상은 최소 4일을 관측하고 첫 기록부터 72시간 이상 지난 뒤, 사용량이 꾸준히 증가할 때만 표시합니다. 배터리 건강도는 설계 용량을 알고 유효한 충전 기록 3회가 일관될 때만 추정합니다.

## 시작하기

**처음 설치한다면** 태블릿에서 APK를 설치하고 Coredoit Panel을 엽니다. 저장소에는 APK를 포함하지 않으므로, APK가 없다면 [소스에서 직접 빌드](#소스에서-apk-만들기)하세요.

1. **초기 설정**에서 모델, 운영체제, 메모리, 사용 가능한 센서를 확인합니다.
2. **분석 권한 설정**에서 필요한 항목만 허용합니다. 모두 건너뛰어도 기본 대시보드는 동작합니다.
3. **분석 결과**를 누르면 용량과 사용 내역을, **대시보드로**를 누르면 실시간 카드를 볼 수 있습니다.

**기존 앱을 업데이트했다면** 배터리 측정 상태를 확인하세요. 백그라운드 측정이 중단됐다면 **설정 → 자동화 · 배터리 알림 → 측정 시작**을 누르세요. 앱이 임의로 측정을 재개하지 않습니다.

### 소스에서 APK 만들기

JDK 17 또는 21과 Android SDK 36을 준비합니다. Gradle은 저장소에 포함된 Wrapper를 사용합니다.

```sh
git clone https://github.com/coreline-ai/coredoit-monitor-panel.git
cd coredoit-monitor-panel
./gradlew :app:assemblePersonal
```

결과물: `app/build/outputs/apk/personal/app-personal.apk` · Windows에서는 `./gradlew` 대신 `gradlew.bat`을 사용합니다.

> [!IMPORTANT]
> 개인용 빌드는 로컬 개발 키로 서명합니다. 기존 앱을 유지하며 업데이트하려면 패키지명(`com.coredoit.panel`)과 서명 키가 모두 같아야 합니다. 서명이 다르면 기존 앱을 삭제하지 말고 먼저 원래 빌드 환경을 확인하세요.

## 무엇을 볼 수 있나요?

| 화면 | 할 수 있는 일 |
| --- | --- |
| **대시보드** | 실시간 그래프, 위젯 크기·순서 편집, 최대 6개 페이지와 8가지 테마 |
| **시스템** | 코어별 CPU 추정 사용률, GPU 클럭 또는 사용률, 센서별 온도와 발열 상태 |
| **배터리** | 충전 속도 비교, 배터리 측 전력, 화면 상태별 소모량, 상시 전원 기록, 건강도와 잔여 시간 추정 |
| **네트워크** | 기기 송수신 속도, Wi-Fi 신호와 링크 속도, 직접 시작하는 인터넷 속도 테스트 |
| **분석** | 용량 구성도와 변화 추이, 데이터 증가 앱, 대용량·중복 파일, 정리 제안, 앱 사용 시간 |
| **모드** | 탁상·야간 시계, 차량 모드, 선택형 홈 런처, 충전·온도 알림 및 플로팅 모니터 |

## 자동 분석

앱을 새로 시작하거나 분석 권한이 바뀌면 다음 여섯 항목을 기기 안에서 점검합니다. **분석 → 전체 분석**에서 직접 다시 실행하거나 중지할 수도 있습니다.

| ① 저장공간 구성 | ② 앱별 용량 | ③ 앱 사용 시간 |
| --- | --- | --- |
| 사용량과 남은 공간 | 앱 본체·데이터·캐시 | 오늘의 앱 사용 내역 |
| **④ 파일 색인** | **⑤ 미디어 색인** | **⑥ 정리 제안** |
| 접근 가능한 파일 수와 크기 | 사진·영상·오디오 용량 | 검토할 앱과 파일 분류 |

**진행률 100%**는 여섯 항목의 점검이 끝났다는 뜻입니다. 일부만 집계했거나 권한이 필요한 항목, 조회에 실패한 항목은 별도로 표시합니다. Android가 공개하지 않는 파일까지 전부 읽었다는 의미는 아닙니다.

- **자동 재분석**: 기본은 끄기입니다. 1분·15분·1시간·6시간·하루 중 선택할 수 있습니다. 앱이 뒤로 가면 멈추고, 주기가 지났다면 돌아왔을 때 한 번 갱신합니다.
- **폴더 지정**: 기본 색인에 없는 파일은 원하는 로컬 폴더만 선택해 확인합니다. 선택한 폴더와 기본 색인의 용량을 합산하지 않습니다.
- **중복 검사**: 파일 크기가 같은 후보를 찾은 뒤, 직접 **비교 시작**을 눌렀을 때만 내용을 읽어 SHA-256으로 비교합니다.
- **용량 변화**: **설정 → 기기 내 측정 이력 저장**을 켜고 전체 분석을 실행하세요. 첫 기록은 기준값이 되고, 다음 분석부터 변화량을 볼 수 있습니다. 일별 용량은 최대 90일, 앱별 데이터 크기는 최대 30일 보관합니다.

> [!TIP]
> 공간이 부족하다면 **분석 → 정리 제안**에서 **재생성 가능 · 필요 여부 확인 · 백업 우선 · 보존 권장**으로 나눠 살펴보세요. 앱과 파일 목록은 서로 겹칠 수 있어 표시된 용량을 합산하면 안 됩니다. 분석 화면은 파일을 삭제하거나 앱을 제거하지 않습니다.

## 권한과 데이터

**설정 → 초기 설정 · 권한**에서 언제든 허용 범위를 다시 확인할 수 있습니다. 앱은 전체 파일 접근이나 접근성 서비스 권한을 요구하지 않습니다.

| 선택 권한 | 필요한 기능 |
| --- | --- |
| 사용 정보 접근 | 앱별 용량, 캐시 및 사용 시간 분석 |
| 저장공간 또는 사진·영상·오디오 | Android 버전과 허용 범위에 따른 파일·미디어 집계 |
| 알림 | 사용자가 직접 시작하는 백그라운드 배터리 측정 |
| 다른 앱 위에 표시 | 플로팅 모니터 |
| 기기 관리자 → 화면 잠금 | 앱 상단을 두 번 탭해 화면 잠그기 |

자동 분석은 파일 내용이나 앱 사용 기록을 외부로 보내지 않습니다. **네트워크 → 3 MB 테스트 시작**은 예외적으로 인터넷을 사용합니다. 이때 Cloudflare에 IP 주소가 전달되며 데이터 요금이 발생할 수 있습니다.

[기록 보관 기간과 권한별 동작 보기 →](docs/guide.md#데이터와-권한)

## 개발과 검증

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assemblePersonal
```

| v2.5.0 검증 항목 | 결과 |
| --- | --- |
| JVM 단위 테스트 | **153개 통과** · 실패 및 건너뜀 없음 |
| Android Lint / 개인용 APK | 문제 없음 / 빌드 성공 |
| Lenovo P11 · TB-J606F · Android 10 | v2.3.1에서 업데이트 후 기존 충전 기록과 권한 유지, 배터리 측정 재개 확인 |
| P11 저장공간 분석 | 자동 1회·수동 3회 오류 없음. 자정 전후 일별 집계, 크기·수정일 필터, 기기 내 중복 비교 확인 |
| 장기 동작 모의 테스트 | 24시간 분량의 표본 86,400개와 분석 1,440회로 검증했습니다. 실제 24시간 연속 운전과 장기 예측 정확도는 검증하지 않았습니다. |

다른 기기에서의 동작은 아직 검증하지 않았습니다. P11에서는 GPU 클럭만 읽을 수 있어 사용률로 환산하지 않습니다. [측정 기준과 한계](docs/guide.md#측정-기준)를 참고하세요.

<details>
<summary><strong>소스 구조와 테스트 위치</strong></summary>

| 영역 | 주요 파일 |
| --- | --- |
| 앱과 대시보드 | [MainActivity.kt](app/src/main/java/com/coredoit/panel/MainActivity.kt) · [Panel.kt](app/src/main/java/com/coredoit/panel/Panel.kt) |
| 초기 설정·권한 | [DeviceProfile.kt](app/src/main/java/com/coredoit/panel/DeviceProfile.kt) · [AccessWizard.kt](app/src/main/java/com/coredoit/panel/AccessWizard.kt) |
| 분석과 주기 관리 | [FullScan.kt](app/src/main/java/com/coredoit/panel/FullScan.kt) · [ScanSession.kt](app/src/main/java/com/coredoit/panel/ScanSession.kt) · [AnalysisPanel.kt](app/src/main/java/com/coredoit/panel/AnalysisPanel.kt) |
| 저장공간 | [AppSpaceQuery.kt](app/src/main/java/com/coredoit/panel/AppSpaceQuery.kt) · [FileSpaceSource.kt](app/src/main/java/com/coredoit/panel/FileSpaceSource.kt) · [StorageDays.kt](app/src/main/java/com/coredoit/panel/StorageDays.kt) |
| 측정과 기록 | [BatteryHealth.kt](app/src/main/java/com/coredoit/panel/BatteryHealth.kt) · [BatteryWatchService.kt](app/src/main/java/com/coredoit/panel/BatteryWatchService.kt) · [SampleAudit.kt](app/src/main/java/com/coredoit/panel/SampleAudit.kt) |
| 조회 재사용 | [ScanCache.kt](app/src/main/java/com/coredoit/panel/ScanCache.kt) |
| 빌드와 테스트 | [app/build.gradle](app/build.gradle) · [단위 테스트](app/src/test/java/com/coredoit/panel/) |

</details>

---

[사용 가이드](docs/guide.md) · [브랜드 리소스](branding/README.md) · [Coredoit AI Studio](https://coredoit.com/)
