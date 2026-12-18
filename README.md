<div align="center">
  <a href="https://coredoit.com/"><img src="branding/logo.svg" width="76" height="76" alt="Coredoit"></a>
  <h1>Coredoit Panel</h1>
  <p>
    <a href="https://agitoolslab.com/projects/coredoit-panel/"><img src="docs/assets/banners/intro.webp" width="49%" alt="소개 페이지 바로가기 — 노을 사진과 시계를 띄운 Coredoit Panel 태블릿"></a>
    <a href="https://agitoolslab.com/projects/coredoit-panel/showcase/"><img src="docs/assets/banners/showcase.webp" width="49%" alt="쇼케이스 보기 — Mac과 태블릿의 실시간 성능 대시보드"></a>
  </p>
  <p>
    <a href="https://agitoolslab.com/projects/coredoit-panel/"><strong>소개 페이지 바로가기 ↗</strong></a> &nbsp;·&nbsp;
    <a href="https://agitoolslab.com/projects/coredoit-panel/showcase/"><strong>쇼케이스 보기 ↗</strong></a>
  </p>
  <p><kbd>v6.2.4</kbd> &nbsp; <kbd>Android 10+</kbd> &nbsp; <kbd>Kotlin</kbd> &nbsp; <kbd>Jetpack Compose</kbd> &nbsp; <kbd>Media3</kbd> &nbsp; <kbd>SwiftUI</kbd></p>
  <p><strong>집에서 잠자던 태블릿에 다시 생명을 불어넣습니다.</strong><br>
  한 대의 태블릿을 탁상시계, 디지털 액자, 음악 플레이어, 기기 상태 대시보드, Mac용 트랙패드와 키보드로 사용하세요.</p>
  <p>
    <a href="#시작-이야기">시작 이야기</a> ·
    <a href="#기능별-화면">기능별 화면</a> ·
    <a href="#mac-companion">Mac Companion</a> ·
    <a href="#시작하기">시작하기</a> ·
    <a href="#개발과-검증">개발과 검증</a> ·
    <a href="HANDOFF.md">새 Mac 개발 인수인계</a> ·
    <a href="docs/guide.md">사용 가이드</a>
  </p>
</div>

## 시작 이야기

집에 한동안 손이 가지 않던 태블릿이 한 대 있었습니다. 충전기를 꽂으면 화면은 여전히 잘 켜졌습니다. 다만 휴대폰과 노트북을 쓰다 보니 태블릿을 꺼낼 일이 좀처럼 없었습니다.

**책상 위에 세워 두면, 매일 한 번쯤은 바라보게 되지 않을까?**

Coredoit Panel은 그 생각에서 출발했습니다. 처음에는 배터리가 얼마나 남았는지, 오래 켜 두면 얼마나 뜨거워지는지 한눈에 보고 싶었습니다. 그러다 문득 태블릿에서 가장 자주 보고 싶은 건 숫자보다 좋아하는 사진이라는 생각이 들었습니다. 그렇게 대시보드 옆에 디지털 액자가 생겼고, 사진을 보며 듣던 음악은 독립된 플레이어로 이어졌습니다.

이제 아침에는 시간을 보고, 낮에는 음악을 고르고, 밤에는 밝기를 낮춘 야간 시계로 하루를 마무리할 수 있습니다. 서랍에 넣어 둔 태블릿에 다시 자리를 만들어 주는 것이 이 앱의 시작이자 지금도 지키고 싶은 목표입니다.

## 기능별 화면

상단 **모드**에서 원하는 화면을 고르세요. 각 이미지를 누르면 1920 × 1200 원본을 볼 수 있습니다.

<table>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/gallery.png"><img src="docs/assets/screenshots/gallery.png" width="100%" alt="잠든 고양이 사진 위에 시각과 배터리 잔량을 표시한 시계형 액자"></a><br>
      <strong>디지털 액자</strong><br>
      고른 사진에 시계와 날짜를 더하세요.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/premium.png"><img src="docs/assets/screenshots/premium.png" width="100%" alt="재즈 앨범 표지를 배경까지 확장한 Premium 화면"></a><br>
      <strong>전체 화면 플레이어</strong><br>
      곡이 바뀌면 배경도 표지 색을 따라 바뀝니다.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/desk.png"><img src="docs/assets/screenshots/desk.png" width="100%" alt="시간과 날짜 아래에 충전 상태와 CPU 및 메모리 사용률을 표시한 탁상시계"></a><br>
      <strong>탁상시계</strong><br>
      책상에서 시각과 충전 상태를 함께 확인하세요.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/dashboard.png"><img src="docs/assets/screenshots/dashboard.png" width="100%" alt="배터리와 메모리, 저장공간, CPU, GPU, 네트워크 카드가 있는 대시보드"></a><br>
      <strong>대시보드</strong><br>
      태블릿이 느려질 때 어디에 부하가 걸리는지 살펴보세요.
    </td>
  </tr>
