# member-service 배포 가이드

회원 프로필을 다룹니다. `INTERNAL_JWT_SECRET`은 같은 환경의 Gateway와 동일한 값으로 설정합니다. UTF-8 기준 32바이트 이상이며 Base64 디코딩 없이 사용합니다. 개발·운영 키는 분리합니다.

`MEMBER_MEDIA_JWT_SECRET`은 같은 환경의 미디어 서비스와만 동일한 값으로 설정합니다. 프로필 사진 연결 토큰의 서명 키이며 Gateway 등 다른 서비스에는 넣지 않습니다. 형식 규칙은 `INTERNAL_JWT_SECRET`과 같고 두 키는 서로 다른 값을 씁니다.

공통 절차는 [서비스별 배포 가이드](https://github.com/louie-kury/louie-kury-document/blob/dev/docs/deploy/서비스별-배포-가이드.md)에 있습니다.

## 이 서비스

| 항목 | 값 |
| --- | --- |
| 저장소 | `KJH-member-service` |
| Compose 서비스 이름 | `member-service` |
| 컨테이너 이름 | `member-service` |
| 이미지 | `DOCKER_USERNAME/member` 또는 변수 `IMAGE_REPOSITORY` |
| 포트 | 호스트 포트 없음 |
| 개발 배포 | `dev` 브랜치 push, Environment `dev` |
| 운영 배포 | `main` 브랜치 push, Environment `prod` |

## 배포 이미지와 실패 처리

CI는 이미지에 `latest`와 `sha-<커밋 SHA>` 태그를 게시합니다. 자동 배포는 해당 빌드의 digest를 전달받아 `저장소@sha256:...`로 배포하므로 다른 브랜치의 게시가 운영 이미지를 바꾸지 않습니다.

수동 실행은 선택한 브랜치의 현재 커밋에 해당하는 `sha-<커밋 SHA>` 태그를 사용합니다. 해당 커밋의 이미지 게시가 먼저 성공해야 합니다. `IMAGE_TAG`는 더 이상 사용하지 않습니다. `IMAGE_REPOSITORY`를 지정한다면 CI가 게시한 이미지 저장소와 같아야 합니다.

운영 배포는 파일 전송·Compose 실패 시에도 원격 임시 디렉터리를 정리하고 원래 실패 코드를 유지합니다. SSH 연결 장애로 정리 명령을 실행하지 못하면 배포를 실패로 표시하며 서버에서 임시 파일을 확인해야 합니다. 컨테이너 교체 실패 시 이전 버전 자동 복구는 하지 않습니다.

회귀 검사는 Bash에서 `bash .github/tests/deploy.sh`로 실행합니다. 실제 SSH·SCP·Docker 대신 대체 명령으로 성공·전송 실패·원격 실행 실패·Compose 실패의 종료 코드와 파일 삭제를 확인합니다.

## 설정을 바꾸는 방법

`deploy/service.yml` 에 컨테이너로 넣을 키를 적습니다. 값 자리는 `${변수이름}` 입니다. 배포할 때 GitHub Actions Environment `dev` 또는 `prod` 의 같은 이름 변수나 secret 이 그 자리에 들어갑니다. 비밀번호는 secret 으로 둡니다.

로컬 테스트는 저장소 루트의 `.env` 를 사용합니다. `.env.example` 을 `.env` 로 복사한 뒤 값을 채우고, 저장소 루트에서 다음을 실행합니다.

```bash
docker compose --env-file .env -f deploy/service.yml up
```

`.env` 는 커밋하지 않습니다. yml 에 `:-기본값` 이 있는 키는 `.env` 와 Actions 변수가 모두 없으면 그 기본값을 씁니다. `:?` 인 키는 값이 없으면 배포가 멈춥니다.

`SPRING_PROFILES_ACTIVE`, `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE`, `EUREKA_INSTANCE_HOSTNAME`, 개발용 `KAFKA_BOOTSTRAP_SERVERS`는 Variables로 설정할 수 있습니다. 운영 Kafka는 기본적으로 `172.31.39.32:9092`를 사용하며 `MEMBER_PROD_KAFKA_BOOTSTRAP_SERVERS` Variable로 변경할 수 있습니다. `SPRING_PROFILES_ACTIVE`는 필수이며, Eureka 주소와 등록 호스트 이름의 기본값은 각각 `http://eureka:8761/eureka/`, `member-service`입니다. `EUREKA_INSTANCE_PREFER_IP_ADDRESS`는 별도로 전달하지 않으며 기본값 `false`를 사용합니다.

자격증명이 포함된 주소는 Secret으로 관리합니다. `MEMBER_MONGODB_URI`에는 계정·비밀번호·DB 이름을 포함한 전체 연결 URI를 저장하고, `INTERNAL_JWT_SECRET`도 Secret으로 관리합니다. 두 값은 배포 시 필수입니다. 개발 워크플로는 `secrets.INTERNAL_JWT_SECRET`을 컨테이너에 전달합니다. 개발·운영이 같은 DB를 사용하면 개발 환경의 수정·삭제도 운영 데이터에 반영됩니다.

운영 워크플로는 새 Secret이 없으면 기존 `vars.MEMBER_INTERNAL_TOKEN_SECRET`, `secrets.MEMBER_INTERNAL_TOKEN_SECRET`, `secrets.INTERNAL_AUTH_SECRET` 순서로 선택해 `INTERNAL_JWT_SECRET`으로 전달합니다. 운영 Secret과 배포는 별도로 전환합니다.

공유 DB의 outbox는 운영 인스턴스 한 곳에서만 발행합니다. 워크플로가 `MEMBER_OUTBOX_RELAY_ENABLED`를 개발에서는 `false`, 운영에서는 `true`로 고정해 전달하며, GitHub Variable을 추가할 필요는 없습니다. 앱과 Compose의 기본값은 `false`입니다. 비활성 인스턴스는 발행기 빈을 생성하지 않으므로 outbox 조회·전송·발행 완료 처리를 하지 않습니다. 개발 요청으로 저장한 이벤트도 운영 발행기가 운영 Kafka로 전송합니다. 운영 발행기가 중단되면 이벤트는 공유 outbox에 남았다가 운영 복구 후 발행됩니다. 운영 인스턴스를 늘릴 때도 같은 DB의 발행기는 한 곳에서만 켭니다.

전환할 때는 기존 개발 발행기를 먼저 중지하거나 새 이미지로 개발 배포를 완료해 비활성화한 뒤 운영을 배포합니다. 이전 이미지의 개발 앱은 새 환경변수를 지원하지 않으므로 값만 추가해서는 발행을 막을 수 없습니다. 이미 다른 Kafka로 발행 완료 처리된 이벤트는 이 설정 변경으로 복구되지 않으므로 기존 데이터의 재처리 여부는 별도로 확인합니다.

변수·Secret 변경 후에는 재배포해야 컨테이너에 반영됩니다. `.env`는 GitHub Actions에 자동 전달되지 않으며 `bootRun`도 자동으로 읽지 않습니다.

배포는 이 저장소의 `deploy/service.yml` 만 사용하고, 네트워크 `louiekury-network` 에 붙습니다. 프로젝트 이름은 `deploy-service` 입니다. 바꾸려면 변수 `COMPOSE_PROJECT_NAME`, `DOCKER_NETWORK` 를 둡니다.

## MongoDB 필수 인덱스

기동 시 프로필·팔로우·outbox 인덱스의 이름, 키 순서·방향, 고유성, TTL 및 관련 옵션을 실제 DB와 대조합니다. 정확한 인덱스가 이미 있으면 생성 권한 없이 기동합니다. 누락된 인덱스는 생성하고 다시 검증합니다. 조회·생성 권한이 없거나 기존 인덱스 설정이 다르면 기동을 중단합니다.

인덱스 생성은 개별적으로 반영되며 뒤 인덱스 검증에 실패해도 앞서 생성한 인덱스는 유지합니다. 동일 정의의 동시 생성은 MongoDB의 멱등 생성을 따릅니다. 기존 인덱스를 자동 삭제하거나 변경하지 않습니다. 권한을 제한한 운영 계정은 인덱스 조회 권한이 필요하며, 누락된 인덱스는 관리 계정으로 사전에 생성해야 합니다. 불일치 시 데이터 영향을 확인한 뒤 별도 인덱스 변경 절차를 진행합니다.

## 배포 확인

Actions 에서 개발 PC 배포 또는 운영 EC2 배포가 성공했는지 확인합니다. 실패 로그에는 비어 있는 키 이름만 나오고 값은 나오지 않습니다.
