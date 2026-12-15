#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# 실제 운영 스크립트를 추출해 SSH·SCP·Docker만 대체한다.
sed -n '/^        run: |$/,$p' .github/workflows/deploy-prod.yml | tail -n +2 | sed 's/^          //' > "$work/deploy.sh"
bash -n "$work/deploy.sh"
mkdir -p "$work/bin"
# Windows 파일 권한과 무관하게 전송·실패 정리 경로를 검사한다.
cat > "$work/bin/install" <<'MOCK'
#!/usr/bin/env bash
mkdir -p "${@: -1}"
MOCK
cat > "$work/bin/ssh" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
while [[ "$1" == -* ]]; do shift 2; done
shift
if [[ "$1" == mktemp ]]; then
  directory=$(mktemp -d "$MOCK_ROOT/remote.XXXXXX")
  printf '%s' "$directory" > "$MOCK_ROOT/remote-path"
  echo "$directory"
elif [[ "$#" == 1 ]]; then
  [[ "$MOCK_FAILURE" != ssh || "$1" != bash* ]] || exit 24
  bash -c "$1"
else
  "$@"
fi
MOCK
cat > "$work/bin/scp" <<'MOCK'
#!/usr/bin/env bash
set -euo pipefail
while [[ "$1" == -* ]]; do shift 2; done
cp "$1" "$2" "${3#*:}"
[[ "$MOCK_FAILURE" != scp ]] || exit 12
MOCK
cat > "$work/bin/docker" <<'MOCK'
#!/usr/bin/env bash
[[ "$MOCK_FAILURE" != compose ]] || exit 23
if [[ "$1" == logs && "$MOCK_FAILURE" != kafka ]]; then
  echo 'Member relay confirmed Kafka topics'
fi
MOCK
printf '#!/usr/bin/env bash\nexit 0\n' > "$work/bin/sleep"
chmod +x "$work/bin/"*
for scenario in success scp ssh compose kafka; do
  case_root="$work/$scenario"
  mkdir -p "$case_root/home"
  status=0
  HOME="$case_root/home" PATH="$work/bin:$PATH" MOCK_ROOT="$case_root" MOCK_FAILURE="$scenario" \
    EC2_HOST=example EC2_USER=ubuntu SSH_KEY=test KNOWN_HOSTS=test \
    DEPLOY_IMAGE=example/member@sha256:test COMPOSE_PROJECT_NAME=test DOCKER_NETWORK=test \
    AUTH_KEYS_DIR='' INTERNAL_JWT_SECRET=test MEMBER_MEDIA_JWT_SECRET=test SPRING_PROFILES_ACTIVE=test \
    MEMBER_MONGODB_URI=test KAFKA_BOOTSTRAP_SERVERS=test MEMBER_OUTBOX_RELAY_ENABLED=true \
    EUREKA_CLIENT_SERVICEURL_DEFAULTZONE=test EUREKA_INSTANCE_HOSTNAME=test \
    bash "$work/deploy.sh" > "$case_root/log" 2>&1 || status=$?
  expected=0
  [[ "$scenario" != scp ]] || expected=12
  [[ "$scenario" != ssh ]] || expected=24
  [[ "$scenario" != compose ]] || expected=23
  [[ "$scenario" != kafka ]] || expected=1
  [[ "$status" == "$expected" ]] || { cat "$case_root/log"; exit 1; }
  [[ ! -e "$(cat "$case_root/remote-path")" ]] || { echo "정리 실패: $scenario"; exit 1; }
  echo "PASS: $scenario (종료 코드 $status, 원격 파일 삭제)"
done

# latest가 바뀌어도 자동 배포는 빌드 digest, 수동 배포는 해당 커밋을 선택한다.
grep -Fq 'image_digest: ${{ steps.image.outputs.digest }}' .github/workflows/ci.yml
[[ $(grep -Fc 'image_digest: ${{ needs.build-and-test.outputs.image_digest }}' .github/workflows/ci.yml) == 2 ]]
grep -Fq '/member:sha-${{ github.sha }}' .github/workflows/ci.yml
for workflow in .github/workflows/deploy-{dev,prod}.yml; do
  grep -Fq "inputs.image_digest && format('@{0}', inputs.image_digest) || format(':sha-{0}', github.sha)" "$workflow"
  ! grep -q 'vars.IMAGE_TAG' "$workflow"
done
echo 'PASS: 개발·운영 digest 전달 및 수동 배포 SHA 태그 계약'