</table>

<sub>IM-H842에서 촬영했습니다. 대시보드·갤러리·음악 화면은 v3.1.1, Mac 대시보드는 v4.3.0, Mac 시계는 v4.0.0, 나머지 화면은 v3.1.0 기준입니다. 센서와 측정값은 기기마다 다릅니다.</sub>

[기본 사진과 앨범 커버 11장의 촬영자 및 원본 보기](docs/photos.md)

### 거실에서는 액자로, 침실에서는 시계로

**모드 → 갤러리 → 선택 이미지만**에서 잠든 고양이나 꽃밭의 강아지 사진을 눌러 보세요. **모두 추가**를 누르면 호수, 해변, 벚꽃길, 안개 숲, 별빛 캠핑까지 일곱 장을 담을 수 있습니다. 기본 사진은 별도 권한 없이 오프라인으로 볼 수 있습니다.

내 사진이나 폴더를 추가해도 좋습니다. **▶ 재생**을 누르세요. 재생 중 화면을 한 번 누르면 설정 버튼이 나타납니다. 앨범마다 사진, 전환 간격, 화면 스타일과 배경 음악을 따로 저장할 수 있습니다.

<table>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/gallery-options.png"><img src="docs/assets/screenshots/gallery-options.png" width="100%" alt="사진과 폴더를 선택하고 재생 결과를 미리 보는 갤러리 설정"></a><br>
      <strong>사진 선택</strong><br>
      개별 사진과 폴더 목록을 따로 관리합니다.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/gallery-split.png"><img src="docs/assets/screenshots/gallery-split.png" width="100%" alt="꽃밭의 강아지 사진 옆에 시계와 기기 상태를 나란히 배치한 분할형 액자"></a><br>
      <strong>분할형 액자</strong><br>
      사진을 가리지 않고 기기 상태를 볼 수 있습니다.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/night.png"><img src="docs/assets/screenshots/night.png" width="100%" alt="검은 바탕에 낮은 밝기로 시간을 표시하는 야간 시계"></a><br>
      <strong>야간 시계</strong><br>
      침대 옆에서는 밝기를 낮추고 시각을 크게 표시합니다.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/automation.png"><img src="docs/assets/screenshots/automation.png" width="100%" alt="시작 화면과 충전 연결, 야간 전환을 설정하는 자동화 메뉴"></a><br>
      <strong>자동화</strong><br>
      입력이 없을 때 액자로, 밤에는 시계로 전환하세요.
    </td>
  </tr>
</table>

