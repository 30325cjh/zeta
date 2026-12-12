# World Finder Map (Minecraft Java 26.4 / Fabric)

기존 파일을 World Finder Map 프로젝트로 교체했습니다.

## 소스 받기
- [WorldFinderMap-26.4-Fabric-source.tar.gz](./WorldFinderMap-26.4-Fabric-source.tar.gz)
- 압축을 푼 폴더에서 JDK 25와 Gradle 9.8.0으로 `gradle clean build`를 실행합니다.

## 자동 빌드
main 브랜치에 push하거나 Actions에서 수동 실행하면 GitHub Actions가 JDK 25 / Gradle 9.8.0으로 빌드하고 성공한 경우 `world-finder-map-26.4` 아티팩트를 업로드합니다. 저장소의 Actions 탭에서 실행을 열고 Artifacts에서 JAR을 받으세요.

## OP 없이 동작하는 방식과 제한
모드는 `/locate` 명령을 보내거나 OP 권한을 요청하지 않습니다. 클라이언트가 서버에서 이미 받은 청크를 스캔해 바이옴 샘플과 구조물 흔적을 기록합니다. 따라서 아직 탐험하지 않은 먼 지역의 정확한 구조물 위치를 서버 권한 없이 알아낼 수는 없습니다. 구조물 위치는 특정 블록 흔적을 이용한 근사치이고 오탐이 생길 수 있습니다.

자세한 범위와 한계는 소스 아카이브에 포함된 README_KO.md를 확인하세요.
