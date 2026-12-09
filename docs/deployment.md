# 운영 배포

## 서버 준비

1. 배포 SSH 계정으로 저장소의 `main`을 워크플로의 `DEPLOY_PATH`에 받는다. 저장소 기본 브랜치가 `develop`이라 `--branch main`을 붙인다. 이미 받아 둔 디렉터리는 첫 점검 전에 최신 `main`으로 맞춘다.

   ```sh
   git clone --branch main https://github.com/likelion-backendschool-9th/answerfit.git <DEPLOY_PATH>
   # 이미 받아 둔 경우
   git -C <DEPLOY_PATH> switch main && git -C <DEPLOY_PATH> pull --ff-only origin main
   ```

   이 디렉터리는 `main` 브랜치로 두고 추적 파일을 서버에서 고치지 않는다. 배포 때 워크플로가 이 디렉터리를 배포하는 커밋으로 앞으로 감아 `compose.prod.yaml`, `nginx/server.conf`, `backend/sql/`을 이미지와 같은 커밋으로 맞춘다. 고친 추적 파일이 있거나, 감은 뒤 HEAD가 배포 커밋이 아니면(서버가 이미 더 새 커밋인 경우) 컨테이너를 바꾸기 전에 배포가 멈춘다.
2. `.env.prod.example`을 서버 디렉터리의 `.env`로 복사해 권한을 `600`으로 제한한다. 할당된 `TEAM_PORT`와 공개 HTTPS 주소 `SITE_URL`, DB 비밀번호 두 개, 32바이트 이상 `JWT_SECRET`, 백엔드와 AI 서버가 공유할 `INTERNAL_TOKEN`, 두 LLM 제공자 키를 채운다. 소셜 로그인과 답변 STT(`GROQ_API_KEY`), PT 기사 검색(`NAVER_CLIENT_ID`·`NAVER_CLIENT_SECRET`)을 쓸 때는 해당 설정도 채운다. 질문 음성(TTS)은 키가 필요 없다. 예시 파일의 `ANSWERFIT_*_ENABLED`는 모두 `false`라 그대로 두면 AI 질문 생성·평가와 알림이 꺼진 채로 뜬다. 쓸 기능은 `true`로 바꾼다.
3. 호스트 Nginx에서 공개 HTTPS 요청을 `127.0.0.1:${TEAM_PORT}`로 전달한다. 호스트 Nginx는 공개 `Host`와 `X-Forwarded-Proto: https`를 전달하고, 스트리밍 버퍼링을 끄고 업로드 크기 제한(`client_max_body_size 126m`)을 컨테이너 Nginx에 맞춘다. 면접 녹화는 영상과 음성을 한 요청으로 올리고 Spring이 요청 전체 126MB까지 받으므로, 이보다 작으면 큰 녹화가 413으로 막힌다.
4. GHCR 이미지가 비공개라면 배포 서버의 SSH 계정으로 GHCR 읽기 인증을 설정한다. GitHub Actions의 `production` 환경에 `DEPLOY_PATH`, `DEPLOY_SSH_FINGERPRINT`, `DEPLOY_SSH_PORT`(22가 아닐 때) 변수와 `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY` 시크릿을 준비한다. `DEPLOY_SSH_FINGERPRINT`는 배포 액션(Go SSH 클라이언트)이 먼저 고르는 호스트키의 지문이라, 서버에 ECDSA 키가 있으면 ECDSA 지문(`ssh-keyscan -p <포트> -t ecdsa <호스트> | ssh-keygen -lf -`)을 넣는다. 서버 준비가 끝나면 저장소 변수 `PRODUCTION_DEPLOY_ENABLED`를 `true`로 설정한다. 그 뒤 `main` push나 Actions 탭의 수동 실행(`main` 선택)으로 배포한다.

## 호스트 점검

배포 SSH 계정으로 배포 디렉터리의 `deploy/host/check-host.sh`를 실행한다. 마지막 인자는 워크플로의 `DEPLOY_PATH`와 같은 디렉터리다. 스크립트는 설정을 읽고 HTTP 요청을 보내며 서비스나 파일을 수정하지 않는다.

```sh
bash deploy/host/check-host.sh --preflight /path/to/deploy
bash deploy/host/check-host.sh /path/to/deploy
```

