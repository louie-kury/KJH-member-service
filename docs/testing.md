# 테스트

JDK 17과 저장소의 Gradle Wrapper를 사용한다. Windows Git Bash에서는 `./gradlew.bat`을 사용한다.
`JAVA_HOME`이 다른 JDK를 가리키면 현재 터미널에서 실제 JDK 17 설치 경로로 지정한다.

```bash
export JAVA_HOME='C:/Program Files/Java/jdk-17'
./gradlew.bat --version
```

출력의 Launcher JVM과 Daemon JVM이 JDK 17인지 확인한다.

```bash
./gradlew.bat build
```

기본 실행은 JWT 검증, 웹 API, 실제 HTTP Swagger 조회와 Eureka Client 등록 테스트를 수행한다.
Swagger·등록 테스트는 모의 저장소와 로컬 HTTP Eureka 수신기를 사용하며 실제 Eureka 서버나 Gateway를 검증하지 않는다.
실제 MongoDB 통합 테스트는 환경 변수가 없으면 건너뛴다.
MongoDB를 포함한 검증은 다음과 같이 실행한다.

```bash
docker compose up -d --wait
MEMBER_MONGO_TEST_URI='mongodb://127.0.0.1:27018/?serverSelectionTimeoutMS=3000' ./gradlew.bat build
```

이전에 같은 코드의 검사를 환경 변수 없이 실행했다면 관련 테스트를 강제로 다시 실행한다.

```bash
MEMBER_MONGO_TEST_URI='mongodb://127.0.0.1:27018/?serverSelectionTimeoutMS=3000' ./gradlew.bat test --rerun-tasks
```

통합 테스트는 `member_it_<임의 UUID>` DB를 만들고 완료 시 해당 DB만 삭제한다.
연결 사용자는 테스트 DB 생성·삭제와 인덱스 생성 권한이 필요하다. 앱 DB와 기존 테스트 계정은 변경하지 않는다.

## 테스트 작성 기준

- 운영 코드에 대응하는 `src/test/java` 패키지에서 관찰 가능한 API·저장 동작을 검증한다.
- 정상 요청뿐 아니라 인증·권한·입력 오류 시 유스케이스 미호출과 데이터 보존을 확인한다.
- MongoDB 통합 테스트는 생성 재시도, 대소문자 중복, 원자적 PATCH, 동시 생성·수정을 확인한다.
- 팔로우 테스트는 양방향 목록·수, 같은 시각의 커서 페이지네이션, 프로필 일괄 조회, 조회 인증·입력 오류를 확인한다.
- MongoDB `explain`으로 양방향 목록 인덱스 사용과 전체 스캔·메모리 정렬 부재를 확인한다.
- 테스트 토큰은 실행 중 생성하며 실제 토큰과 공유 시크릿을 결과에 기록하지 않는다.
- MockMvc 검증과 실제 HTTP·Auth·Gateway 연동 검증을 구분한다.
- OpenAPI의 요청·응답 스키마, Swagger UI·설정·정적 리소스, 문서 유사 경로의 인증 차단을 확인한다.
- Eureka Client가 설정된 서비스 이름·호스트와 실제 HTTP 수신 포트를 등록하는지 확인한다.

실제 연동 환경에서는 Member를 Eureka에 등록한 뒤 Gateway의 `/swagger-services-config` 목록과
`/member-service/api/docs`의 200 응답, Gateway Swagger의 문서 표시를 확인한다.
실행 주소·배포 버전·상태 코드와 미실행 범위를 기록하며, 토큰·서버 키는 기록하지 않는다.

Auth #40과 Gateway #25 구현 이후 가입 → 로그인 → Gateway 경유 조회·PATCH → MongoDB 반영을 확인한다.
토큰 누락·잘못된 서명·잘못된 대상·생성 권한 누락 요청이 거부되고 저장 값이 유지되는지도 확인한다.
