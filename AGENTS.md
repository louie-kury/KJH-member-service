# Member Service 작업 안내

## 작업을 시작할 때

- [README.md](README.md)에서 로컬 빌드, 앱 실행, MongoDB 연결 절차를 확인한다.
- [GitHub 이슈](https://github.com/louie-kury/KJH-member-service/issues)에서 해당 작업의 범위와 완료 기준을 확인한다.
- API 계약이나 수정 가능 필드에 미정 사항이 있으면 구현 전에 합의한다.

## 작업 지침

- Git 및 GitHub 작업은 `docs/git.md`를 따른다.
- 개발 절차와 작업 승인은 `docs/workflow.md`를 따른다.
- 코드 작성 및 수정 시 `docs/conventions.md`를 따른다.
- 파일 생성·이동, 계층 간 의존성 변경, 서비스 경계 변경 시 `docs/architecture.md`를 확인한다.
- 변경에 따른 검증 범위와 실행 방법은 [개발 워크플로](docs/workflow.md#변경에-따른-검증)를 따른다.
- 해당 작업에 필요한 문서만 확인하고, 관련 없는 문서 전체를 읽지 않는다.
- 해당 문서의 규칙과 기존 코드가 충돌하면 임의로 판단하지 말고 원인을 확인한다.

## Auth·Gateway 연동을 변경할 때

- Auth의 계정 UUID를 회원 프로필의 식별자로 사용한다.
- 내부 JWT 계약을 확인할 때는 Gateway 저장소의 `GatewayAuthenticationConfiguration`에서 공유 키 변환을, `HmacInternalTokenIssuer`에서 서명과 클레임을 확인한다.
- 보호된 프로필 요청의 수정 대상은 서명, 발급자, 대상 서비스, 만료 및 UUID 형식을 검증한 내부 JWT의 `sub`로 결정한다.

## 변경을 검증할 때

- JDK 17과 저장소의 Gradle Wrapper로 `build`를 실행한다. Windows에서는 `./gradlew.bat build`, macOS와 Linux에서는 `./gradlew build`를 사용한다.
- 프로필 수정이나 인증 계약을 변경했다면 로컬에서 Auth 로그인, Gateway 경유 PATCH, MongoDB 반영까지 확인한다.
- 토큰 누락, 잘못된 서명, 잘못된 대상 서비스의 요청이 거부되고 프로필 값이 그대로인지 확인한다.
- 실행한 검증과 결과를 관련 이슈나 PR에 기록한다. 토큰과 공유 시크릿은 기록에서 제외한다.
- 실행하지 못한 검증 항목은 성공한 것으로 간주하지 않는다.

## 구현 원칙

- 기존 프로젝트의 아키텍처와 코드 스타일을 우선적으로 따른다.
- 요구사항과 직접 관련된 범위만 수정한다.
- 기존 API 계약과 데이터 구조를 임의로 변경하지 않는다.
- 새로운 라이브러리나 의존성을 추가하기 전에 필요성을 검토한다.
- 기존 구현을 확인하지 않고 중복 기능을 만들지 않는다.
- 구현 범위에 영향을 주는 설계 변경은 작업 전에 승인을 받는다.