[액자 설정과 제스처](docs/guide.md#갤러리) · [배경 음악과 취침 예약](docs/guide.md#배경-음악) · [충전·무입력·야간 자동화](docs/guide.md#자동화)

### 좋아하는 음악을 큰 화면에서

**모드 → 뮤직 플레이어**에서 내장 사운드 네 곡을 바로 듣거나 기기에 저장한 음악을 추가하세요. 다른 화면으로 이동해도 미니 플레이어와 Android 미디어 알림으로 재생을 제어할 수 있습니다.

<table>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/library.png"><img src="docs/assets/screenshots/library.png" width="100%" alt="내장 사운드 네 곡과 앨범, 아티스트, 폴더 검색 탭"></a><br>
      <strong>음악 라이브러리</strong><br>
      좋아하는 곡을 모아 플레이리스트를 만드세요.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/vinyl.png"><img src="docs/assets/screenshots/vinyl.png" width="100%" alt="빗소리 앨범 표지와 회전하는 LP, 톤암을 표시한 Vinyl 화면"></a><br>
      <strong>Vinyl</strong><br>
      곡을 재생하면 레코드가 돌고 톤암이 움직입니다.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/music.png"><img src="docs/assets/screenshots/music.png" width="100%" alt="음악을 들으며 갤러리로 이동할 수 있는 사진과 함께 보기 버튼"></a><br>
      <strong>갤러리 연동</strong><br>
      듣던 음악을 유지한 채 사진을 띄우세요.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/sound.png"><img src="docs/assets/screenshots/sound.png" width="100%" alt="취침 예약, 재생 속도, 크로스페이드와 이퀄라이저 설정"></a><br>
      <strong>음향 설정</strong><br>
      잠들기 전에는 한 곡이나 앨범이 끝날 때 멈추도록 예약하세요.
    </td>
  </tr>
</table>

**전체 화면**에서는 오른쪽 아래 조절 아이콘을 누르세요. Premium, Immersive, Vinyl, Spectrum, Minimal 중에서 스타일을 고르고 앨범 블러·원본·그라데이션·단색·갤러리 사진·직접 선택한 이미지로 배경을 바꿀 수 있습니다.

[음악 라이브러리와 음향 설정](docs/guide.md#뮤직-플레이어) · [전체 화면 조작법](docs/guide.md#전체-화면-플레이어)

### 오래 켜 두는 태블릿의 상태 확인

PC나 루팅 없이 **대시보드**에서 충전 상태, 메모리, 저장공간, CPU, GPU와 네트워크를 확인합니다. 위젯 크기와 순서를 바꾸고 최대 6개 페이지와 8가지 테마로 화면을 꾸밀 수 있습니다.

<table>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/system.png"><img src="docs/assets/screenshots/system.png" width="100%" alt="CPU 사용률 추이와 코어별 주파수, GPU 정보"></a><br>
      <strong>시스템</strong><br>
      코어별 동작과 기기가 지원하는 센서를 확인하세요.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/battery.png"><img src="docs/assets/screenshots/battery.png" width="100%" alt="충전 상태와 배터리 건강도 측정 조건, 전력 흐름 탭"></a><br>
      <strong>배터리</strong><br>
      충전 구간과 화면을 켜고 끈 동안의 소모량을 비교하세요.
    </td>
  </tr>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/analysis.png"><img src="docs/assets/screenshots/analysis.png" width="100%" alt="분석 진행률과 저장공간, 앱별 용량, 파일 색인 요약"></a><br>
      <strong>저장공간 분석</strong><br>
      어떤 앱과 파일이 공간을 차지하는지 확인하세요.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/editor.png"><img src="docs/assets/screenshots/editor.png" width="100%" alt="위젯 순서와 열 너비를 변경하는 대시보드 편집 화면"></a><br>
      <strong>위젯 편집</strong><br>
      자주 보는 항목을 키우고 순서를 바꾸세요.
    </td>
  </tr>
</table>

**네트워크**에서는 송수신 속도와 Wi-Fi 신호를 확인합니다. **모드**에는 차량 모드와 홈 런처도 있습니다. 다른 앱을 사용하는 동안 기기 상태를 보려면 [플로팅 모니터](docs/guide.md#자동화)를 켜세요.

<details>
<summary><strong>궁금한 증상별로 확인할 화면 찾기</strong></summary>

| 궁금한 점 | 확인할 화면 | 확인할 수 있는 정보 |
| --- | --- | --- |
| 어떤 앱 때문에 여유 공간이 줄었나요? | [분석 → 용량 변화](docs/guide.md#용량-변화와-정리-순서) | 7·30·90일 사용량과 캐시를 제외한 앱 데이터 증가량 |
| 큰 파일 중 무엇부터 확인할까요? | [분석 → 파일 분석](docs/guide.md#큰-파일과-중복-검사) | 100 MB에서 5 GB까지의 크기 필터, 30일에서 365일까지의 수정일 필터, 내용이 같은 파일 그룹 |
| 충전 속도와 배터리 소모가 달라졌나요? | [배터리 → 충전 비교 · 화면별 소모](docs/guide.md#배터리와-네트워크) | 충전 구간별 평균 전력과 잔량 변화, 화면이 켜지거나 꺼진 동안의 소모량 |
| 측정 기록이 왜 끊겼나요? | [설정 → 개발자 진단](docs/guide.md#개발자-진단) | 측정 지연·읽기 실패, 앱 CPU·메모리 사용량, 분석 시간과 조회 결과 재사용 횟수 |

> [!NOTE]
> **예측 보류**는 측정 오류가 아닙니다. 저장공간 소진 예상은 최소 4일을 관측하고 첫 기록부터 72시간 이상 지난 뒤, 사용량이 꾸준히 증가할 때만 표시합니다. 배터리 건강도는 설계 용량을 알고 유효한 충전 기록 3회가 일관될 때만 추정합니다.

</details>

## Mac Companion

### Mac 내부 설치와 자동 복구

외장 SSD를 분리해도 앱을 사용할 수 있도록 Mac Agent는 **응용 프로그램** 폴더에 설치하세요. 빌드 후 저장소 루트에서 `bash mac-agent/install.sh --install`을 실행합니다. 로그인 시 실행과 비정상 종료 복구는 `bash mac-agent/install.sh --enable`로 켭니다. 등록 후 시작 옵션에서 **마지막 공유 방식으로 재개**를 켜면 읽기 전용으로 다시 연결합니다. [설치 및 해제 안내](docs/mac-companion.md)

### USB와 Wi-Fi 자동 전환

**자동 · USB 우선**을 선택하면 케이블을 뽑아도 같은 네트워크의 등록된 Mac에 Wi-Fi로 다시 연결합니다. 케이블을 다시 꽂으면 Mac 인증서를 확인한 뒤 USB로 돌아옵니다.

1. Mac Agent에서 **로컬 네트워크**를 선택하고 **공유 시작**을 누르세요.
2. **USB 자동 복구 → 기기 찾기**에서 태블릿을 선택하세요. 처음 연결한다면 [USB 디버깅 승인과 기기 등록](docs/mac-companion.md#usb-연결)을 먼저 진행하세요.
3. 태블릿의 **Mac → 설정**에서 연결 방식을 고르세요. 전환 알림도 여기서 켜고 끌 수 있습니다.

| 연결 방식 | 케이블을 뽑으면 | 다시 꽂으면 |
| --- | --- | --- |
| 자동 · USB 우선 (기본값) | 등록된 Mac을 Wi-Fi로 찾습니다. | USB로 복귀합니다. |
| USB 전용 | 케이블 연결을 기다립니다. | USB로 다시 연결합니다. |
| Wi-Fi 전용 | Wi-Fi 연결을 유지합니다. | Wi-Fi를 계속 사용합니다. |

직접 **연결 해제**를 누르면 자동 전환도 멈춥니다. 연결 방식이 바뀌면 Mac에서 마우스와 키보드를 다시 허용하세요.

| 자동 전환 설정 | Wi-Fi 왕복 시간 측정 |
| --- | --- |
| [![자동 · USB 우선과 전환 알림을 켠 설정 화면](docs/remote-pad/auto623.png)](docs/remote-pad/auto623.png) | [![Wi-Fi 3차 측정 결과 중앙값 47ms, p95 74ms](docs/remote-pad/wifi623.png)](docs/remote-pad/wifi623.png) |

### 태블릿을 Mac 입력 장치로

Mac Agent에서 등록된 태블릿에 마우스와 키보드를 개별 허용한 뒤 **Mac → 원격 입력**을 엽니다. 현재 활성 창에 입력되므로 먼저 대상 창을 확인하세요. 연결을 끊으면 입력 권한도 해제됩니다.

| 트랙패드 | 키보드 |
| --- | --- |
| ![손가락으로 움직이는 트랙패드와 드래그 버튼](docs/remote-pad/pad62.png) | ![Mac 언어와 Caps Lock을 보여주는 한영 키보드](docs/remote-pad/keyboard62.png) |
| **하이브리드** | **숫자 패드** |
| ![분할 비율을 조절하는 패드와 단축키](docs/remote-pad/hybrid62.png) | ![숫자와 연산자를 Mac으로 전송하는 키패드](docs/remote-pad/numbers62.png) |

입력 설정에서 키 높이와 간격을 바꾸고, 하이브리드 화면에서 자주 쓰는 단축키를 배치하세요. [연결과 입력 안내](docs/mac-companion.md) · [실기 검사 기록](dev-plan/implement_20261217_095620.md)

### Mac 상태와 AI 사용량

**AI 사용량**에서 Claude Code와 Codex의 지원 한도, Grok의 최근 세션 토큰을 확인할 수 있습니다. Mac의 이번 공유에서 AI 사용량을 허용하세요. 값이 없는 경우 대기 상태로 표시합니다. [설치·복원과 서비스별 한계](docs/mac-companion.md) · [개발 및 검증 기록](dev-plan/implement_20261215_202508.md)

Mac 설정에서 프로세서, 메모리, 네트워크, 저장 공간의 위치와 너비를 바꿀 수 있습니다.


태블릿을 Mac 옆에 두고 빌드 중 CPU 부하와 메모리, 외장 SSD의 여유 공간을 확인해 보세요. 태블릿 자체 상태와 Mac 상태를 한 화면에서 비교할 수 있습니다.

<table>
  <tr>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/mac-dashboard.png"><img src="docs/assets/screenshots/mac-dashboard.png" width="100%" alt="Wi-Fi로 연결한 Apple M4와 IM-H842의 실시간 상태 비교"></a><br>
      <strong>Mac 대시보드</strong><br>
      전체 화면에서 CPU·RAM과 최근 60초 송수신 추이를 확인하세요.
    </td>
    <td width="50%" valign="top">
      <a href="docs/assets/screenshots/mac-clock.png"><img src="docs/assets/screenshots/mac-clock.png" width="100%" alt="탁상시계의 태블릿 상태 아래 노란색 Mac CPU와 RAM 표시"></a><br>
      <strong>탁상시계와 Mac</strong><br>
      시계 아래에 필요한 Mac 지표만 골라 표시하세요.
    </td>
  </tr>
</table>

[4.3.0 실시간 전체 화면](docs/assets/screenshots/mac-full-live.png) · [사진 배경 전체 화면](docs/assets/screenshots/mac-full.png) · [세로 화면과 글꼴 130%](docs/assets/screenshots/mac-portrait.png)

1. Mac에서 메뉴 막대 앱을 열고 **로컬 네트워크 → 공유 시작 → 태블릿 초대**를 누릅니다.
2. 태블릿의 **모드 → Mac Companion**에서 Mac을 검색하거나 주소를 입력합니다.
3. 두 기기의 코드가 같은지 대조한 후 승인합니다. 처음에는 읽기 전용입니다. 필요한 제어만 Mac에서 켜세요.

음악, 음량, 지원되는 화면 밝기, 등록한 앱과 발표 제어를 선택할 수 있습니다. 자동화를 켜면 연결 시 대시보드로 전환하고 연결 해제 후 기존 액자로 돌아갑니다. Mac 없이도 기존 기능을 사용할 수 있습니다.

[Mac 앱 빌드와 설치 · Wi-Fi 및 개발용 USB 연결 · 권한 해제](docs/mac-companion.md) · [구현 및 검증 기록](dev-plan/implement_20261215_190823.md)

## 시작하기

**처음 설치한다면** 태블릿에서 APK를 설치하고 Coredoit Panel을 엽니다. 저장소에는 APK를 포함하지 않으므로, APK가 없다면 [소스에서 직접 빌드](#소스에서-apk-만들기)하세요.

1. **초기 설정**에서 모델, 운영체제, 메모리, 사용 가능한 센서를 확인합니다.
2. **분석 권한 설정**에서 필요한 항목만 허용합니다. 모두 건너뛰어도 기본 대시보드는 동작합니다.
3. **분석 결과**를 누르면 용량과 사용 내역을, **대시보드로**를 누르면 실시간 카드를 볼 수 있습니다.

**기존 앱을 업데이트했다면** 배터리 측정 상태를 확인하세요. 백그라운드 측정이 중단됐다면 **설정 → 자동화 · 배터리 알림 → 측정 시작**을 누르세요. 앱이 임의로 측정을 재개하지 않습니다.

### 소스에서 APK 만들기

JDK 17 또는 21과 Android SDK 36을 준비합니다. Gradle은 저장소에 포함된 Wrapper를 사용합니다.

```bash
git clone https://github.com/coreline-ai/coredoit-monitor-panel.git
cd coredoit-monitor-panel
./gradlew :app:assemblePersonal
```

APK는 `app/build/outputs/apk/personal/app-personal.apk`에 생성됩니다. Windows에서는 `./gradlew` 대신 `gradlew.bat`을 사용합니다.

> [!IMPORTANT]
> 개인용 빌드는 로컬 개발 키로 서명합니다. 기존 앱을 유지하며 업데이트하려면 패키지명(`com.coredoit.panel`)과 서명 키가 모두 같아야 합니다. 서명이 다르면 기존 앱을 삭제하지 말고 먼저 원래 빌드 환경을 확인하세요.

## 자동 분석

앱을 새로 시작하거나 분석 권한이 바뀌면 다음 여섯 항목을 기기 안에서 점검합니다. **분석 → 전체 분석**에서 직접 다시 실행하거나 중지할 수도 있습니다.

| ① 저장공간 구성 | ② 앱별 용량 | ③ 앱 사용 시간 |
| --- | --- | --- |
| 사용량과 남은 공간 | 앱 본체·데이터·캐시 | 오늘의 앱 사용 내역 |
| **④ 파일 색인** | **⑤ 미디어 색인** | **⑥ 정리 제안** |
| 접근 가능한 파일 수와 크기 | 사진·영상·오디오 용량 | 검토할 앱과 파일 분류 |

**진행률 100%**는 여섯 항목의 점검이 끝났다는 뜻입니다. 일부만 집계했거나 권한이 필요한 항목, 조회에 실패한 항목은 별도로 표시합니다. Android가 공개하지 않는 파일까지 전부 읽었다는 의미는 아닙니다.

- **자동 재분석**은 기본으로 꺼져 있습니다. 1분·15분·1시간·6시간·하루 중 선택할 수 있습니다. 앱이 뒤로 가면 멈추고, 주기가 지났다면 돌아왔을 때 한 번 갱신합니다.
- **폴더 지정**으로 기본 색인에 없는 파일도 원하는 로컬 폴더만 선택해 확인합니다. 선택한 폴더와 기본 색인의 용량을 합산하지 않습니다.
- **중복 검사**는 파일 크기가 같은 후보를 찾은 뒤, 직접 **비교 시작**을 눌렀을 때만 내용을 읽어 SHA-256으로 비교합니다.
- **용량 변화**를 보려면 **설정 → 기기 내 측정 이력 저장**을 켜고 전체 분석을 실행하세요. 첫 기록은 기준값이 되고, 다음 분석부터 변화량을 볼 수 있습니다. 일별 용량은 최대 90일, 앱별 데이터 크기는 최대 30일 보관합니다.

> [!TIP]
> 공간이 부족하다면 **분석 → 정리 제안**에서 **재생성 가능 · 필요 여부 확인 · 백업 우선 · 보존 권장**으로 나눠 살펴보세요. 앱과 파일 목록은 서로 겹칠 수 있어 표시된 용량을 합산하면 안 됩니다. 분석 화면은 파일을 삭제하거나 앱을 제거하지 않습니다.

## 권한과 데이터

**설정 → 초기 설정 · 권한**에서 언제든 허용 범위를 다시 확인할 수 있습니다. 앱은 전체 파일 접근이나 접근성 서비스 권한을 요구하지 않습니다.

| 선택 권한 | 필요한 기능 |
| --- | --- |
| 사용 정보 접근 | 앱별 용량, 캐시 및 사용 시간 분석 |
| 저장공간 또는 사진·영상·오디오 | Android 버전과 허용 범위에 따른 파일·미디어 집계, 기기 음악 목록 불러오기 |
| 시스템 파일 선택기 | 지정한 사진·음악·폴더를 다시 열기 위한 읽기 권한 |
| 알림 | 사용자가 직접 시작하는 백그라운드 배터리 측정 |
| 다른 앱 위에 표시 | 플로팅 모니터 |
| 기기 관리자 → 화면 잠금 | 앱 상단을 두 번 탭해 화면 잠그기 |

Mac 연동을 사용할 때만 연결된 Mac의 상태를 수신합니다. 로컬 서비스 검색 중에는 Wi-Fi 멀티캐스트를 사용합니다. Mac의 앱 이름과 재생 정보 공유는 별도 선택 사항입니다.

자동 분석은 파일 내용이나 앱 사용 기록을 외부로 보내지 않습니다. **네트워크 → 3 MB 테스트 시작**을 누르면 인터넷을 사용합니다. 이때 Cloudflare에 IP 주소가 전달되며 데이터 요금이 발생할 수 있습니다.

[기록 보관 기간과 권한별 동작 보기 →](docs/guide.md#데이터와-권한)

## 버전별 발자취

| 버전 | 달라진 점 |
| --- | --- |
| v2.5.0 | v2.3.1 이후의 분석 안정화, 배터리 충전 비교, 앱과 파일의 용량 변화 추적을 통합했습니다. |
| v2.6.0 | 사진과 폴더를 골라 재생하는 디지털 액자와 시간대별 앨범을 추가했습니다. |
| v2.7.0 | 액자에 재즈·피아노·자연 소리·빗소리와 사용자가 고른 음악을 더했습니다. |
| v3.0.0 | 갤러리에서 독립해 백그라운드에서도 재생되는 뮤직 플레이어를 만들었습니다. |
| v3.1.0 | 앨범 표지가 화면 전체로 이어지는 플레이어와 다섯 가지 감상 스타일을 추가했습니다. |
| v3.1.1 | 기본 사진 7장과 내장 음악 커버 4장을 담고, 사진의 색을 살리도록 전체 화면 배경을 조정했습니다. |
| **v6.2.4** | Mac 내부 설치, 로그인 실행, 비정상 종료 복구와 태블릿 연결 오류 안내를 추가했습니다. [검증 결과](docs/remote-pad/verification-624.md) |
| **v6.2.3** | 등록된 Mac의 USB·Wi-Fi 자동 전환, 연결 방식 선택, 전환 알림을 추가했습니다. [실기 검증](docs/remote-pad/verification-623.md) |
| **v6.2.2** | 한쪽 손가락 고정 확대·축소와 스크롤을 구분하고 Wi-Fi 지연 시 대기 요청 수를 제한합니다. [검증 기록](docs/remote-pad/verification-622.md) |
| **v6.2.1** | USB 자동 복구, 한 번에 다시 연결, Wi-Fi 연결 대기 중 USB 전환을 추가했습니다. [점검 기록](dev-plan/implement_20261217_103506.md) |
| **v6.2.0** | Mac 원격 입력 4개 화면과 연결 진단, 단축키 편집, 입력 소스·Caps Lock 표시를 추가했습니다. |
| **v5.0.1** | Claude 컨텍스트 토큰 표시, Grok 재시도, 한도 경고와 연결 복구를 개선했습니다. [P1~P3 결과](dev-plan/implement_20261216_073033.md) |
| **v5.0.0** | AI 사용량과 초기화 알림, 전체 화면, Mac 카드 편집을 추가했습니다. |
| **v4.3.0** | Mac 전체 화면, CPU·RAM 링과 송수신 그래프, 작업별 버튼 배치, 등록 Mac 재탐색과 절전 기능을 추가했습니다. |
| **v4.0.0** | Mac Companion으로 Mac 상태를 보고, 허용한 동작을 실행하고, 연결에 맞춰 화면을 전환할 수 있습니다. |

## 개발과 검증

```bash
./gradlew :app:testDebugUnitTest :app:assemblePersonal
./gradlew :app:lintPersonal
bash mac-agent/test.sh
bash mac-agent/build.sh
bash mac-agent/package.sh
```

| v6.2.4 · 버전 코드 32 | 검증 결과 |
| --- | --- |
| JVM 단위 테스트 | **229개 통과** · 실패 및 건너뜀 없음 |
| 개인용 APK | 빌드 성공 · 필수 린트 검사 통과 |
| Personal Lint | **오류 0개 · 경고 10개**. 로컬 인증서 검증 구현 관련 경고 1개가 포함됩니다. |
| Mac Agent · Apple Silicon | 6.2.4 개인용 패키지의 로컬 서명 및 ZIP 무결성 확인. Apple 공증 미실시 |
| IM-H842 · Android 14 | 태블릿 6.2.3과 Mac Agent 6.2.2에서 케이블 분리 후 Wi-Fi 전환, 재연결 후 USB 복귀 확인 |
| 6.2.3 Wi-Fi 응답 시간 | 100회씩 세 번 측정해 300회 모두 응답. 각 회차의 p95는 40ms, 67ms, 74ms로 네트워크 환경에 따라 달라질 수 있습니다. |
| 6.2.3 USB 연결과 메모리 | 5분간 21개 표본 모두 연결됨. 태블릿 앱 메모리(PSS)는 약 7.5MiB 증가해 장기 추적이 필요합니다. |
| 원격 입력 | 6.2.3에서 한글과 멀티터치의 Mac 실기 검사는 보류했습니다. [6.2.3 검증 기록](docs/remote-pad/verification-623.md) |
| 6.2.0 입력 검사 | 6.2.0에서 USB 및 Wi-Fi 연결, 클릭·스크롤과 드래그 중 전송 단절 확인. [검사 결과](dev-plan/implement_20261217_095620.md) |
| 이전 버전 기록 | 5.0.0에서 Codex 한도와 Grok 세션 토큰 수신, AI 공유 해제·복구, 카드 편집 확인. 양쪽 4.3.0으로 Wi-Fi 재연결, GPU·디스크 I/O·앱 순위, 음량·음소거, 음악 정보와 일시정지, 권한 해제 확인. 사진 배경·세로 130%는 이전 Agent와 확인 |

5.0.0에서 8시간 동안 수집한 479개 표본 모두 TCP 연결이 확인됐습니다. 표본 사이의 단절이나 매초 수신 여부는 판정할 수 없습니다. 전력 소모와 발열, 블루투스 장치별 동작, 구형 Android에서의 전체 화면 재생은 추가 검증이 필요합니다. [측정 기준과 한계](docs/guide.md#측정-기준)를 참고하세요.

<details>
<summary><strong>v2.5.0 검증 기록</strong></summary>

| v2.5.0 검증 항목 | 결과 |
| --- | --- |
| JVM 단위 테스트 | **153개 통과** · 실패 및 건너뜀 없음 |
| Android Lint / 개인용 APK | 문제 없음 / 빌드 성공 |
| Lenovo P11 · TB-J606F · Android 10 | v2.3.1에서 업데이트 후 기존 충전 기록과 권한 유지, 배터리 측정 재개 확인 |
| P11 저장공간 분석 | 자동 1회·수동 3회 오류 없음. 자정 전후 일별 집계, 크기·수정일 필터, 기기 내 중복 비교 확인 |
| 장기 동작 모의 테스트 | 24시간 분량의 표본 86,400개와 분석 1,440회로 검증했습니다. 실제 24시간 연속 운전과 장기 예측 정확도는 검증하지 않았습니다. |

P11에서는 GPU 클럭만 읽을 수 있어 사용률로 환산하지 않습니다.

</details>

<details>
<summary><strong>소스 구조와 테스트 위치</strong></summary>

| 영역 | 주요 파일 |
| --- | --- |
| 앱과 대시보드 | [MainActivity.kt](app/src/main/java/com/coredoit/panel/MainActivity.kt) · [Panel.kt](app/src/main/java/com/coredoit/panel/Panel.kt) |
| 갤러리·배경 음악 | [Gallery.kt](app/src/main/java/com/coredoit/panel/Gallery.kt) · [GallerySound.kt](app/src/main/java/com/coredoit/panel/GallerySound.kt) |
| 음악 재생·미디어 세션 | [MusicDeck.kt](app/src/main/java/com/coredoit/panel/MusicDeck.kt) · [MusicService.kt](app/src/main/java/com/coredoit/panel/MusicService.kt) |
| 전체 화면·배경 | [FullPlayer.kt](app/src/main/java/com/coredoit/panel/FullPlayer.kt) · [PlayerArtwork.kt](app/src/main/java/com/coredoit/panel/PlayerArtwork.kt) |
| 초기 설정·권한 | [DeviceProfile.kt](app/src/main/java/com/coredoit/panel/DeviceProfile.kt) · [AccessWizard.kt](app/src/main/java/com/coredoit/panel/AccessWizard.kt) |
| 분석과 주기 관리 | [FullScan.kt](app/src/main/java/com/coredoit/panel/FullScan.kt) · [ScanSession.kt](app/src/main/java/com/coredoit/panel/ScanSession.kt) · [AnalysisPanel.kt](app/src/main/java/com/coredoit/panel/AnalysisPanel.kt) |
| 저장공간 | [AppSpaceQuery.kt](app/src/main/java/com/coredoit/panel/AppSpaceQuery.kt) · [FileSpaceSource.kt](app/src/main/java/com/coredoit/panel/FileSpaceSource.kt) · [StorageDays.kt](app/src/main/java/com/coredoit/panel/StorageDays.kt) |
| 측정과 기록 | [BatteryHealth.kt](app/src/main/java/com/coredoit/panel/BatteryHealth.kt) · [BatteryWatchService.kt](app/src/main/java/com/coredoit/panel/BatteryWatchService.kt) · [SampleAudit.kt](app/src/main/java/com/coredoit/panel/SampleAudit.kt) |
| 조회 재사용 | [ScanCache.kt](app/src/main/java/com/coredoit/panel/ScanCache.kt) |
| 빌드와 테스트 | [app/build.gradle](app/build.gradle) · [단위 테스트](app/src/test/java/com/coredoit/panel/) |

</details>

---

[사용 가이드](docs/guide.md) · [브랜드 리소스](branding/README.md) · [Coredoit AI Studio](https://coredoit.com/)
