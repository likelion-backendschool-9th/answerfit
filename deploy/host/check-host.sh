#!/usr/bin/env bash
set -uo pipefail

usage() {
    echo 'Usage: bash deploy/host/check-host.sh [--preflight] [DEPLOY_PATH]'
    echo 'Run as the deployment SSH user. DEPLOY_PATH defaults to the current directory.'
}

preflight=false
if [[ ${1:-} == --help || ${1:-} == -h ]]; then
    usage
    exit 0
fi
if [[ ${1:-} == --preflight ]]; then
    preflight=true
    shift
fi
if (( $# > 1 )) || [[ ${1:-} == -* ]]; then
    usage >&2
    exit 2
fi

failures=0
ok() { printf '[OK] %s\n' "$1"; }
note() { printf '[참고] %s\n' "$1"; }
fail() {
    printf '[실패] %s\n' "$1" >&2
    failures=$((failures + 1))
}

if ! cd -- "${1:-${DEPLOY_PATH:-.}}"; then
    fail 'DEPLOY_PATH로 이동할 수 없습니다.'
    exit 1
fi
printf 'AnswerFit 배포 디렉터리: %s\n' "$PWD"

for path in .env compose.prod.yaml nginx/server.conf \
    backend/sql/init-production.sql backend/sql/production-baseline.sql \
    backend/sql/local-signup-postgresql.sql backend/sql/answer-evaluation-postgresql.sql \
    backend/sql/notification-postgresql.sql backend/sql/personality-rubric-unit-postgresql.sql; do
    if [[ ! -f $path || ! -r $path ]]; then
        fail "$path 파일을 읽을 수 없습니다."
    fi
done

# 배포 워크플로는 이 디렉터리를 배포할 main 커밋으로 앞으로 감는다(git merge --ff-only).
if ! command -v git >/dev/null 2>&1; then
    fail '배포 디렉터리를 갱신할 git을 찾을 수 없습니다.'
elif [[ $(git rev-parse --show-toplevel 2>/dev/null) != "$(pwd -P)" ]]; then
    fail '배포 디렉터리가 저장소 작업 트리가 아닙니다. 저장소를 이 경로에 git clone 하세요.'
elif [[ $(git symbolic-ref --quiet --short HEAD) != main ]]; then
    fail '배포 디렉터리가 main 브랜치가 아닙니다. git switch main 하세요.'
elif [[ -n $(git status --porcelain --untracked-files=no) ]]; then
    fail '배포 디렉터리의 추적 파일이 고쳐져 있어 배포 때 갱신이 멈춥니다. 고친 내용은 PR로 올리고 git restore 하세요.'
else
    ok '배포 디렉터리가 깨끗한 main 작업 트리입니다.'
fi

if command -v docker >/dev/null 2>&1 && docker info --format '{{.ServerVersion}}' >/dev/null 2>&1; then
    ok '현재 계정에서 Docker 데몬에 연결할 수 있습니다.'
    if docker compose version --short >/dev/null 2>&1; then
        ok 'Docker Compose 플러그인을 사용할 수 있습니다.'
    else
        fail 'Docker Compose 플러그인을 사용할 수 없습니다.'
    fi
else
    fail '현재 계정에서 Docker 데몬에 연결할 수 없습니다.'
fi
if ! command -v curl >/dev/null 2>&1; then
    fail 'HTTP·HTTPS 점검에 필요한 curl을 찾을 수 없습니다.'
fi
if [[ -s ${HOME:-}/.ssh/authorized_keys ]]; then
    ok '현재 계정의 SSH 공개키 파일이 있습니다.'
else
    note '기본 SSH 공개키 파일을 확인할 수 없습니다. 배포 계정의 SSH 인증 설정을 확인하세요.'
fi
if (( failures > 0 )); then
    exit 1
fi

compose() { docker compose -f compose.prod.yaml "$@"; }
setting() {
    awk -v key="$1" 'index($0, key "=") == 1 { print substr($0, length(key) + 2); exit }' <<< "$settings"
}

# Compose의 보간 결과를 사용한다. .env를 셸에서 실행하거나 비밀값을 출력하지 않는다.
if ! compose config --quiet >/dev/null 2>&1 \
    || ! settings=$(compose config --environment 2>/dev/null) \
    || ! images=$(compose config --images 2>/dev/null); then
    fail 'Compose 설정을 해석할 수 없습니다. .env의 필수 값과 compose.prod.yaml을 확인하세요.'
    exit 1
fi
site_url=$(setting SITE_URL)
team_port=$(setting TEAM_PORT)
image_prefix=$(setting IMAGE_PREFIX)
image_tag=$(setting IMAGE_TAG)
jwt_secret=$(setting JWT_SECRET)
postgres_user=$(setting POSTGRES_USER)
unset settings
image_tag=${image_tag:-latest}

# 관리자 계정은 볼륨을 처음 만들 때 생기고, 초기화 SQL이 같은 이름으로 앱 계정을 만들려다 실패한다.
if [[ $postgres_user == answerfit_app ]]; then
    fail 'POSTGRES_USER에 앱 계정 이름 answerfit_app을 쓸 수 없습니다. 다른 관리자 이름을 정하세요.'
fi

if [[ ! $jwt_secret =~ [^[:space:]] ]] || (( $(printf '%s' "$jwt_secret" | wc -c) < 32 )); then
    fail 'JWT_SECRET에 32바이트 이상의 서명 키를 설정하세요.'
fi
unset jwt_secret

site_pattern='^https://([[:alnum:]][[:alnum:].-]*)(:([0-9]{1,5}))?/?$'
valid_port() {
    [[ $1 =~ ^[0-9]{1,5}$ ]] && (( 10#$1 >= 1 && 10#$1 <= 65535 ))
}
if [[ $site_url =~ $site_pattern ]]; then
    site_host=${BASH_REMATCH[1]}
    site_port=${BASH_REMATCH[3]:-443}
    site_authority=${site_url#https://}
    site_authority=${site_authority%/}
    if [[ $site_host == example.com ]] || ! valid_port "$site_port"; then
        fail 'SITE_URL에 할당된 공개 HTTPS 주소를 지정하세요.'
    fi
else
    fail 'SITE_URL은 경로 없이 공개 HTTPS 주소로 지정해야 합니다.'
fi
if ! valid_port "$team_port"; then
    fail 'TEAM_PORT는 1~65535 사이의 포트여야 합니다.'
fi

if [[ $image_prefix =~ ^ghcr\.io/[a-z0-9._-]+/[a-z0-9._-]+$ ]]; then
    for service in backend frontend ai-server; do
        if ! grep -Fxq -- "$image_prefix-$service:$image_tag" <<< "$images"; then
            fail "$service 이미지가 IMAGE_PREFIX와 IMAGE_TAG 설정에 맞지 않습니다."
        fi
    done
else
    fail 'IMAGE_PREFIX는 소문자 형식의 ghcr.io/<소유자>/<저장소>여야 합니다.'
fi
if (( failures > 0 )); then
    exit 1
fi
ok '운영 Compose 필수 값과 앱 이미지 3개의 경로를 확인했습니다.'

check_http() {
    local label=$1 url=$2 allow_wait=$3 status
    shift 3
    status=$(curl --disable --noproxy '*' --silent --max-time 8 --output /dev/null \
        --write-out '%{http_code}' "$@" -- "$url") || {
        fail "$label 요청 실패 (curl 종료 코드 $?). DNS·연결·TLS 인증서를 확인하세요."
        return
    }
    case $status in
        2[0-9][0-9]|3[0-9][0-9]) ok "$label (HTTP $status)" ;;
        502|503)
            if [[ $allow_wait == true ]]; then
                note "$label (HTTP $status). 앱을 시작한 뒤 다시 점검하세요."
            else
                fail "$label (HTTP $status)"
            fi
            ;;
        *) fail "$label (HTTP $status)" ;;
    esac
}

if [[ $preflight == false ]]; then
    if containers=$(compose ps --all --format '{{.Service}} {{.State}} {{.Health}}' 2>/dev/null); then
        for service in nginx frontend backend ai-server postgres; do
            if awk -v service="$service" '
                $1 == service { found = 1; if ($2 != "running" || $3 != "healthy") failed = 1 }
                END { exit !found || failed }
            ' <<< "$containers"; then
                ok "$service 컨테이너가 실행 중이며 healthy 상태입니다."
            else
                fail "$service 컨테이너가 미실행 상태이거나 상태 검사를 통과하지 못했습니다."
            fi
        done
    else
        fail '운영 컨테이너 상태를 읽을 수 없습니다.'
    fi
    loopback="127.0.0.1:$((10#$team_port))"
    if published=$(compose port nginx 80 2>/dev/null) && [[ $published == "$loopback" ]]; then
        check_http '팀 Nginx 루프백 응답' "http://$loopback/" false \
            --header "Host: $site_authority" --header 'X-Forwarded-Proto: https'
    else
        fail "팀 Nginx의 공개 주소가 $loopback 설정과 일치하지 않습니다."
    fi
fi
check_http '호스트 Nginx HTTPS 응답' "$site_url" "$preflight" \
    --resolve "$site_host:$site_port:127.0.0.1"
check_http '공개 도메인 HTTPS 응답' "$site_url" "$preflight"

if (( failures > 0 )); then
    printf '[실패] %d개 항목을 확인하세요.\n' "$failures" >&2
    exit 1
fi
if [[ $preflight == true ]]; then
    ok '첫 배포 전 점검을 마쳤습니다.'
else
    ok '운영 스택 점검을 마쳤습니다.'
fi
