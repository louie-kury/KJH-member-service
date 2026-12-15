# Member Service 아키텍처

Member Service는 Auth 계정 UUID에 대응하는 회원 프로필을 MongoDB에 저장하고, Gateway를 통해 들어온 초기 프로필 생성과 본인 프로필 조회·수정 요청을 처리하는 서비스다.

## 현재 구현

단일 Gradle 모듈 `member-service`를 사용한다. 루트 패키지는 `com.kjh.member`이며, 현재 Java 진입점은 `MemberApplication`이다. Spring MVC와 Spring Data MongoDB를 사용하며 초기 프로필 생성, 본인 조회·수정, 닉네임 중복 조회와 내부 JWT 검증을 구현한다. 상세 계약은 [API 계약](api.md)을 따른다.

로컬 포트, MongoDB 연결 설정과 실행 방법은 [README.md](../README.md#로컬-실행)를 참고한다.

## 서비스 경계와 요청 흐름

| 서비스 | 책임 |
| --- | --- |
| Auth | 로그인, 계정 UUID 관리, Access JWT 발급 |
| Gateway | Access JWT 검증, 내부 JWT 발급, Auth 서비스 자격 검증과 Member 라우팅 |
| Member | 내부 JWT 검증, 인증된 계정의 프로필 조회·수정, Auth 전용 생성·닉네임 조회, MongoDB 저장 |

1. 클라이언트는 Auth에 로그인해 Access JWT를 발급받고 Gateway의 `GET /member-service/api/members/me`, `PATCH /member-service/api/members/me`을 호출한다.
2. Gateway는 Access JWT를 검증하고 `X-Internal-Token`에 내부 JWT를 담아 Member의 같은 경로(`/member-service` 제외)로 전달한다.
3. Member의 HTTP 인증 경계는 내부 JWT를 검증하고 인증된 계정 UUID를 제공한다. 웹 어댑터는 이 UUID와 수정 요청을 프로필 유스케이스에 전달한다.
4. 프로필 유스케이스는 검증된 내부 JWT의 `sub`에서 전달받은 UUID로 본인 프로필의 허용 필드만 갱신한다. 수정 요청에는 handle을 받지 않는다.

Auth는 Gateway가 발급한 서비스 토큰으로 `POST /api/internal/profiles/{accountId}`를 호출한다. Member는 Auth 신원과 생성 권한을 검증한 뒤 초기 닉네임을 저장한다. 같은 UUID의 재호출은 기존 프로필을 보존한다. 닉네임 중복 조회에는 별도 읽기 권한을 사용한다. Auth 호출 연동과 Gateway 서비스 토큰 발급은 Auth #40·Gateway #25의 범위다. 기존 Auth 테스트 계정은 이관하지 않으며 신규 가입부터 적용한다. 운영 배포는 별도 작업이다.

## 헥사고날 패키지 구조

프로필 기능을 추가할 때 `com.kjh.member.profile` 아래에 필요한 패키지만 만든다. 내부 JWT 검증 구현은 `com.kjh.member.security`에 둔다.

[클린 아키텍처 예제](https://github.com/wikibook/clean-architecture-2nd/tree/f6ca95d9cc31b6d25059f4a5b91cdfdd8872a22e/src/main/java/io/reflectoring/buckpal)의 어댑터, 입력·출력 포트, 도메인 모델·서비스 배치를 참고한다. 영속성 구현은 Spring Data MongoDB를 사용한다.

아래는 구현된 주요 패키지 배치다. 공통 HTTP 성공·오류 응답과 예외 처리는 `common.adapter.in.web`에 둔다.

```text
com.kjh.member
├── MemberApplication.java
├── common.adapter.in.web
├── security
└── profile
    ├── adapter
    │   ├── in.web
    │   ├── out.media
    │   └── out.mongo
    └── application
        ├── domain
        │   ├── model
        │   └── service
        └── port
            ├── in
            └── out
```

`follow`도 같은 구조를 사용한다. `withdrawal`은 `application.domain.service`와 `application.port.in`만 둔다.

| 위치 | 책임 |
| --- | --- |
| `profile.adapter.in.web` | 인증 결과에서 받은 계정 UUID와 HTTP 요청에서 변환한 수정 명령을 입력 포트에 전달하고, 결과를 HTTP 응답으로 변환한다. |
| `profile.application` | 프로필 수정 유스케이스의 진입점과 업무 규칙을 둔다. 전달받은 계정 UUID를 기준으로 수정 요청을 처리한다. |
| `profile.application.port.out` | 계정 UUID 기준의 프로필 갱신 계약을 정의한다. |
| `profile.adapter.out.mongo` | MongoDB 문서 매핑과 갱신을 담당한다. 문서 부재와 DB 장애를 구분해 호출자에게 전달한다. |
| `security` | HTTP 인증 경계에서 JJWT로 내부 JWT를 검증하고 인증된 계정 UUID를 제공한다. |

## 계층별 책임과 의존성

- 컨트롤러는 입력 포트를 호출하고, 애플리케이션은 도메인·내부 모델·출력 포트를 사용한다. MongoDB 어댑터는 출력 포트를 구현한다.
- 도메인은 불변식과 핵심 업무 규칙을 관리하며, 애플리케이션은 유스케이스의 전제조건과 처리 순서를 관리한다.
- 도메인은 JDK와 기술 독립적인 도메인 타입을 사용한다. JJWT 의존성은 `security`에 두고, 프로필 애플리케이션과 도메인에는 인증된 계정 UUID만 전달한다. HTTP와 MongoDB의 구체 타입은 해당 어댑터에서 처리한다.
- 실제 책임이 생길 때 포트와 어댑터를 추가한다.

## 팔로우 저장·도메인 (#7)

`com.kjh.member.follow`도 입력 포트, 도메인 서비스·모델, 출력 포트, MongoDB 어댑터로 나눈다.
`FollowService`는 기존 `ProfileStorePort`로 요청자와 대상 프로필의 존재를 확인하고,
`FollowStorePort`로 관계를 생성·삭제한다. 자기 자신 팔로우는 저장 전에 거부한다.
팔로우·언팔로우 재요청은 성공으로 처리하며 반환값은 실제 관계 변경 여부를 나타낸다.
언팔로우는 프로필 존재 검사 없이 지정한 방향의 관계만 삭제한다.

`follows` 컬렉션은 MongoDB가 생성하는 `_id`와 `followerId`, `followingId`, `createdAt`을 저장한다.
UUID는 표준 문자열로, 생성 시각은 `Instant`에 대응하는 BSON Date로 저장한다.
`(followerId, followingId)` 유니크 인덱스와 두 필드의 동등 조건 upsert로 중복·동시 생성을 방지한다.
새 관계는 먼저 `pendingUntil`(생성 시각 + 10분)과 요청별 `pendingToken`을 가진 대기 상태로 저장하고, 두 프로필 재확인 후 두 필드를 제거해 확정한다.
확정과 대기 삭제는 같은 `pendingToken`을 가진 대기 문서에만 적용되므로, 한 요청이 다른 요청이 새로 만들거나 이어받은 대기 관계를 확정·삭제하지 않는다.
목록·수 조회는 `pendingUntil`이 없는 확정 관계만 반환한다. 확정되지 않은 대기 관계는 `ttl_follow_pending`
TTL 인덱스(`expireAfterSeconds=0`)로 MongoDB가 삭제한다. 운영 DB 계정에 인덱스 생성 권한이 없으면 이 인덱스를 직접 생성한다.
생성 시각은 `$setOnInsert`로 최초 생성 때만 기록하며, 재요청은 기존 시각을 보존한다.
해제 후 다시 팔로우하면 새 생성 시각을 기록한다. 인덱스 생성 실패는 앱 시작을 실패시킨다.

`FollowController`는 내부 JWT에서 제공된 요청자 UUID와 경로의 대상 UUID를 `ManageFollowUseCase`에 전달한다.
인증 필터는 사용자 토큰의 팔로우 `POST`·언팔로우 `DELETE`만 추가로 허용하고, 서비스 토큰은 거부한다.
최초 요청과 재요청은 모두 `200`과 공통 `SuccessResponse`를 반환한다.
`data.following`은 요청 처리 후 팔로우 상태이며, 팔로우는 `true`, 언팔로우는 `false`다. 오류 계약은 [API 계약](api.md#팔로우언팔로우-7)을 따른다.
`FollowReadController`는 로그인한 사용자의 본인·다른 회원 목록과 수 조회를 `ReadFollowUseCase`에 전달한다.
`ReadFollowService`는 조회 대상 프로필을 확인하고 관계 한 페이지를 읽은 뒤 상대 프로필을 한 번에 조회한다.
목록은 상대 UUID·관계 생성 시각·닉네임·이미지 URL을 반환한다. 상대 프로필이 없으면 관계를 보존하고 표시 필드만 null로 둔다.

팔로잉 인덱스는 `(followerId ASC, createdAt DESC, _id DESC)`,
팔로워 인덱스는 `(followingId ASC, createdAt DESC, _id DESC)`다. 유니크 관계 인덱스도 유지한다.
목록은 `limit + 1`건만 읽어 다음 페이지를 판정한다. 다음 커서는 마지막 반환 관계의 시각과 ID를 담으며,
그보다 오래된 시각 또는 같은 시각의 작은 ID만 조회한다. 프로필 일괄 조회는 기존 `_id` 인덱스를 사용한다.
수 조회는 방향별 인덱스의 선두 필드로 집계한다. 페이지·프로필·두 수를 하나의 DB 스냅샷으로 묶지는 않는다.
차단·비공개·승인 정책과 피드·알림 연동은 포함하지 않는다.

## 탈퇴 회원 정리 (#27)

`com.kjh.member.withdrawal`은 `WithdrawMemberUseCase`와 `WithdrawalService`만 둔다.
HTTP 진입점은 같은 경로의 내부 프로필 API와 함께 `ProfileController`의 `DELETE /api/internal/profiles/{accountId}`에 둔다.
`WithdrawalService`는 기존 `ProfileStorePort.withdraw`와 `FollowStorePort.deleteAll`을 이 순서로 호출한다.

- 프로필은 삭제하지 않고 `withdrawnAt`을 가진 tombstone으로 남긴다. 닉네임·상태 메시지·이미지 URL은 제거하고,
  `nicknameKey`를 `withdrawn:{UUID}`로 바꿔 유일 인덱스를 유지한 채 닉네임을 해제한다. 닉네임 형식에는 `:`가 없어 실제 닉네임과 충돌하지 않는다.
  `handle`·`handleKey`는 제거한다. `uk_profile_handle`은 sparse 유일 인덱스라 handle 없는 tombstone끼리 충돌하지 않는다.
- tombstone 기록은 단일 문서 upsert라 원자적이며 이 시점부터 프로필 조회·목록·수정·팔로우 대상에서 제외된다.
  프로필이 없던 계정도 tombstone을 남겨 늦게 도착한 초기 프로필 생성을 막는다. `withdrawnAt`은 최초 시각을 유지한다.
- 관계 정리는 `followerId` 또는 `followingId`가 해당 UUID인 문서를 삭제한다. 두 단계를 하나의 트랜잭션으로 묶지 않고, 두 단계 모두 멱등이므로 부분 실패는 Auth 재시도로 수렴한다.
- 팔로우가 프로필 확인 후 탈퇴 정리가 끝난 뒤 저장되는 경쟁은 대기 저장으로 처리한다. `FollowService`는 대기 관계 저장 후 두 프로필을 다시 확인하고,
  탈퇴했거나 조회가 실패하면 대기 관계를 삭제하고 오류로 응답한다. 이 삭제까지 실패해도 대기 관계는 노출되지 않고 TTL로 삭제되므로 Auth 재시도 없이 정리된다.
  재확인 후 확정 전에 탈퇴 정리가 관계를 삭제했거나 다른 요청이 대기 관계를 이어받았으면 자신의 토큰으로 확정할 문서가 없으므로 `503`으로 응답한다.
  클라이언트 재시도는 탈퇴 시 `404`, 다른 요청이 확정했으면 기존 관계로 성공한다.
- 재가입 계정은 새 UUID를 사용하므로 tombstone과 정리 대상에 포함되지 않는다.

## Kafka 이벤트 발행 (#29)

이벤트 계약은 [API 계약](api.md#kafka-이벤트-발행-29)을 따른다. 이 절은 발행 구현(#33)의 저장·발행 방식을 정한다.

- 상태 변경과 이벤트 기록은 Outbox로 묶는다. 유스케이스는 프로필·팔로우 문서 변경과 같은 MongoDB 트랜잭션에서 `outbox` 컬렉션에 이벤트를 저장한다.
  저장소 커밋이 실패하면 이벤트도 남지 않고, 커밋된 변경은 이벤트를 잃지 않는다. Kafka 장애는 API 응답을 실패로 바꾸지 않는다.
- outbox 문서는 공통 ERD의 outbox 컬럼과 같이 `eventId`, `eventType`, `aggregateUuid`, `payload`, `occurredAt`, `publishedAt`을 가진다.
  `eventId`는 저장할 때 발급하고 재발행해도 바꾸지 않는다. `occurredAt`은 상태 변경 커밋 시각이다.
- 발행기는 `publishedAt`이 없는 이벤트를 `aggregateUuid`별 저장 순서대로 Kafka에 보내고 브로커 확인 후 `publishedAt`을 기록한다.
  확인 전 실패는 같은 `eventId`로 재시도하며, 기록 전 장애로 생기는 중복은 소비자의 `eventId` 중복 제거로 처리한다.
  같은 `aggregateUuid`에서 앞 이벤트가 발행되지 않았으면 뒤 이벤트를 먼저 보내지 않는다.
- 발행 조건은 저장소 연산 결과로 판단한다. 생성·언팔로우는 기존 포트의 `boolean` 결과, 수정은 실제 값 변경 여부, 탈퇴는 최초 tombstone 기록 여부,
  팔로우는 대기 관계 확정 성공을 기준으로 한다. 수정은 같은 트랜잭션에서 변경 전 값과 비교하고, `ProfileStorePort.withdraw`는 최초 기록이면 `true`를,
  `FollowStorePort.delete`는 확정 관계를 지웠을 때만 `true`를 반환한다. 생성은 `$setOnInsert` upsert로 기존·탈퇴 UUID를 오류 없이 건너뛴다.
- 탈퇴는 tombstone 기록과 `withdrawn` 이벤트 저장을 같은 트랜잭션으로 묶는다. 팔로우 관계 삭제는 기존처럼 멱등 재시도로 수렴하며 별도 이벤트를 만들지 않는다.
- 팔로우는 대기 관계 확정과 `followed` 저장만 트랜잭션으로 묶는다. 대기 관계는 탈퇴 정리가 볼 수 있도록 트랜잭션 밖에서 즉시 커밋한다.
- 트랜잭션은 `common.StoreTransactions`가 `TransactionTemplate`으로 연다. 서비스 클래스는 `final`을 유지하며 메서드 일부만 트랜잭션으로 묶는다.
  `TransientTransactionError`(같은 문서 동시 수정의 WriteConflict 등)는 짧게 기다린 뒤 최대 3회까지 시도하고, 그래도 실패하면 기존과 같은 `503`을 응답한다.
- outbox 저장 시 같은 트랜잭션에서 `outbox_sequences`의 `aggregateUuid`별 카운터를 `$inc`로 올려 `sequence`에 기록한다.
  같은 회원의 트랜잭션은 카운터 문서에서 충돌해 차례로 커밋되므로 `sequence` 순서가 커밋 순서와 같다. ObjectId는 프로세스·시계에 따라 순서가 뒤집힐 수 있어 순서 기준으로 쓰지 않는다.
- 발행기 `KafkaOutboxRelay`는 1초 간격으로 미발행 이벤트를 `aggregateUuid`, `sequence` 순으로 100건씩 읽는다. 실패한 이벤트의 `aggregateUuid`는 그 주기에서 멈추고,
  한 주기에 회원당 최대 100건을 발행하고 한도에 도달한 회원도 그 주기에서 멈춘다. 다음 페이지는 멈춘 회원을 제외하고 읽어 미발행 이벤트가 없을 때까지 계속한다.
  앞 페이지가 계속 실패하거나 한 회원의 이벤트가 계속 들어와도 다른 회원의 이벤트는 발행되며, 멈춘 회원은 다음 주기에 커밋 순서대로 이어서 발행한다.
- 발행기는 `member.outbox.relay.enabled=true`인 인스턴스에서만 생성하며 기본값은 `false`다. 환경변수는 `MEMBER_OUTBOX_RELAY_ENABLED`다. 개발·운영이 DB를 공유하므로 배포 워크플로가 개발은 `false`, 운영은 `true`로 지정한다. 개발 인스턴스는 공유 outbox를 읽거나 완료 처리하지 않으며, 개발 요청으로 저장한 이벤트도 운영 발행기가 운영 Kafka로 보낸다. 운영 발행기 장애 시 이벤트는 공유 outbox에 남아 복구 후 발행된다.
- 프로듀서는 `acks=all`, `enable.idempotence=true`를 사용한다. 발행 완료 outbox는 `publishedAt` TTL 인덱스로 7일 뒤 삭제한다.
- `member.profile.v1`은 `cleanup.policy=compact` 토픽으로 앱 시작 시 `KafkaTopicConfiguration`이 생성하고, 이미 있으면 설정을 맞춘다.
  계정 UUID별 최신 이벤트를 기간 제한 없이 남기므로 늦게 구독한 소비자도 모든 `withdrawn`을 읽는다(탈퇴 뒤 같은 키의 이벤트는 없다).
  `member.follow.v1`은 브로커 기본 보존 정책을 따른다.
- 발행기는 토픽 설정이 확인될 때까지 매 주기 `KafkaAdmin.initialize()`를 다시 시도한다. 확인 전에는 `member.profile.v1` 이벤트와 같은 회원의 뒤 이벤트를 outbox에 남기고
  다른 회원의 이벤트는 발행한다. 첫 전송이 토픽을 브로커 기본 `delete` 정책으로 자동 생성해 탈퇴 기록이 만료되는 것을 막기 위해서다.
  `member.photo.v1`도 설정 확인 전에 발행하지 않는다. 이 토픽은 압축하지 않고 시간·크기 보존 한도를 모두 `-1`로 선언해 해제 기록의 자동 만료를 막는다.
  기동 후 `KafkaAdmin.initialize()`는 실패하면 예외를 던지므로 발행기가 이를 미확인 상태로 처리하고 발행을 이어간다.
  토픽 설정 권한이 없으면 프로필 이벤트는 발행되지 않고 매 주기 `Kafka topic configuration is not confirmed` 경고 로그가 남는다.
- 다중 인스턴스로 늘리기 전에 발행기가 한 곳에서만 실행되도록 보장해야 한다. 발행기가 겹치면 늦게 재전송된 `member.profile.updated`가
  같은 키의 `withdrawn`보다 뒤에 기록될 수 있고, 압축 후 탈퇴 기록이 사라져 `eventId` 중복 제거로도 복구할 수 없다.
- MongoDB 다중 문서 트랜잭션은 레플리카셋이 필요하다. 로컬 Compose는 단일 노드 레플리카셋 `rs0`으로 실행한다.
  운영 MongoDB 전환은 별도 작업이며, 전환 전에는 이 기능을 운영에 배포하지 않는다.

## 프로필 사진 연결 (#49)

- 회원 문서는 사진을 `profileMedia` 내장 문서(`mediaId`, `attachmentId`, `fileName`, `contentType`, `fileSize`, `fileUrl`)로 저장한다. 프로필 조회·팔로우 목록은 미디어 서비스를 호출하지 않는다.
- `ProfileMediaPort`는 미디어 연결 준비를 맡고 `profile.adapter.out.media.MediaProfileAdapter`가 구현한다. Eureka의 `@LoadBalanced` `RestClient`로 `media-service`를 호출하며 연결 2초·응답 3초 제한을 둔다. 서비스 이름 조회를 위해 `eureka.client.fetch-registry`를 켠다.
- `ProfileService.update`는 새 사진 연결 PUT을 MongoDB 트랜잭션 밖에서 먼저 수행한다. 연결 호출이 실패하면 저장·이벤트 기록 없이 기존 사진을 유지한다.
- 사진 교체·제거는 같은 트랜잭션에서 읽은 이전 사진의 연결 ID로 `member.photo.released`를 Outbox에 기록한다. 동시 수정 충돌로 재시도하면 이전 사진도 다시 읽으므로 실제로 교체된 연결만 해제한다.
- 과거 문서에 `attachmentId`가 없으면 변경 전에 같은 회원 ID·미디어 ID의 내부 GET으로 조회한다. 이 읽기 전용 조회만 트랜잭션 안에서 수행해 비교 대상과 해제 대상을 일치시킨다.
  조회는 기존 2초·3초 제한을 사용하며 실패하면 프로필·이벤트 저장을 중단한다. 일괄 백필은 하지 않는다.
- 공개 응답에는 내부 연결 ID를 추가하지 않는다. 같은 사진 유지·저장 실패·회원 소프트 삭제는 해제 이벤트를 만들지 않는다.
- 접근 차단은 Kafka 수신 후에 수행하며 전달 지연 중 접근을 허용한다. 원본 삭제와 중복·지연 해제 및 탈퇴 원본 보관은 Media가 담당한다.
- 해제 전달과 토픽 보존의 결정 근거는 [ADR](adr/0004-profile-photo-release.md)에 기록한다.
- 미디어 토큰은 `security.ServiceTokenIssuer`가 미디어 서비스와만 공유하는 `MEMBER_MEDIA_JWT_SECRET`으로 서명한다. Gateway 등이 보유한 `INTERNAL_JWT_SECRET`과 분리해, 미디어가 사진 연결 토큰의 발급자를 회원 서비스로 확정할 수 있게 한다. 서명 형식은 Gateway `HmacInternalTokenIssuer`와 같다.
- 탈퇴 정리는 `profileMedia`와 #49 이전 필드 `profileImageUrl`을 함께 제거한다. 기존 데이터 백필은 하지 않는다(#48).

## 보안 경계

- `security`는 내부 JWT의 HMAC 서명, 발급자(`iss=gateway` 또는 아래 Moderation 서비스 토큰의 `iss=moderation-service`), 대상 서비스(`aud=member-service`), 필수 만료 시각(`exp`), 사용자 토큰 주체(`sub`)의 UUID 형식을 검증한다. 키 변환과 서명 알고리즘은 Gateway의 `GatewayAuthenticationConfiguration`과 `HmacInternalTokenIssuer` 구현을 기준으로 맞춘다.
- 수정 대상 계정 UUID는 검증된 JWT의 `sub`에서 가져온다. 클라이언트가 헤더나 요청 본문에 전달한 사용자 ID는 인증 근거로 사용하지 않는다.
- 내부 JWT 검증에 실패하면 프로필 유스케이스를 실행하지 않는다.
- 내부 생성·닉네임 조회·탈퇴 정리는 `sub=auth-service`와 각각 `profiles:create`, `nicknames:read`, `profiles:withdraw` 권한을 검증한다. 서비스 토큰은 본인 API를 호출할 수 없고 사용자 토큰은 내부 API를 호출할 수 없다.
- 회원 상태 조회는 Moderation이 직접 서명한 토큰만 허용한다. `iss`와 `sub`가 모두 `moderation-service`이고 `member-status:read` 권한이 있어야 한다. `moderation-service` 발급자는 다른 주체의 토큰을 만들 수 없으며, 서비스 권한은 발급 서비스에 묶여 Auth와 Moderation이 서로의 내부 API를 호출할 수 없다. 상세 계약은 [API 계약의 내부 JWT](api.md#내부-jwt)를 따른다.
- 서비스 토큰은 `iat`가 필수이며 미래 발급 시각을 거부하고 유효기간을 최대 60초로 제한한다.

## 계층 간 데이터 변환

- 웹 어댑터는 웹 DTO와 유스케이스 입력·결과를 변환한다. 웹 DTO는 HTTP 표현을 담당한다.
- MongoDB 어댑터는 도메인 모델과 MongoDB 문서 사이의 변환을 담당한다.

## 포트 계약과 실패 처리

- 포트는 필요한 연산과 입력·반환·실패 의미를 정의한다. 프로필 관리는 `ManageProfileUseCase`, Auth의 닉네임 조회는 `CheckNicknameAvailabilityUseCase`로 나눈다.
- 출력 어댑터는 기술 예외를 포트에서 정의한 실패 계약으로 변환하고, 애플리케이션은 그 계약에 따라 처리한다.

프로필 수정 유스케이스는 다음 상황을 구분한다.

- 프로필이 존재하고 수정에 성공했다.
- 대상 프로필이 존재하지 않는다.
- 요청에 수정할 필드가 없다.
- 요청값이 유효하지 않다.
- MongoDB 장애로 갱신을 수행할 수 없다.

수정할 필드가 없는 요청은 `400 EMPTY_PATCH`, 프로필 부재는 `404`, 닉네임 충돌은 `409`, 저장소 장애는 `503`으로 구분한다. 상세 필드 규칙은 [API 계약](api.md)을 따른다.

## 예외 처리와 API 오류 표현

- 도메인은 업무 불변식 위반을 표현하고, 애플리케이션은 유스케이스 실패를 표현한다. 웹 어댑터의 공통 예외 처리기는 이를 합의된 API 오류 응답으로 변환한다.
- 오류 응답이 `errorCode`를 제공하면 호출자는 이를 분기 기준으로 사용한다. `message`와 필드별 메시지는 사용자가 이해할 수 있는 존댓말로 작성하고, 내부 예외 메시지와 스택 트레이스는 응답에서 제외한다.
- API 문서를 제공할 때 실패 조건과 응답 예시를 실제 동작에 맞춘다.

## 트랜잭션 관리

- 프로필 수정은 MongoDB 단일 문서의 `findAndModify`로 요청에 포함된 필드만 원자적으로 갱신한다.
- `nicknameKey` 유일 인덱스로 대소문자 구분 없이 닉네임 중복을 최종 판정한다. 표시용 닉네임 원문은 유지한다.
- 관련 결정과 대안은 [ADR](adr/0001-profile-api.md)에 기록한다.
- 여러 문서에 걸친 일관성이 필요한 경우에만 MongoDB 트랜잭션 도입을 검토한다.
- 트랜잭션이 필요한 경우 유스케이스의 업무 처리 단위를 기준으로 경계를 설정한다.
- 외부 시스템 호출이 포함되면 트랜잭션 점유 시간과 실패 시 일관성을 고려한다.

## 의존성 구성

- 필수 의존성은 생성자로 주입한다. 여러 계층에 걸친 명시적 Bean 조립이 필요하면 루트의 `config` 패키지에서 관리하고, 단일 어댑터에 종속된 설정은 해당 어댑터에 둔다.
- Spring 컨테이너가 Bean의 조회와 생명주기를 관리하고, 업무 코드는 주입받은 의존성을 사용한다.
