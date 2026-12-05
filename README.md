# Member Service

## 로컬 실행

JDK 17과 Docker Compose가 필요합니다. Gradle Wrapper는 Gradle 8.14.3을 사용하며, 앱은 Spring Boot 4.1.2를 사용합니다. Atlas 8.0.39는 Atlas 전용 릴리스이므로 로컬에서는 MongoDB Community 8.0.38을 사용합니다.

`JAVA_HOME`이 JDK 17을 가리키는지 확인한 뒤 저장소 루트에서 아래 명령을 실행합니다. macOS와 Linux에서는 `./gradlew`를 사용합니다.

```powershell
docker compose up -d --wait
.\gradlew.bat build
.\gradlew.bat bootRun
```

기본 HTTP 포트는 `8082`, 기본 MongoDB URI는 `mongodb://127.0.0.1:27018/member_service`입니다. 각각 `MEMBER_SERVER_PORT`, `MEMBER_MONGODB_URI` 환경 변수로 바꿀 수 있습니다.

앱 로그에서 `Started MemberApplication`과 MongoDB 드라이버의 `Monitor thread successfully connected`를 확인합니다. MongoDB 자체 연결은 별도 터미널에서 아래 명령으로 확인할 수 있습니다.

```powershell
docker compose exec mongo mongosh --quiet --eval 'db.adminCommand({ping:1})'
```

종료하려면 앱을 `Ctrl+C`로 중단한 뒤 `docker compose down`을 실행합니다. MongoDB 데이터는 Compose 볼륨에 보관됩니다.
