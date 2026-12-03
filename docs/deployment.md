# 운영 배포

## 서버 준비

1. 워크플로의 `DEPLOY_PATH`가 가리키는 서버 디렉터리에 `compose.prod.yaml`, `nginx/server.conf`, `backend/sql/`을 저장소와 같은 상대 경로로 배치한다. 이 설정 파일을 바꿀 때도 서버에 반영한다.
2. `.env.prod.example`을 서버 디렉터리의 `.env`로 복사해 권한을 `600`으로 제한한다. 할당된 `TEAM_PORT`와 공개 HTTPS 주소 `SITE_URL`, DB 비밀번호 두 개, 32바이트 이상 `JWT_SECRET`, 백엔드와 AI 서버가 공유할 `INTERNAL_TOKEN`, 두 LLM 제공자 키를 채운다. 소셜 로그인과 답변 STT(`GROQ_API_KEY`)를 쓸 때는 해당 설정도 채운다. 질문 음성(TTS)은 키가 필요 없다.
3. 호스트 Nginx에서 공개 HTTPS 요청을 `127.0.0.1:${TEAM_PORT}`로 전달한다. 호스트 Nginx는 공개 `Host`와 `X-Forwarded-Proto: https`를 전달하고, 스트리밍 버퍼링과 업로드 크기 제한을 컨테이너 Nginx에 맞춘다.
4. GHCR 이미지가 비공개라면 배포 서버의 SSH 계정으로 GHCR 읽기 인증을 설정한다. GitHub Actions의 `production` 환경에 `DEPLOY_PATH`, `DEPLOY_SSH_FINGERPRINT` 변수와 `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY` 시크릿을 준비한다. 서버 준비가 끝나면 저장소 변수 `PRODUCTION_DEPLOY_ENABLED`를 `true`로 설정한다.

## 호스트 점검

`deploy/host/check-host.sh`를 서버에 복사하고 배포 SSH 계정으로 아래 명령을 실행한다. 마지막 인자는 워크플로의 `DEPLOY_PATH`와 같은 디렉터리다. 스크립트는 설정을 읽고 HTTP 요청을 보내며 서비스나 파일을 수정하지 않는다.

```sh
bash deploy/host/check-host.sh --preflight /path/to/deploy
bash deploy/host/check-host.sh /path/to/deploy
```

첫 명령은 앱을 올리기 전에 사용한다. 이때 HTTPS에서 `502` 또는 `503`이 나오면 앱 기동을 기다리는 상태로 표시한다. 배포 후에는 두 번째 명령으로 컨테이너 상태, 로컬 Nginx 포트, 호스트와 공개 도메인의 HTTPS를 확인한다. GitHub Actions의 SSH 설정과 GHCR의 비공개 이미지 읽기 권한은 배포 설정에서 각각 확인한다.

## 데이터와 이미지

PostgreSQL의 신규 볼륨은 `backend/sql/init-production.sql`로 초기화한다. 앱은 `answerfit_app` 계정으로 접속하고 시작 시 JPA 스키마를 검증한다. 이미 데이터가 있는 볼륨에 필요한 스키마 변경과 계정 설정은 DB 담당자가 사전에 적용한다. DB와 서류·면접 영상 원본은 각각 `postgres_data`, `uploads_data` 볼륨에 저장되므로 배포 사이에 Compose 프로젝트 이름을 유지한다.

`main` 푸시로 배포할 때 워크플로가 현재 커밋에 해당하는 `IMAGE_PREFIX`와 `IMAGE_TAG`를 전달한다. 수동으로 같은 이미지를 반영하거나 롤백하려면 서버의 `.env`에 해당 값을 지정하고 아래 명령을 실행한다. 운영 설정 확인에는 비밀값을 출력하지 않는 `config --quiet`를 사용한다.

```sh
docker compose -f compose.prod.yaml config --quiet
docker compose -f compose.prod.yaml pull
docker compose -f compose.prod.yaml up -d --no-build --wait --wait-timeout 120
```

소스를 보유한 머신에서 직접 빌드해 검증하려면 `docker compose -f compose.prod.yaml up -d --build --wait`를 실행한다.