첫 명령은 앱을 올리기 전에 사용한다. 이때 HTTPS에서 `502` 또는 `503`이 나오면 앱 기동을 기다리는 상태로 표시한다. 두 명령 모두 배포 디렉터리가 깨끗한 `main` 작업 트리인지 확인한다. 배포 후에는 두 번째 명령으로 컨테이너 상태, 로컬 Nginx 포트, 호스트와 공개 도메인의 HTTPS를 확인한다. GitHub Actions의 SSH 설정과 GHCR의 비공개 이미지 읽기 권한은 배포 설정에서 각각 확인한다.

## 데이터와 이미지

PostgreSQL의 신규 볼륨은 `backend/sql/init-production.sql`로 초기화한다. DB 이름(`POSTGRES_DB`)과 관리자 계정(`POSTGRES_USER`, 기본 `postgres`)·비밀번호(`POSTGRES_PASSWORD`)는 `.env`에서 정하고, Postgres 이미지가 볼륨을 처음 만들 때만 적용한다. 관리자 이름에는 앱 계정 이름 `answerfit_app`을 쓸 수 없다. 같은 이름의 앱 계정을 만들다 초기화가 실패하므로, 배포 워크플로가 컨테이너를 띄우기 전에 거부하고 초기화 SQL과 `check-host.sh`도 같은 값을 거부한다.

초기화 SQL이 실패해도 볼륨에는 이미 `PG_VERSION`이 생겨, 원인을 고쳐 다시 띄우면 Postgres가 초기화를 건너뛰고 빈 DB로 뜬다. 새 볼륨의 초기화가 실패했다면 원인을 고친 뒤 그 볼륨을 지우고(`docker compose -f compose.prod.yaml down postgres` 후 `docker volume rm <프로젝트 이름>_postgres_data`) 다시 배포한다.

이미 만든 볼륨에서 바꿀 때는 값마다 다르다. 볼륨을 새로 만들면 데이터가 지워지므로 아래처럼 기존 DB를 고치는 쪽을 먼저 쓴다.

- `POSTGRES_DB`: 백엔드 접속 주소가 바로 바뀌어 없는 DB로 접속하고 뜨지 않는다. 바꾸기 전에 기존 관리자로 DB 이름을 바꾼다(`ALTER DATABASE … RENAME TO …`, 그 DB의 접속을 모두 끊은 뒤 다른 DB에 접속해 실행).
- `POSTGRES_USER`·`POSTGRES_PASSWORD`: 기존 역할에 반영되지 않는다. 앱은 `answerfit_app`으로 접속해 영향이 없지만, `POSTGRES_USER`만 바꾸면 컨테이너의 관리자 명령(`psql -U "$POSTGRES_USER"`)이 없는 역할로 접속해 실패한다. 기존 관리자로 접속해 역할을 만들거나 이름·비밀번호를 바꾸고(`CREATE ROLE … LOGIN SUPERUSER PASSWORD …`, `ALTER ROLE … RENAME TO`, `ALTER ROLE … PASSWORD`), 새 계정으로 `psql -U <새 이름> -d "$POSTGRES_DB"` 접속이 되는 것을 확인한 뒤 `.env`를 바꾼다. `CREATE ROLE`은 기본이 `NOLOGIN`이라 `LOGIN`을 빼면 그 계정으로 접속할 수 없다. 접속 중인 자기 역할의 이름은 바꿀 수 없으므로, 이름을 바꿀 때는 새 관리자 역할을 만들어 쓴다.

앱은 관리자 계정이 아니라 최소 권한의 `answerfit_app` 계정으로 접속하고 시작 시 JPA 스키마를 검증한다. 이미 데이터가 있는 볼륨에 필요한 스키마 변경과 계정 설정은 DB 담당자가 사전에 적용한다. DB와 서류·면접 영상 원본은 각각 `postgres_data`, `uploads_data` 볼륨에 저장되므로 배포 사이에 Compose 프로젝트 이름을 유지한다.

`main` 푸시로 배포할 때 워크플로가 현재 커밋에 해당하는 `IMAGE_PREFIX`와 `IMAGE_TAG`를 전달한다. 수동으로 같은 이미지를 반영하거나 롤백하려면 서버의 `.env`에 해당 값을 지정하고 아래 명령을 실행한다. 운영 설정 확인에는 비밀값을 출력하지 않는 `config --quiet`를 사용한다.

