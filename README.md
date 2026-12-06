# Member Service

## 로컬 실행

JDK 17과 Docker Compose가 필요합니다. Gradle Wrapper는 Gradle 8.14.3을 사용하며, 앱은 Spring Boot 4.1.2를 사용합니다. Atlas 8.0.39는 Atlas 전용 릴리스이므로 로컬에서는 MongoDB Community 8.0.38을 사용합니다.

`JAVA_HOME`이 JDK 17을 가리키는지 확인한 뒤 저장소 루트에서 아래 명령을 실행합니다. macOS와 Linux에서는 `./gradlew`를 사용합니다.

앱 실행에는 Gateway의 `gateway.auth.internal-token-secret`과 동일한 값을
`MEMBER_INTERNAL_TOKEN_SECRET` 환경 변수로 지정해야 합니다. UTF-8 기준 32바이트 이상이어야 하며
Base64 디코딩 없이 사용합니다. 설정이 없거나 짧으면 앱 기동을 거부합니다.
토큰과 실제 시크릿은 Git·로그·이슈에 기록하지 않습니다.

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

## 프로필 API

Gateway에서 `GET`, `PATCH /member-service/api/members/me`를 호출합니다.
생성·닉네임 조회는 Auth 서비스 권한이 필요한 내부 API입니다.
요청·응답과 JWT 권한은 [API 계약](docs/api.md), 검증 명령은 [테스트](docs/testing.md)를 참고합니다.
기존 Auth 테스트 계정은 이관하지 않으며 신규 가입 연동은 Auth #40·Gateway #25 구현이 필요합니다.

## 내 PC Swagger

앱 실행 후 `http://localhost:8082/swagger-ui/index.html`에서 API 문서를 확인합니다.
OpenAPI JSON은 `http://localhost:8082/api/docs`, UI 설정은 `/api/docs/swagger-config`에서 제공합니다.
포트를 변경했다면 URL에도 같은 포트를 사용합니다. 문서 조회에는 인증 토큰이 필요하지 않지만,
앱 기동에는 기존 내부 토큰 시크릿과 MongoDB 연결이 필요합니다.

Member를 직접 호출하는 Swagger에서는 `internalToken`에 Gateway가 발급한 내부 JWT를
Bearer 접두사 없이 입력합니다. Auth RS256 Access Token을 Member에 직접 보내지 않습니다.
Gateway Swagger의 사용자 API는 `gatewayBearer`에 Auth Access Token을 입력합니다.
Auth 전용 생성·닉네임 조회는 Gateway 경유 시 `authServiceKey`, Member 직접 호출 시 해당 권한의
서비스 내부 JWT를 사용합니다. 실제 토큰과 서비스 키는 공유 문서·스크린샷·로그에 남기지 않습니다.
Swagger의 인증 입력은 페이지 메모리에서만 사용하며 공용 PC에서는 사용 후 페이지를 닫습니다.

PATCH는 한 항목 이상을 보내야 합니다. 생략한 항목은 유지하며 상태 메시지·이미지는 `null`로
비울 수 있습니다. 이미지 URL 문자열 설정은 아직 지원하지 않습니다.
문서·UI 추가는 기존 프로필·내부 API의 인증·권한을 해제하지 않습니다.

## 내 PC Eureka·Gateway 연동

Eureka 등록은 기본 비활성입니다. 내 PC PowerShell에서 실제 Eureka 주소와 Gateway가 접근할 수 있는
Member 호스트를 지정한 뒤 실행합니다. 아래 호스트는 예시이므로 실행 환경에 맞게 바꿉니다.

```powershell
$env:MEMBER_EUREKA_ENABLED = 'true'
$env:MEMBER_EUREKA_URL = 'http://localhost:8761/eureka/'
$env:MEMBER_EUREKA_HOSTNAME = '192.168.0.10'
.\gradlew.bat bootRun
```

`MEMBER_SERVER_PORT`의 실제 수신 포트가 등록됩니다. Gateway가 Docker나 다른 PC에서 실행된다면
Member 주소를 `localhost`로 등록하지 않습니다. 컨테이너 실행 시에는 같은 네트워크에서 해석 가능한
Member 호스트와 컨테이너 수신 포트를 사용합니다. 배포 서버의 환경변수·네트워크·포트 공개는
해당 배포 설정 담당자와 별도로 맞춥니다. Eureka 주소에 자격증명이 있다면 비밀값 관리 경로로 주입합니다.

등록 이후 Gateway의 `/swagger-services-config` 목록에 `member-service`가 나타나고,
`/member-service/api/docs`가 200을 반환하면 Gateway Swagger에서 문서를 읽을 수 있습니다.
Gateway는 문서의 서버 경로를 `/member-service`로 보정하며 별도 문서 목록 추가는 필요하지 않습니다.
`Failed to load API definition`이 나타나면 브라우저 Network에서 위 문서 요청의 상태를 확인합니다.
서비스 미등록·문서 부재는 404, 후속 비정상 응답은 502, 연결·서비스 사용 불가는 503,
조회 시간 초과는 504로 구분합니다. 실제 오류 코드 지원은 배포된 Gateway 버전을 확인합니다.

문서와 Eureka 등록은 신뢰한 개발 네트워크에서 사용합니다. 운영 외부 노출·직접 접근 제한은
별도 배포 정책을 따르며, 이번 설정만으로 운영 공개를 허용하지 않습니다.
