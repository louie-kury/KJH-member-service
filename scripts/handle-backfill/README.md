# handle 백필

#53 이전에 생성된 프로필에 `handle`을 한 번 채운다. Member와 Auth#88을 모두 배포한 뒤 실행한다.
Member 배포와 Auth#88 배포 사이에 가입한 일반 계정은 계정 UUID를 handle로 받으므로, 이 스크립트가 로그인 아이디로 바로잡는다.

| 프로필 상태 | 결과 |
| --- | --- |
| Auth 추출에 로그인 아이디가 있음 | 로그인 아이디를 handle로 저장 |
| Auth 추출에 있고 로그인 아이디가 `NULL`(소셜) | 계정 UUID를 handle로 저장 |
| Auth 추출에 없음, 로그인 아이디 형식 오류, handle 중복 | 건너뛰고 `skip` 줄로 보고 |
| handle이 계정 UUID인데 Auth 추출에 로그인 아이디가 있음 | 로그인 아이디로 교체 |
| 그 밖에 이미 handle이 있거나 탈퇴한 프로필 | 변경 없음 |

## 실행

1. Auth MySQL에서 계정 목록을 TSV로 추출한다. 계정 정보이므로 작업 후 파일을 삭제한다.

   ```bash
   mysql -B -h <auth-db-host> -u <user> -p <auth-db> < scripts/handle-backfill/export-login-ids.sql > login-ids.tsv
   ```

2. 변경 없이 결과를 미리 확인한다(DRY_RUN). `notInExport`가 0인지 확인한다.

   ```bash
   LOGIN_IDS_TSV=login-ids.tsv mongosh "<member-mongodb-uri>" --file scripts/handle-backfill/backfill-handles.js
   ```

3. 같은 명령에 `APPLY=true`를 붙여 반영한다. 다시 실행해도 이미 채운 프로필은 바뀌지 않는다.

   ```bash
   APPLY=true LOGIN_IDS_TSV=login-ids.tsv mongosh "<member-mongodb-uri>" --file scripts/handle-backfill/backfill-handles.js
   ```

4. 남은 프로필을 확인한다. 결과가 0이 아니면 `skip` 줄의 계정을 Auth와 대조한다.

   ```bash
   mongosh "<member-mongodb-uri>" --quiet --eval 'db.profiles.countDocuments({handle:{$exists:false}, withdrawnAt:{$exists:false}})'
   ```

DRY_RUN은 저장하지 않으므로 handle 중복을 찾지 못한다. Auth가 로그인 아이디를 대소문자 없이 유일하게 관리하므로 중복은 정상적으로 생기지 않는다.