```sh
docker compose -f compose.prod.yaml config --quiet
docker compose --parallel 1 -f compose.prod.yaml pull
docker compose -f compose.prod.yaml up -d --no-build --wait --wait-timeout 120
```

`nginx/server.conf`는 파일 단위로 마운트되어 내용만 바뀌면 Compose가 컨테이너를 다시 만들지 않는다. 그래서 워크플로는 배포 커밋에서 이 파일이 바뀌었을 때 nginx만 다시 만든다. 손으로 설정을 반영할 때도 `docker compose -f compose.prod.yaml up -d --no-build --force-recreate nginx`를 실행한다.

배포에 성공하면 워크플로가 성공한 배포 커밋을 최근 두 개까지 `.git/answerfit-deploy-history`에 기록한다. 그리고 서비스마다 지금 이미지와 직전 성공 배포의 이미지만 남기고 이 앱의 다른 이미지를 지운다. 실패한 배포는 기록하지 않아, 그 사이 실패가 있어도 마지막으로 정상이던 이미지가 남는다. 직전 성공 이미지로는 받지 않고 바로 롤백할 수 있고, 그보다 오래된 커밋은 `pull`로 다시 받는다. 같은 호스트의 다른 이미지는 지우지 않는다.

이미지는 `--parallel 1`로 하나씩 받는다. 운영 서버의 Docker(containerd 이미지 저장소)는 여러 이미지가 같은 층을 동시에 풀면 `failed to extract layer … lchown … no such file`로 실패한다. 첫 운영 배포에서 이 오류로 `pull`이 실패했고, 하나씩 받으면 정상으로 받아졌다. 받는 시간이 조금 늘지만 재시도 없이 배포된다.

소스를 보유한 머신에서 직접 빌드해 검증하려면 `docker compose -f compose.prod.yaml up -d --build --wait`를 실행한다.

## 첫 배포 뒤 준비

빈 DB에는 회원과 출제할 질문이 없다. 앱이 떠도 아래를 마쳐야 면접을 시작할 수 있다.

1. 관리자로 쓸 계정으로 사이트에 가입한다.
2. 첫 관리자는 운영 DB에서 SQL로 한 번 지정한다([관리자 계정 지정·해제](backend/user/admin-roles.md)). 그다음 관리자는 관리자 화면 `/admin/admins`에서 이메일로 지정한다.

   ```sh
   docker compose -f compose.prod.yaml exec postgres sh -c 'psql -U "${POSTGRES_USER:-postgres}" -d "$POSTGRES_DB" -c "$0"' \
     "UPDATE users SET role = 'ADMIN' WHERE lower(email) = lower('<관리자 이메일>') AND deleted_at IS NULL;"
   ```

   컨테이너 안의 `POSTGRES_USER`(없으면 `postgres`)·`POSTGRES_DB`를 써서 `.env`의 DB 이름·관리자 계정과 상관없이 같은 명령으로 된다. `UPDATE 1`이 나와야 한다. 바뀐 역할은 다시 로그인하지 않아도 다음 요청부터 반영된다.
3. 관리자 화면 `/admin/questions`에서 출제할 질문을 등록하고 승인한다. 면접 한 회차는 유형마다 3~8개를 고르므로, 고를 수 있는 최대 개수만큼 질문이 있어야 그 개수로 면접을 만들 수 있다.
   - CS: 승인되고 모범답안이 있는 질문. 모자라면 "출제할 수 있는 CS 질문이 부족해요"로 면접 생성이 실패한다.
   - 인성: 승인되고 평가 단위(능력단위)가 지정된 질문. 모자라면 "출제할 수 있는 인성 질문이 부족해요"다.
   - 경험 면접과 PT는 문제은행을 쓰지 않는다. PT 사기업 기사는 `NAVER_CLIENT_ID`·`NAVER_CLIENT_SECRET`이 있어야 나온다.
4. 일반 회원 계정으로 CS·인성·경험 면접을 하나씩 시작해 질문이 나오고, 답변 뒤 결과까지 나오는지 확인한다.
