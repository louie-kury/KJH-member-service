# member-service 배포 가이드

회원 프로필을 다룹니다. `INTERNAL_JWT_SECRET`은 같은 환경의 Gateway와 동일한 값으로 설정합니다. UTF-8 기준 32바이트 이상이며 Base64 디코딩 없이 사용합니다. 개발·운영 키는 분리합니다.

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

## 설정을 바꾸는 방법

`deploy/service.yml` 에 컨테이너로 넣을 키를 적습니다. 값 자리는 `${변수이름}` 입니다. 배포할 때 GitHub Actions Environment `dev` 또는 `prod` 의 같은 이름 변수나 secret 이 그 자리에 들어갑니다. 비밀번호는 secret 으로 둡니다.

로컬 테스트는 저장소 루트의 `.env` 를 사용합니다. `.env.example` 을 `.env` 로 복사한 뒤 값을 채우고, 저장소 루트에서 다음을 실행합니다.

```bash
docker compose --env-file .env -f deploy/service.yml up
```

`.env` 는 커밋하지 않습니다. yml 에 `:-기본값` 이 있는 키는 `.env` 와 Actions 변수가 모두 없으면 그 기본값을 씁니다. `:?` 인 키는 값이 없으면 배포가 멈춥니다.

`SPRING_PROFILES_ACTIVE`, `EUREKA_CLIENT_SERVICEURL_DEFAULTZONE`, `EUREKA_INSTANCE_HOSTNAME`, `KAFKA_BOOTSTRAP_SERVERS`는 Variables로 설정할 수 있습니다. `SPRING_PROFILES_ACTIVE`, `KAFKA_BOOTSTRAP_SERVERS`는 필수이며, Eureka 주소와 등록 호스트 이름의 기본값은 각각 `http://eureka:8761/eureka/`, `member-service`입니다. `EUREKA_INSTANCE_PREFER_IP_ADDRESS`는 별도로 전달하지 않으며 기본값 `false`를 사용합니다.

자격증명이 포함된 주소는 Secret으로 관리합니다. `MEMBER_MONGODB_URI`에는 계정·비밀번호·DB 이름을 포함한 전체 연결 URI를 저장하고, `INTERNAL_JWT_SECRET`도 Secret으로 관리합니다. 두 값은 배포 시 필수입니다. 개발 워크플로는 `secrets.INTERNAL_JWT_SECRET`을 컨테이너에 전달합니다. 개발·운영이 같은 DB를 사용하면 개발 환경의 수정·삭제도 운영 데이터에 반영됩니다.

운영 워크플로는 새 Secret이 없으면 기존 `vars.MEMBER_INTERNAL_TOKEN_SECRET`, `secrets.MEMBER_INTERNAL_TOKEN_SECRET`, `secrets.INTERNAL_AUTH_SECRET` 순서로 선택해 `INTERNAL_JWT_SECRET`으로 전달합니다. 운영 Secret과 배포는 별도로 전환합니다.

변수·Secret 변경 후에는 재배포해야 컨테이너에 반영됩니다. `.env`는 GitHub Actions에 자동 전달되지 않으며 `bootRun`도 자동으로 읽지 않습니다.

배포는 이 저장소의 `deploy/service.yml` 만 사용하고, 네트워크 `louiekury-network` 에 붙습니다. 프로젝트 이름은 `deploy-service` 입니다. 바꾸려면 변수 `COMPOSE_PROJECT_NAME`, `DOCKER_NETWORK` 를 둡니다.

## 배포 확인

Actions 에서 개발 PC 배포 또는 운영 EC2 배포가 성공했는지 확인합니다. 실패 로그에는 비어 있는 키 이름만 나오고 값은 나오지 않습니다.
