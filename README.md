# World Finder Map (Minecraft Java 26.4 / Fabric)

기존 APK Value Editor 소스 대신 **World Finder Map** 프로젝트로 교체했습니다.

## 다운로드 및 빌드
- 전체 프로젝트: [WorldFinderMap-26.4-Fabric-source.zip](./WorldFinderMap-26.4-Fabric-source.zip)
- GitHub Actions는 main에 push되면 JDK 25 / Gradle 9.8.0으로 빌드하고, 성공 시 `world-finder-map-26.4` 아티팩트에 JAR을 올립니다.
- 저장소의 Actions 탭에서 최신 실행을 열고 Artifacts에서 JAR을 받으세요.

## OP 없이 검색되는 범위
모드는 `/locate` 명령을 보내거나 OP 권한을 요청하지 않습니다. 클라이언트가 서버에서 이미 받은 청크를 스캔하여 바이옴 샘플과 구조물 흔적을 기록합니다. 따라서 탐험한 적 없는 먼 지역의 구조물 위치를 서버 권한 없이 알아낼 수는 없습니다. 구조물 위치는 특정 블록 흔적을 이용한 근사치이며 오탐이 있을 수 있습니다.

기능 및 제한은 ZIP 안의 `README_KO.md`를 확인하세요.
