# Coredoit Panel

## 실행 아이콘

![원형, 둥근 사각형, 단색, 48px 크기의 실행 아이콘](panel-launcher.png)

노란 바탕에 가로로 놓인 태블릿을 그렸다. 화면 속 노을과 산은 디지털 액자를, 음표는 음악 플레이어를 나타낸다.

- [적응형 아이콘](../app/src/main/res/mipmap-anydpi/ic_launcher.xml)은 일반 아이콘과 원형 아이콘에 공통으로 적용된다.
- [컬러 도안](../app/src/main/res/drawable/ic_panel.xml)과 [단색 도안](../app/src/main/res/drawable/ic_panel_mono.xml)은 108 × 108 좌표계에서 중앙 지름 66 안에 들어간다. 테마 아이콘 색상은 기기 설정에 따라 달라진다.

## Coredoit 로고

내비게이션과 앱 시작 배경에는 [Coredoit AI Studio](https://coredoit.com/)의 [원본 로고](https://coredoit.com/logo.svg)를 Android VectorDrawable로 옮겨 사용한다. 알림에는 Android가 색을 입히는 단색 C 마크를 쓴다. 모든 리소스는 APK에 포함된다.

- [logo.svg](logo.svg)의 viewBox는 0 0 64 64, 배경은 #FFD400, 모서리 반경은 14, 마크는 검정색에 불투명도 92%다.
- SHA-256 `08b68066b8de473d3f9d1f55924fa5d87d4073d09f90c16901dde668dbed7cb7`
