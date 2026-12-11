# 회원 신고 접수 위치와 회원 상태 조회 API

## 배경

Member #34의 최초 설계는 Member가 `POST /api/members/reports`로 사용자 신고를 받고,
대상 회원의 상태를 확인한 뒤 Moderation 내부 API `POST /internal/moderation/member-reports`로 전달하는 방식이었다.
그런데 신고 저장, 멱등 처리, 본인 신고 내역(`GET /api/reports/me`), 신고 사유(`GET /api/report-reasons`)는
모두 Moderation이 소유한다. 게시글 신고도 Moderation 공개 API `POST /api/reports`로 접수한다.

## 결정

- 회원 신고의 공개 API는 Moderation에 두는 것을 제안한다. 경로, 요청·오류 형식은 Moderation이 결정한다.
- Member는 회원 상태만 제공한다. `GET /api/internal/members/{accountId}/status`를 추가한다.
  - 응답 상태는 `ACTIVE`, `WITHDRAWN`, `SUSPENDED`다. 회원 기록이 없으면 `404 MEMBER_NOT_FOUND`다.
  - `SUSPENDED`는 계약만 정의한다. Member가 정지 상태를 받는 동기화가 생기기 전까지 반환하지 않는다.
- Moderation은 Gateway를 거치지 않고 Member를 직접 호출한다. 호출에는 Moderation이 서명한 내부 JWT를 사용한다.
  - 기존 공유 시크릿 `INTERNAL_JWT_SECRET`으로 HMAC 서명한다.
  - `iss`와 `sub`는 `moderation-service`, `aud`는 `member-service`, `scope`는 `member-status:read`다.
  - `iat`가 필수이고, 유효기간은 60초 이하다.
- scope는 발급 서비스에 묶는다. Auth 토큰으로 상태 API를 호출할 수 없다. Moderation 토큰으로 Auth 전용 API도 호출할 수 없다.
- 정지 회원 신고는 거부한다. 탈퇴 회원 신고도 거부한다. 거부할 때의 오류 코드는 Moderation이 정한다.

## 대안과 이유

최초 설계(Member가 접수 후 전달)에는 다음 문제가 있었다.

1. 신고 하나가 두 서비스로 나뉜다. 클라이언트는 신고를 Member에 보내지만, 내역은 Moderation에서 조회한다.
2. 같은 신고인데 진입 경로가 다르다. 게시글 신고는 Moderation이 받고, 회원 신고는 Member가 받는다.
3. Member에 중계 책임이 생긴다. Member가 `Idempotency-Key`를 전달하고, Moderation 오류를 Member 형식으로 바꿔야 한다.
   두 서비스는 오류의 `code` 필드부터 의미가 다르다. Member는 HTTP 상태 숫자를 쓰고, Moderation은 오류 코드 문자열을 쓴다.
   중계 계층이 늘어난 만큼 시간 초과나 응답 유실 같은 실패 지점도 늘어난다.
4. 얻는 이점이 없다. 어느 설계든 서비스 간 호출은 1번이다.

Moderation이 접수하고 Member 상태를 조회하는 방식은 게시글 신고와 같은 패턴이다.
게시글 신고에서는 Moderation이 Board 상세 조회로 게시글을 확인한다.
이 방식에서는 각 서비스가 자기 데이터에만 책임을 진다. 신고는 Moderation, 회원 상태는 Member가 맡는다.

이 방식으로 다음이 개선된다.

1. 클라이언트는 사유 조회, 신고, 내역 조회를 Moderation 한 곳에서 처리한다. 게시글 신고와 경로·오류 형식이 같아진다.
2. 두 서비스 간 계약이 상태 조회 하나로 줄어든다. Moderation이 신고 필드나 오류 코드를 바꿔도 Member는 수정·배포하지 않는다.
3. 멱등 처리와 실패 판단은 신고를 저장하는 Moderation이 혼자 맡는다. 상태 조회는 읽기 전용이라 재시도해도 안전하다.
4. Member는 공개 신고 API, Moderation 클라이언트, 오류 변환을 구현하지 않는다.

대신 Moderation에 공개 회원 신고 API, Member 상태 조회 호출, 서비스 토큰 서명이 추가된다.
Member 장애 시 회원 신고를 받을 수 없는 점은 최초 설계와 같다.

Gateway가 Moderation 서비스 토큰을 발급하는 방식도 검토했다.
이 방식은 Gateway의 Auth 전용 발급 경로를 일반화하고, 서비스 키를 추가해야 해서 변경 범위가 세 저장소로 커진다.
Moderation이 이미 같은 공유 시크릿으로 내부 JWT를 검증하고 있으므로, 직접 서명하는 쪽이 단순하다.
대칭키라서 시크릿을 가진 서비스는 다른 서비스의 토큰도 만들 수 있다. 다만 기존 구조도 같은 전제를 쓰고 있다.
나중에 서비스별로 키를 분리할 필요가 생기면 그때 바꾼다.

## 영향

- Moderation #31의 범위가 바뀐다. 공개 회원 신고 API, Member 상태 조회 호출, 서비스 토큰 서명이 추가된다.
  내부 접수 API `POST /internal/moderation/member-reports`는 필요 없어진다.
  이 설계는 Moderation 담당자의 동의를 받은 뒤 확정한다.
- Moderation이 상태 조회에서 `200` 외의 응답을 받거나 시간 초과가 나면 신고를 저장하지 않고 접수 실패로 처리해야 한다.
- 정지 회원을 실제로 거부하려면 Auth의 정지 상태를 Member로 동기화하는 후속 작업이 필요하다.
- 공유 계약의 상세 내용은 [API 계약](../api.md)에 둔다.
