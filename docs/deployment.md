# 운영 배포

## 서버 준비

1. 배포 SSH 계정으로 저장소를 워크플로의 `DEPLOY_PATH`에 받는다(`git clone https://github.com/likelion-backendschool-9th/answerfit.git <DEPLOY_PATH>`). 이 디렉터리는 `main` 브랜치로 두고 추적 파일을 서버에서 고치지 않는다. 배포 때 워크플로가 이 디렉터리를 배포하는 커밋으로 앞으로 감아서 `compose.prod.yaml`, `nginx/server.conf`, `backend/sql/`이 이미지와 같은 커밋이 된다. 서버에서 고친 추적 파일이 있으면 앞으로 감기가 실패해 컨테이너를 바꾸기 전에 배포가 멈춘다.
2. `.env.prod.example`을 서버 디렉터리의 `.env`로 복사해 권한을 `600`으로 제한한다. 할당된 `TEAM_PORT`와 공개 HTTPS 주소 `SITE_URL`, DB 비밀번호 두 개, 32바이트 이상 `JWT_SECRET`, 백엔드와 AI 서버가 공유할 `INTERNAL_TOKEN`, 두 LLM 제공자 키를 채운다. 소셜 로그인과 답변 STT(`GROQ_API_KEY`), PT 기사 검색(`NAVER_CLIENT_ID`·`NAVER_CLIENT_SECRET`)을 쓸 때는 해당 설정도 채운다. 질문 음성(TTS)은 키가 필요 없다. 예시 파일의 `ANSWERFIT_*_ENABLED`는 모두 `false`라 그대로 두면 AI 질문 생성·평가와 알림이 꺼진 채로 뜬다. 쓸 기능은 `true`로 바꾼다.
3. 호스트 Nginx에서 공개 HTTPS 요청을 `127.0.0.1:${TEAM_PORT}`로 전달한다. 호스트 Nginx는 공개 `Host`와 `X-Forwarded-Proto: https`를 전달하고, 스트리밍 버퍼링과 업로드 크기 제한을 컨테이너 Nginx에 맞춘다.
4. GHCR 이미지가 비공개라면 배포 서버의 SSH 계정으로 GHCR 읽기 인증을 설정한다. GitHub Actions의 `production` 환경에 `DEPLOY_PATH`, `DEPLOY_SSH_FINGERPRINT`, `DEPLOY_SSH_PORT`(22가 아닐 때) 변수와 `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY` 시크릿을 준비한다. `DEPLOY_SSH_FINGERPRINT`는 배포 액션(Go SSH 클라이언트)이 먼저 고르는 호스트키의 지문이라, 서버에 ECDSA 키가 있으면 ECDSA 지문(`ssh-keyscan -p <포트> -t ecdsa <호스트> | ssh-keygen -lf -`)을 넣는다. 서버 준비가 끝나면 저장소 변수 `PRODUCTION_DEPLOY_ENABLED`를 `true`로 설정한다. 그 뒤 `main` push나 Actions 탭의 수동 실행(`main` 선택)으로 배포한다.

## 호스트 점검

배포 SSH 계정으로 배포 디렉터리의 `deploy/host/check-host.sh`를 실행한다. 마지막 인자는 워크플로의 `DEPLOY_PATH`와 같은 디렉터리다. 스크립트는 설정을 읽고 HTTP 요청을 보내며 서비스나 파일을 수정하지 않는다.

```sh
bash deploy/host/check-host.sh --preflight /path/to/deploy
bash deploy/host/check-host.sh /path/to/deploy
```

첫 명령은 앱을 올리기 전에 사용한다. 이때 HTTPS에서 `502` 또는 `503`이 나오면 앱 기동을 기다리는 상태로 표시한다. 두 명령 모두 배포 디렉터리가 깨끗한 `main` 작업 트리인지 확인한다. 배포 후에는 두 번째 명령으로 컨테이너 상태, 로컬 Nginx 포트, 호스트와 공개 도메인의 HTTPS를 확인한다. GitHub Actions의 SSH 설정과 GHCR의 비공개 이미지 읽기 권한은 배포 설정에서 각각 확인한다.

## 데이터와 이미지

PostgreSQL의 신규 볼륨은 `backend/sql/init-production.sql`로 초기화한다. 앱은 `answerfit_app` 계정으로 접속하고 시작 시 JPA 스키마를 검증한다. 이미 데이터가 있는 볼륨에 필요한 스키마 변경과 계정 설정은 DB 담당자가 사전에 적용한다. DB와 서류·면접 영상 원본은 각각 `postgres_data`, `uploads_data` 볼륨에 저장되므로 배포 사이에 Compose 프로젝트 이름을 유지한다.

`main` 푸시로 배포할 때 워크플로가 현재 커밋에 해당하는 `IMAGE_PREFIX`와 `IMAGE_TAG`를 전달한다. 수동으로 같은 이미지를 반영하거나 롤백하려면 서버의 `.env`에 해당 값을 지정하고 아래 명령을 실행한다. 운영 설정 확인에는 비밀값을 출력하지 않는 `config --quiet`를 사용한다.

```sh
docker compose -f compose.prod.yaml config --quiet
docker compose -f compose.prod.yaml pull
docker compose -f compose.prod.yaml up -d --no-build --wait --wait-timeout 120
```

배포가 끝나면 워크플로가 서비스마다 지금 이미지와 바로 전 이미지만 남기고 이 앱의 옛 이미지를 지운다. 바로 전 이미지로는 받지 않고 바로 롤백할 수 있고, 그보다 오래된 커밋은 `pull`로 다시 받는다. 같은 호스트의 다른 이미지는 지우지 않는다.

소스를 보유한 머신에서 직접 빌드해 검증하려면 `docker compose -f compose.prod.yaml up -d --build --wait`를 실행한다.
