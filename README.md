# APK Value Editor

Windows용 APK 실행/값 분석 도구의 초기 구현입니다.

## 현재 포함
- APK 드래그 앤 드롭 및 파일 선택
- APK 기본 구조 검사
- 포함된 Android Emulator SDK/system image를 이용한 가상 기기 생성 및 부팅
- ADB를 통한 APK 설치
- 패키지명 추출 후 앱 실행 시도
- Ctrl+Shift 클릭 좌표 선택용 편집 패널(UI 프로토타입)

## 중요한 한계
- 현재 emulator는 별도 창으로 실행됩니다. 앱 창 안에 완전히 임베드되는 기능은 아직 아닙니다.
- Ctrl+Shift 클릭 편집 패널은 클릭 좌표와 사용자가 입력한 숫자를 기록합니다. OCR 자동 인식은 미구현입니다.
- 실제 게임 내부 변수의 자동 탐색/수정은 미구현입니다. 화면에 표시된 숫자와 내부 변수는 일대일로 연결된다는 보장이 없고, APK만으로 모든 앱의 내부 값을 자동 변경할 수 없습니다.
- 개인 소유/개발 중인 앱을 대상으로 한 테스트를 전제로 합니다. 앱 보호, 프로세스 권한, 런타임 구조에 따라 추가 개발이 필요합니다.

## EXE 빌드
GitHub Actions의 **Build Windows Portable** workflow가 Windows runner에서 다음 작업을 합니다.
1. Python/PySide6 설치
2. Android SDK command-line tools, emulator, platform-tools, API 35 Google APIs x86_64 system image 설치
3. PyInstaller로 GUI 실행 파일 생성
4. SDK 런타임과 함께 Portable ZIP 업로드

Actions 탭에서 workflow 실행이 끝나면 Artifacts에서 `APK-Value-Editor-Windows`를 내려받습니다.
압축을 푼 뒤 `APK Value Editor.exe`를 실행하세요.

## PC 요구사항
- Windows 10/11 64-bit
- BIOS/Windows에서 가상화 기능 사용 가능해야 함
- 첫 실행 시 Android Emulator가 AVD를 생성하고 부팅하므로 시간이 걸릴 수 있음
- 배포 ZIP은 Android 시스템 이미지가 포함되어 크기가 큽니다.

이 저장소는 완성된 상용 에뮬레이터가 아니라 동작을 단계적으로 확장하는 개발용 MVP입니다.
