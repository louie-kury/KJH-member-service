# Member API 계약

이슈 #3의 프로필과 #7의 팔로우 API 계약이며, #54에서 수정·팔로우 경로를 handle로 바꾼 뒤 #64에서 본인 프로필 수정은 `/me`로 복원했다. Member 내부 경로를 기준으로 쓰며 Gateway에서는 `/member-service`를 앞에 붙인다.
공개 조회를 제외한 업무 API는 Gateway가 발급한 `X-Internal-Token`을 검증한다. 공개 조회도 토큰을 보내면 검증한다. 클라이언트가 보낸 `X-Account-Id`는 사용하지 않는다.
인증 없이 조회하는 OpenAPI·Swagger 문서와 접속 방법은 [README](../README.md#내-pc-swagger)를 참고한다.
프로필 API의 요청 본문은 JSON 객체이며, 알 수 없는 필드·잘못된 자료형·잘못된 UUID는 `400`으로 거부한다.
팔로우·언팔로우는 요청 본문을 사용하지 않으며, 본문이 전달되어도 회원 신원이나 대상을 결정하는 데 사용하지 않는다.

## API

| 메서드·경로 | 호출 주체 | 성공 |
| --- | --- | --- |
| `GET /api/members/me` | 로그인 사용자 | `200`, 본인 프로필 |
| `GET /api/members/{handle}` | 비로그인 허용 | `200`, handle에 해당하는 회원 프로필 |
| `PATCH /api/members/me` | 로그인 사용자 | `200`, 수정 후 전체 프로필 |
| `PUT /api/members/{handle}/following/{targetHandle}` | 로그인 사용자, 본인 handle만 | 최초·재요청 모두 `200`, 처리 후 팔로우 상태 |
| `DELETE /api/members/{handle}/following/{targetHandle}` | 로그인 사용자, 본인 handle만 | 최초·재요청 모두 `200`, 처리 후 팔로우 상태 |
| `GET /api/members/{handle}/followers` | 비로그인 허용 | `200`, 팔로워 목록·다음 커서 |
| `GET /api/members/{handle}/following` | 비로그인 허용 | `200`, 팔로잉 목록·다음 커서 |
| `GET /api/members/{handle}/follow-counts` | 비로그인 허용 | `200`, 팔로워·팔로잉 수 |
| `POST /api/internal/profiles/{accountId}` | Auth, `profiles:create` | 최초 `201`, 기존 UUID는 `204` |
| `GET /api/internal/profiles/{accountId}` | Auth, `profiles:create` | 프로필 존재 시 `204` |
| `DELETE /api/internal/profiles/{accountId}` | Auth, `profiles:withdraw` | 정리 완료 시 최초·재요청 모두 `204` |
| `GET /api/internal/nicknames/availability?nickname=Hello` | Auth, `nicknames:read` | `200`, 사용 가능 여부 |
| `GET /api/internal/members/{accountId}/status` | Moderation, `member-status:read` | `200`, 회원 상태 |

성공 응답은 Auth와 같은 `code`, `data` 형식을 사용한다. 프로필의 nullable 필드도 응답에 포함한다.

```json
{
  "code": 200,
  "data": {
    "accountId": "550e8400-e29b-41d4-a716-446655440000",
    "nickname": "초코보호자",
    "statusMessage": null,
    "profileMedia": null
  }
}
```

닉네임 조회 응답은 `{"code":200,"data":{"available":true}}`이다. 조회는 닉네임 예약을 보장하지 않는다.
생성·수정 시 MongoDB의 유일 인덱스가 중복을 최종 판정한다.

## 생성과 재시도

생성 요청은 `{"nickname":"초코보호자","loginId":"caregiver01"}`이며 UUID는 경로에서 받는다.
닉네임·로그인 아이디 외의 계정 정보는 Auth가 관리하며 상태 메시지와 사진은 `null`로 생성한다.

- 최초 생성은 `201`과 생성한 프로필을 반환한다.
- 이미 존재하는 UUID는 요청 닉네임이 달라도 기존 프로필을 보존하고 본문 없이 `204`를 반환한다.
- 다른 UUID의 닉네임과 충돌하면 `409 NICKNAME_ALREADY_EXISTS`, handle과 충돌하면 `409 HANDLE_ALREADY_EXISTS`를 반환한다.
- 재시도에서도 인증과 요청 형식을 검증한다.
- UUID는 MongoDB `_id`에 하이픈이 포함된 표준 문자열로 저장한다.

### 회원 주소 handle (#53)

handle은 다른 회원의 프로필·팔로우 API 경로에 쓰는 변경 불가 공개 식별자다. 프로필 응답에 포함한다.

- 일반 가입 계정은 생성 요청의 `loginId`(`[A-Za-z0-9]{4,20}`)를 원문 그대로 저장한다.
- 소셜 가입 계정은 `loginId`를 생략하거나 `null`로 보내며, 계정 UUID 표준 문자열을 저장한다.
- Auth가 로그인 아이디를 대소문자 구분 없이 유일하게 관리하므로 handle도 소문자 키(`handleKey`)로 중복을 판정한다.
- 탈퇴하면 Auth가 로그인 아이디를 해제하므로 handle도 지워 새 계정이 쓸 수 있게 한다.
- handle 도입 전에 생성된 프로필은 [백필](../scripts/handle-backfill/README.md) 전까지 handle이 없어 handle로 조회되지 않고, 프로필 응답의 `handle`은 `null`이다. 결정 배경은 [ADR 0003](adr/0003-member-handle.md)이다.
- `GET /api/members/{handle}`은 대소문자를 무시해 찾는다. 형식이 맞지 않으면 `400 VALIDATION_FAILED`(`handle`),
  없거나 탈퇴한 회원이면 `404 MEMBER_NOT_FOUND`다. 경로 `me`는 본인 조회로 처리된다.

### 본인 프로필 수정 (#64)

- `GET /api/members/me`와 `PATCH /api/members/me`는 검증된 내부 JWT의 `sub`로 본인을 식별한다. 수정 시 handle은 보내지 않는다.
- 클라이언트의 `X-Account-Id`는 무시하며, 본문에 `accountId`나 `handle`을 넣으면 알 수 없는 필드로 `400`을 반환한다.
- 프로필이 없으면 자동 생성하지 않고 `404 PROFILE_NOT_FOUND`를 반환한다. handle 백필 전 프로필도 UUID로 수정할 수 있다.
- 구 경로 `PATCH /api/members/{handle}`은 기존 프런트엔드 호환을 위해 임시 지원하며 Swagger에는 표시하지 않는다.
  handle이 JWT의 `sub`에 해당하는 회원인지 확인한 뒤 같은 UUID 기반 수정 처리를 실행한다.
  타인 handle은 `403 FORBIDDEN`, 없는 handle은 `404 MEMBER_NOT_FOUND`, 형식 오류는 `400`이며 수정은 실행하지 않는다.
- 프런트엔드 전환은 별도 후속 작업이다. `frontend/src/domains/my/infrastructure/spring/memberAdapter.ts`의 `updateProfile`에서
  본인 handle 조회를 제거하고 `matchApiUrl.member.me`로 PATCH해야 한다. 두 경로를 함께 지원하므로 Member를 먼저 배포해도 기존 호출은 유지된다.
  프런트엔드 전환 완료와 구 경로 미사용을 확인한 후 별도 변경으로 임시 경로를 제거한다.
- Gateway는 기존 라우팅과 PATCH 인증 정책으로 새 경로를 처리하므로 코드 변경이 필요하지 않다.

### handle 경로와 본인 전용 팔로우 API (#54)

- 경로의 `{handle}`은 그 API가 다루는 회원이다. 본인 handle은 `GET /api/members/me` 응답의 `handle`에서 얻는다.
- 팔로우 `PUT`·`DELETE`는 본인 전용이다. 요청자는 검증된 내부 JWT의 `sub`로 정하고,
  경로 handle의 회원이 요청자가 아니면 `403 FORBIDDEN`을 반환하며 데이터를 바꾸지 않는다.
- 판정 순서는 handle 형식(`400`) → handle·targetHandle 존재(`404 MEMBER_NOT_FOUND`) → 본인 여부(`403`)다.
  존재 여부는 `GET /api/members/{handle}`로 이미 공개되므로 `404`로 먼저 알린다.
- 이전 팔로우 경로 `POST /api/members/me/following/{accountId}`는 `403`이다. 하위 호환을 두지 않는다.
- 팔로우 저장 구조(UUID), 내부 API(`/api/internal/...`), Kafka 이벤트의 UUID는 바꾸지 않는다.

### 공개 조회 인증 (#61)

공개 프로필과 팔로워·팔로잉 목록·수는 토큰 없이 조회할 수 있다. 응답은 기존 공개 필드만 유지하며 이메일·전화번호 등 Auth 정보는 포함하지 않는다.
내 정보 조회(`GET /api/members/me`), 프로필 수정, 팔로우·취소와 내부 API의 인증 요구사항은 유지한다.
공개 조회에 내부 토큰을 보내면 유효성을 검증하며, 잘못된 토큰은 401, 허용되지 않은 서비스 토큰은 403을 반환한다.
Gateway도 같은 GET 경로만 공개하며, Bearer 토큰을 보내면 검증한다. `me`, 하위 추가 경로와 인코딩·행렬 파라미터가 포함된 경로는 공개 예외에서 제외한다.

## 필드와 부분 수정

| 필드 | 규칙 |
| --- | --- |
| `nickname` | `[가-힣A-Za-z0-9]{2,10}`. `null` 불가. 대소문자 구분 없이 중복 판정, 표시에는 원문 보존 |
| `statusMessage` | 문자열 또는 `null`. 최대 100 Unicode 코드 포인트. 빈 문자열 허용 |
| `profileMediaId` | 하이픈을 포함한 UUID 문자열 또는 `null`. 미디어 서비스에 `MEMBER_PROFILE` 용도로 업로드한 사진. `null`은 사진 삭제 |

PATCH는 위 필드 중 하나 이상을 받는다. 생략된 필드는 유지하며 `null`은 상태 메시지·사진을 비운다.
`profileImageUrl`은 더 이상 받지 않으며 보내면 `400 VALIDATION_FAILED`다.
닉네임의 공백 제거 등 자동 보정은 하지 않는다. 본인의 닉네임을 대소문자만 바꾸는 수정은 허용한다.

```json
{
  "nickname": "새닉네임",
  "statusMessage": null
}
```

잘못된 필드나 닉네임 충돌이 하나라도 있으면 전체 변경을 거부한다.
MongoDB 단일 문서를 한 번에 갱신하므로 서로 다른 필드의 동시 수정은 각 변경을 보존한다.
같은 필드를 동시에 수정하면 마지막으로 반영된 값이 남는다.
빈 객체는 `400 EMPTY_PATCH`이며, 없는 프로필은 자동 생성하지 않고 `404`로 응답한다.

### 프로필 사진 (#49)

응답의 `profileMedia`는 미디어 명세의 `MediaRef`(`mediaId`, `fileName`, `contentType`, `fileSize`, `fileUrl`)이며 사진이 없으면 `null`이다.
사진을 연결할 때 받은 값을 회원 문서에 저장하므로 조회는 미디어 서비스를 호출하지 않는다.

`profileMediaId`에 UUID를 보내면 저장 전에 미디어 내부 API를 호출한다.

1. Gateway를 거치지 않고 Eureka 서비스 이름으로 `PUT http://media-service/api/internal/member-profiles/{accountId}/photos/{mediaId}`를 호출한다.
2. 미디어가 소유권·업로드 완료·`MEMBER_PROFILE` 사용처를 검사하고 `200`과 `MediaRef`를 반환하면 회원 문서에 저장하고 `member.profile.updated`를 기록한다.
3. 미디어 호출이 실패하면 아무것도 저장하지 않으며 기존 사진을 유지한다.

| 미디어 응답 | 회원 응답 |
| --- | --- |
| `401`·`403` (서비스 토큰 거부) | `500 INTERNAL_SERVER_ERROR`, 오류 로그 |
| 그 밖의 `4xx` | `400 INVALID_PROFILE_MEDIA` |
| `5xx`, 연결 2초·응답 3초 초과, 등록된 인스턴스 없음 | `503 SERVICE_UNAVAILABLE` |

`null`로 삭제할 때는 새 사진 연결 PUT을 호출하지 않는다. 기존 사진의 `attachmentId`가 없으면 아래 GET 조회가 필요하다.
사진 교체·제거 시 이전 연결 해제는 [사진 해제 이벤트](#memberphotov1-67)로 전달한다.
회원 저장이 실패해 확정되지 않은 연결 후보는 미디어가 보존하며 공개하지 않는다.

Media의 PUT·GET 응답에는 내부 필드 `attachmentId`(첨부 UUID)가 필요하다. 회원 문서에는 저장하지만 공개 `MediaRef`에는 추가하지 않는다.
기존 사진에 연결 ID가 없는 경우에만 같은 경로의 GET으로 조회한다. 조회 실패·응답의 연결 ID 누락 또는 잘못된 UUID는 변경을 중단한다.
사진 변경 확정 후 Kafka 이벤트 수신까지 이전 사진에 접근할 수 있는 지연을 허용한다.

미디어 호출 토큰은 회원 서비스가 직접 서명한다. 헤더는 `X-Internal-Token`이고, 미디어 서비스와만 공유하는 `MEMBER_MEDIA_JWT_SECRET`의 UTF-8 바이트로 HMAC 서명한다(Base64 디코딩 없음).
키 길이로 알고리즘이 정해진다(32~47바이트 HS256, 48~63바이트 HS384, 64바이트 이상 HS512).
클레임은 `iss`·`sub`=`member-service`, `aud`=`["media-service"]`, `scope`=`profile-photos:manage`, `iat`, `exp`(발급 후 60초), `jti`다.

## 팔로우·언팔로우 (#7)

성공 시 최초·재요청 모두 `200 OK`와 JSON 본문을 반환한다. 팔로우는
`{"code":200,"data":{"following":true}}`, 언팔로우는
`{"code":200,"data":{"following":false}}`다. `following`은 이번 요청의 변경 여부가 아니라
요청 처리 후 대상 회원을 팔로우하는 상태를 나타낸다.

`handle`은 요청자 본인, `targetHandle`은 상대 회원의 handle이다. 둘 다 대소문자를 무시해 찾는다.
요청자는 검증된 내부 JWT의 `sub`로 결정한다. `X-Account-Id`, 쿼리·본문의 회원 ID는 사용하지 않는다.

- `PUT`은 요청자·대상 프로필이 모두 존재할 때 관계를 생성한다. 자기 자신은 팔로우할 수 없다.
- 이미 팔로우 중이면 기존 관계와 최초 생성 시각을 유지하고 `200`을 반환한다.
- `DELETE`는 본인이 대상을 팔로우하는 관계만 삭제한다. 반대 방향과 다른 회원의 관계는 유지한다.
- 이미 해제된 관계도 `200`이다. 단, handle·targetHandle이 없거나 탈퇴한 회원이면 `404`다.
  탈퇴 정리가 양방향 관계를 이미 지우므로 남는 관계는 없다.
- 해제 후 다시 팔로우하면 새 관계와 생성 시각을 기록한다. 생성 시각은 MongoDB의 밀리초 정밀도다.

| 조건 | 응답 |
| --- | --- |
| 잘못된 handle 형식 | `400 VALIDATION_FAILED`, `details[].field=handle` 또는 `targetHandle` |
| 자기 자신 팔로우 | `400 SELF_FOLLOW` |
| handle 또는 targetHandle의 프로필 부재·탈퇴 | `404 MEMBER_NOT_FOUND` |
| 경로 handle이 요청자 본인이 아님 | `403 FORBIDDEN` |
| 내부 JWT 누락·중복·서명·만료·발급자·대상·주체 검증 실패 | `401 UNAUTHORIZED` |
| 서비스 토큰 또는 허용되지 않은 경로·메서드 | `403 FORBIDDEN` |
| 저장소 실패 | `503 SERVICE_UNAVAILABLE` |

성공 응답은 JSON을 포함하지 않는다. 오류는 기존 `code`, `errorCode`, `message`, 선택적 `details` 형식을 따른다.
차단·비공개·승인 정책과 피드·알림 연동은 포함하지 않는다. 탈퇴 회원은 아래 탈퇴 정리 계약을 따른다.

## 탈퇴 회원 정리 (#27)

Auth는 회원탈퇴를 커밋한 뒤 Gateway를 거쳐 `DELETE /api/internal/profiles/{accountId}`를 호출한다.
요청 본문은 없으며 `accountId`는 탈퇴한 계정의 표준 UUID다. Member 장애는 Auth 탈퇴를 되돌리지 않는다.

- `204`: 프로필 개인정보 제거와 양방향 팔로우 관계 삭제가 모두 커밋됐다. 이미 정리했거나 프로필이 없던 계정도 `204`다.
- `400`: UUID 형식 오류, `401`·`403`: 내부 토큰 또는 `profiles:withdraw` 권한 오류, `503`: 저장소 장애다.
- Auth는 `204`만 완료로 판단하고, 그 외 응답·시간 초과·응답 유실은 같은 요청으로 재시도한다. 재시도는 안전하며 별도 상태 조회 API는 두지 않는다.

정리 후 해당 UUID의 프로필은 본인·내부 조회, 수정, 팔로우 대상에서 `404`로 처리하고 팔로워·팔로잉 목록과 수에서 제외한다.
닉네임과 handle은 해제되어 다른 계정이 사용할 수 있다. 같은 UUID의 초기 프로필 생성은 `204`로 응답하지만 프로필을 되살리지 않는다.
재가입 계정은 새 UUID를 사용하므로 영향을 받지 않는다.

## 회원 상태 조회 (#34)

Moderation은 사용자 신고를 접수하기 전에 Gateway를 거치지 않고 `GET /api/internal/members/{accountId}/status`를 직접 호출한다.
신고 접수 API, 멱등 처리, 신고 오류 응답은 Moderation이 소유한다.

- `200`: `{"code":200,"data":{"status":"ACTIVE"}}`. `status`는 `ACTIVE`(활동 중), `WITHDRAWN`(탈퇴 표식 있음), `SUSPENDED`(정지) 중 하나다.
- `SUSPENDED`는 계약으로만 정의한다. Member가 정지 상태를 받는 동기화가 생기기 전까지 반환하지 않는다.
- `404 MEMBER_NOT_FOUND`: 프로필과 탈퇴 표식이 모두 없다. 프로필을 만들지 않고 탈퇴한 계정은 `WITHDRAWN`이다.
- `400`: UUID 형식 오류, `401`·`403`: 내부 토큰 또는 `member-status:read` 권한 오류, `503`: 저장소 장애다.
- 조회만 하며 저장 상태를 바꾸지 않는다. Moderation은 `200` 외의 응답·시간 초과를 접수 실패로 처리한다.

## 팔로워·팔로잉 조회 (#7)

로그인 없이 본인과 다른 회원의 목록·수를 조회할 수 있다. 경로의 `handle`은 조회 대상 회원이며,
형식 오류는 `400 VALIDATION_FAILED`(`handle`), 없거나 탈퇴한 회원은 `404 MEMBER_NOT_FOUND`다. 토큰을 보내면 기존 검증을 적용하며, 사용자 토큰만 허용한다.

목록은 `limit`과 `cursor` 쿼리를 받는다. `limit`은 기본 20, 최소 1, 최대 100이다.
`cursor`는 첫 요청에서 생략하고 다음 요청에서 직전 응답의 `nextCursor`를 그대로 전달한다.
관계 생성 시각과 내부 관계 ID의 내림차순으로 정렬한다. 생성 시각이 같아도 순서는 유일하다.
변경이 없는 데이터에서는 페이지 간 중복·누락이 없으며, `skip`을 사용하지 않는다.

```json
{
  "code": 200,
  "data": {
    "items": [
      {
        "accountId": "550e8400-e29b-41d4-a716-446655440000",
        "handle": "chocolover",
        "createdAt": "2026-12-07T00:00:00Z",
        "nickname": "초코보호자",
        "profileImageUrl": null
      }
    ],
    "nextCursor": null
  }
}
```

`accountId`, `handle`과 프로필 정보는 관계의 상대 회원 정보다. `handle`은 팔로우 API의 `targetHandle`로 쓴다. `createdAt`은 팔로워·팔로잉 양쪽 모두 해당 관계의 생성 시각이다.
프로필은 한 페이지 단위로 일괄 조회하며 관계의 정렬 순서를 유지한다. `profileImageUrl`은 저장된 프로필 사진의 `fileUrl`이며 사진이 없으면 `null`이다.
저장된 관계의 상대 프로필이 없더라도 관계를 삭제·제외하지 않으며 handle·닉네임·이미지를 `null`로 반환한다.
탈퇴 관계 정리 정책을 새로 도입하지 않는다. 빈 목록은 `items: []`, 마지막 페이지는 `nextCursor: null`이다.

- 허용 범위 밖 `limit`은 `400 INVALID_PAGE_SIZE`다. 숫자로 해석할 수 없는 값은 `400 VALIDATION_FAILED`다.
- 빈 값·잘못된 형식·128자를 초과한 `cursor`는 `400 INVALID_CURSOR`다. 커서는 내부 표현이므로 직접 생성하지 않는다.
- 커서는 같은 회원·같은 방향의 다음 페이지 요청에 사용한다. `limit`은 다음 요청에서 변경할 수 있다.
- 페이지 사이에 관계가 추가·삭제될 수 있다. 전체 페이지가 같은 시점의 스냅샷임을 보장하지 않는다.

수 조회 응답은 `{"code":200,"data":{"followersCount":2,"followingCount":3}}`이다.
별도 카운터 없이 관계를 각각 집계하며 두 수는 0 이상인 정수다. 동시 쓰기 중에는 두 집계의 기준 시점이 다를 수 있다.

## Kafka 이벤트 발행 (#29)

Member는 프로필·팔로우 상태가 바뀌면 Kafka 이벤트를 발행한다. 엔벨로프(`eventId`, `eventType`, `aggregateUuid`, `occurredAt`, `payload`),
토픽 이름, 메시지 키, 전달·호환성 규칙은 [공통 Kafka 이벤트 엔벨로프 ADR](https://github.com/louie-kury/louie-kury-document/blob/dev/docs/adr/2026-12-10-kafka-event-envelope.md)을 따른다.
이 절은 Member가 정하는 토픽·이벤트 종류·발행 조건·`payload`만 정의한다. 발행 구현은 별도 이슈에서 진행한다.

| 토픽 | `aggregateUuid`(메시지 키) | 이벤트 |
| --- | --- | --- |
| `member.profile.v1` | 프로필의 계정 UUID | 프로필 생성·수정, 회원 탈퇴 |
| `member.follow.v1` | 팔로우하는 회원(`followerUuid`)의 계정 UUID | 팔로우, 언팔로우 |
| `member.photo.v1` | 프로필의 계정 UUID | 이전 사진 연결 해제 |

실제 상태가 바뀐 경우에만 발행한다. 이미 같은 상태라 성공으로 응답한 멱등 요청은 이벤트를 만들지 않는다.

### `member.profile.v1`

| `eventType` | 발행 조건 | `payload` |
| --- | --- | --- |
| `member.profile.created` | 초기 프로필을 새로 저장했을 때. 이미 있거나 탈퇴한 UUID라 저장하지 않은 요청은 제외한다. | 프로필 스냅샷 |
| `member.profile.updated` | 프로필 수정으로 하나 이상의 필드 값이 실제로 바뀌었을 때 | 수정 후 프로필 스냅샷 |
| `member.profile.withdrawn` | 탈퇴 정리로 활성 프로필 또는 미생성 계정이 처음 탈퇴 상태가 됐을 때. 재시도는 제외한다. | `{}` |

프로필 스냅샷은 변경된 필드만이 아니라 이벤트 시점의 공개 프로필 전체다. 값이 없는 필드는 `null`로 보낸다.

| 필드 | 타입 | 설명 |
| --- | --- | --- |
| `nickname` | string | 표시용 닉네임 원문 |
| `statusMessage` | string 또는 `null` | 상태 메시지 |
| `profileMediaId` | string 또는 `null` | 현재 프로필 사진의 미디어 UUID |

```json
{
  "eventId": "0b8f1c9e-2f4a-4d3b-9a51-6c2e7d8f9a10",
  "eventType": "member.profile.updated",
  "aggregateUuid": "3f2a7c1d-8e4b-4a6f-9c2d-5b1e0a7d4c93",
  "occurredAt": "2026-12-10T04:40:19.529Z",
  "payload": {"nickname": "루이", "statusMessage": "안녕하세요", "profileMediaId": null}
}
```

- 소비자는 필요한 필드만 반영한다. 예를 들어 닉네임만 쓰는 소비자는 `created`·`updated`의 `payload.nickname`을 저장한다.
- `updated`는 닉네임이 바뀌지 않아도 발행될 수 있다. 스냅샷을 덮어쓰는 방식으로 처리하면 결과가 같다.
- `withdrawn`에는 개인정보를 넣지 않는다. 소비자는 해당 UUID의 복제 데이터를 정리하고 이후 그 UUID의 프로필·팔로우 이벤트를 무시한다.
- 탈퇴로 삭제되는 팔로우 관계마다 `member.follow.unfollowed`를 발행하지 않는다. 관계 정리는 `withdrawn` 하나로 전달한다.

### `member.photo.v1` (#67)

기존 공통 이벤트 형식을 사용한다. `eventType`은 `member.photo.released`이고, 회원 ID는 별도 `accountId` 대신
기존 `aggregateUuid`와 메시지 키로 전달한다.

| `payload` 필드 | 타입 | 설명 |
| --- | --- | --- |
| `attachmentId` | UUID 문자열 | 실제로 교체·제거된 이전 사진의 연결 ID |
| `releasedAt` | UTC 시각 문자열 | 프로필 변경 트랜잭션에서 기록한 해제 확정 시각. 밀리초 정밀도이며 `occurredAt`과 같다. |

```json
{
  "eventId": "0b8f1c9e-2f4a-4d3b-9a51-6c2e7d8f9a10",
  "eventType": "member.photo.released",
  "aggregateUuid": "3f2a7c1d-8e4b-4a6f-9c2d-5b1e0a7d4c93",
  "occurredAt": "2026-12-15T06:30:00.000Z",
  "payload": {
    "attachmentId": "9a6b4e2f-1d3c-4b7a-8e5f-0c2d6a9b3e71",
    "releasedAt": "2026-12-15T06:30:00.000Z"
  }
}
```

- 프로필 변경과 해제 이벤트는 같은 MongoDB 트랜잭션으로 저장한다. 동일 사진 유지·저장 실패·회원 소프트 삭제는 해제 이벤트를 만들지 않는다.
- 재전송 시 `eventId`, `attachmentId`, `releasedAt`을 바꾸지 않는다. Media는 첨부 ID로 처리해 새 연결을 보호하고 최초 해제 시각을 유지한다.
- 토픽은 `cleanup.policy=delete`, `retention.ms=-1`, `retention.bytes=-1`로 개별 이벤트를 압축·자동 만료하지 않는다.
  소비자는 커밋한 오프셋부터 재개하며, 필요 시 오프셋을 재설정해 재처리한다. 기록은 계속 증가하므로 보존 정책을 변경하기 전 복구 기준과 디스크 용량을 검토해야 한다.
- Media는 이벤트 수신 후 접근을 차단하고, `releasedAt`부터 24시간이 지난 뒤 재연결·보관·저장 결과 불명확 등의 안전 조건을 확인해 S3 삭제를 시도한다.
- 회원 소프트 삭제는 기존 `member.profile.withdrawn`으로 접근 차단·원본 보관을 전달한다.
  서로 다른 토픽의 순서는 보장하지 않으므로 Media는 탈퇴 상태와 지연 해제 이벤트를 함께 고려해야 한다.

### `member.follow.v1`

| `eventType` | 발행 조건 | `payload` |
| --- | --- | --- |
| `member.follow.followed` | 새 팔로우 관계가 확정됐을 때. 이미 팔로우 중인 요청과 확정 전 삭제된 대기 관계는 제외한다. | `{"followerUuid","followingUuid"}` |
| `member.follow.unfollowed` | 기존 팔로우 관계를 삭제했을 때. 이미 언팔로우한 요청은 제외한다. | `{"followerUuid","followingUuid"}` |

```json
{
  "eventId": "7d2e9a41-5c3b-4f8e-a1d6-2b9c0e4f7a58",
  "eventType": "member.follow.followed",
  "aggregateUuid": "3f2a7c1d-8e4b-4a6f-9c2d-5b1e0a7d4c93",
  "occurredAt": "2026-12-10T04:41:02.114Z",
  "payload": {"followerUuid": "3f2a7c1d-8e4b-4a6f-9c2d-5b1e0a7d4c93", "followingUuid": "9a6b4e2f-1d3c-4b7a-8e5f-0c2d6a9b3e71"}
}
```

### 순서와 소비자 처리

- 같은 토픽·같은 `aggregateUuid`의 이벤트는 발생 순서대로 소비된다. 같은 회원의 프로필 이벤트와 같은 팔로워의 팔로우·언팔로우는 순서가 유지된다.
- 서로 다른 토픽이나 키 사이에는 순서를 보장하지 않는다. 회원 B의 `withdrawn`보다 B가 포함된 `followed`가 늦게 도착할 수 있으므로,
  소비자는 탈퇴 UUID를 기록하고 이후 그 UUID가 포함된 이벤트를 무시한다.
- 전달은 최소 1회다. 소비자는 `eventId`로 중복을 제거한다.

## 내부 JWT

공통으로 `X-Internal-Token` 헤더의 HMAC 서명, `aud`의 `member-service` 포함, 필수 `exp`와 만료 여부를 검증한다.
공유 키(`INTERNAL_JWT_SECRET`)는 Gateway와 동일하게 시크릿 문자열의 UTF-8 바이트로 변환한다. Base64 디코딩하지 않는다.
JJWT의 HMAC 키 길이에 따른 서명 알고리즘 선택과 호환되도록 검증한다.

| 항목 | 사용자 토큰 | Auth 서비스 토큰 | Moderation 서비스 토큰 |
| --- | --- | --- | --- |
| `iss` | `gateway` | `gateway` | `moderation-service` |
| `sub` | 표준 UUID 형식의 계정 식별자 | `auth-service` | `moderation-service` |
| `iat` | 기존 Gateway 계약 유지 | 필수, 미래 시각 불가 | 필수, 미래 시각 불가 |
| 유효기간 | 기존 Gateway 계약 유지 | `exp - iat`가 0초 초과 60초 이하 | `exp - iat`가 0초 초과 60초 이하 |
| `scope` | 사용하지 않음 | 공백으로 구분한 문자열, 필요한 권한만 부여 | `member-status:read` |
| 접근 | 프로필 `GET`·`PATCH`, 팔로우 `PUT`·`DELETE`, 목록·수 `GET` | `profiles:create`는 생성, `nicknames:read`는 중복 조회, `profiles:withdraw`는 탈퇴 정리 | 회원 상태 조회 |

Gateway는 Auth 전용 서비스 자격을 검증한 뒤 서비스 토큰을 발급해야 한다.
Moderation은 Gateway를 거치지 않고 자기 신원으로만 토큰을 서명한다. `iss=moderation-service`이면 `sub`도 `moderation-service`여야 하며, 사용자·Auth 토큰은 받지 않는다.
scope는 발급 서비스에 묶인다. Auth 토큰에 `member-status:read`가 있거나 Moderation 토큰에 Auth용 scope가 있어도 거부한다.
서비스 토큰의 `sub`는 수정 대상 계정이 아니며, 생성할 UUID는 URL 경로에서 받는다.
사용자·서비스 토큰으로 서로의 API를 호출할 수 없다. 내부 토큰 헤더가 여러 개여도 거부한다.
Gateway의 서비스 자격 검증·토큰 발급은 Gateway #25, Auth의 호출 전환은 Auth #40의 구현 범위다.

## 오류

Auth와 같은 `code`, `errorCode`, `message` 형식을 사용하며 필드 검증 오류에만 `details`를 추가한다.
내부 예외 메시지·스택 트레이스·토큰·시크릿은 응답에 포함하지 않는다.

```json
{
  "code": 400,
  "errorCode": "VALIDATION_FAILED",
  "message": "입력한 정보를 다시 확인해 주세요.",
  "details": [
    {"field": "nickname", "message": "닉네임은 완성된 한글, 영문, 숫자 2~10자로 입력해 주세요."}
  ]
}
```

| 상태 | 오류 코드 | 조건·안내 |
| --- | --- | --- |
| `400` | `VALIDATION_FAILED` | 잘못된 JSON·필수 입력 누락은 요청 본문·입력 형식 확인을 안내한다. 필드·UUID 검증 실패는 `details`에 수정할 필드와 이유를 제공한다. |
| `400` | `EMPTY_PATCH` | 수정할 항목을 한 개 이상 입력해 주세요. |
| `400` | `INVALID_PROFILE_MEDIA` | 사용할 수 없는 프로필 사진입니다. |
| `401` | `UNAUTHORIZED` | 요청 인증 정보가 없거나 유효하지 않습니다. 인증 정보를 확인한 뒤 다시 요청해 주세요. |
| `403` | `FORBIDDEN` | 이 API를 호출할 권한이 없습니다. 요청 경로와 접근 권한을 확인해 주세요. 본인 전용 팔로우 API에 다른 회원의 handle을 넣으면 "본인 회원 주소로만 요청할 수 있습니다."다. |
| `404` | `PROFILE_NOT_FOUND` | 프로필을 찾을 수 없습니다. |
| `404` | `MEMBER_NOT_FOUND` | 회원 상태 조회에서 프로필과 탈퇴 표식이 모두 없다. handle 경로 API에서는 handle 또는 targetHandle의 프로필이 없다. |
| `409` | `NICKNAME_ALREADY_EXISTS` | 이미 사용 중인 닉네임입니다. 다른 닉네임을 입력해 주세요. |
| `503` | `SERVICE_UNAVAILABLE` | 일시적으로 요청을 처리할 수 없습니다. 잠시 후 다시 시도해 주세요. |
| `500` | `INTERNAL_SERVER_ERROR` | 예상하지 못한 서버 오류이며 잠시 후 재시도를 안내한다. |

401은 토큰 누락·중복·서명·발급자·대상·만료·주체 오류를 같은 안내로 반환한다.
Member의 내부 인증 오류만으로 사용자 로그인 만료라고 단정하지 않으며, 상세 검증 원인이나 키를 노출하지 않는다.
이미지 URL 문자열을 설정하면 `details`에서 null 초기화만 가능하고 URL 설정은 지원하지 않음을 안내한다.
Swagger의 공통 오류 예시는 실제 응답의 상태·오류 코드·메시지와 일치시킨다.

지원하지 않는 미디어 타입 등 그 밖의 HTTP 오류는 원래 상태와 `HTTP_ERROR`를 반환한다.

## 기존 계정 적용

기존 Auth 테스트 계정은 이관하지 않는다. Auth #40 연동 이후 새로 가입하는 계정부터 프로필을 생성한다.
기존 계정에 Member 프로필이 없다면 조회·수정은 `404 PROFILE_NOT_FOUND`를 반환한다.
Auth의 기존 닉네임 조회 전환과 MySQL 유일 제약 변경은 Auth #40에서 처리한다.
