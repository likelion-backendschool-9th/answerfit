# 구글·GitHub 소셜 로그인 (#46)

결정은 [user README](README.md)를 따른다. 카카오 로그인([kakao-login.md](kakao-login.md), #12)과 같은 흐름과 가입 규칙을 쓰고, 제공자마다 다른 부분만 적는다.

## 요구사항과 시나리오

- `#46-S1` [직접] 비회원이 "구글로 계속하기"·"GitHub로 계속하기"를 누르면 각 제공자의 로그인·동의 화면으로 간다.
- `#46-S2` 처음 온 계정이면 회원과 소셜 계정을 함께 만들고 로그인한다.
- `#46-S3` 이미 연결된 계정이면 그 회원으로 로그인한다.
- `#46-S4` [직접] 로그인하면 로그인 전에 보던 화면(없으면 홈, 관리자는 관리자 화면)으로 돌아온다.
- `#46-S5` 동의를 취소하거나, `state`가 맞지 않거나, 인증이 실패하면 로그인 화면으로 돌아와 제공자 이름이 들어간 안내를 본다.
- `#46-S6` 인증되지 않은 이메일, 같은 이메일의 기존 회원, 정지·탈퇴 회원은 카카오와 같은 규칙으로 막는다.
- `#46-S7` 카카오 로그인은 구조를 바꾼 뒤에도 그대로 동작한다.

## 구조

```text
auth/
├── client/
│   ├── SocialLoginClient.java        # 제공자 공통: provider(), fetchUserInfo(code, redirectUri)
│   └── impl/
│       ├── AbstractSocialLoginClient.java  # 키 확인, 시간 제한, 토큰 교환, 오류 변환
│       ├── KakaoLoginClient.java
│       ├── GoogleLoginClient.java
│       └── GithubLoginClient.java
├── dto/
│   ├── SocialLoginRequest.java       # { code, redirectUri }
│   ├── SocialUserInfo.java           # 제공자 공통 회원 정보
│   └── TokenResponse.java
├── service/
│   ├── SocialLoginService.java       # loginOrSignUp(provider, code, redirectUri)
│   └── impl/SocialLoginServiceImpl.java
└── controller/AuthController.java    # POST /api/v1/auth/social/{provider}
```

서비스는 `SocialLoginClient` 빈을 모두 받아 `provider()`로 고른다. 새 제공자는 `impl/`에 클라이언트 하나를 더하면 된다.

## API

응답은 [API 응답 형식](../../api-response.md)대로 `ApiResponse`로 감싼다.

| 요청 | 성공 `data` |
| --- | --- |
| `POST /api/v1/auth/social/{kakao\|google\|github}` `{ code, redirectUri }` | `{ accessToken }` |

모르는 제공자는 404 `API_NOT_FOUND`다. 오류 코드는 [kakao-login.md](kakao-login.md#api) 표와 같고, `SOCIAL_*`와 `EMAIL_NOT_VERIFIED`의 `detail`에는 제공자 이름이 들어간다(예: "GitHub 인증에 실패했어요. 다시 시도해 주세요.").

## 제공자별 차이

| | 구글 | GitHub |
| --- | --- | --- |
| 동의 화면 | `https://accounts.google.com/o/oauth2/v2/auth`, `scope=openid email profile` | `https://github.com/login/oauth/authorize`, `scope=read:user user:email` |
| 토큰 | `POST https://oauth2.googleapis.com/token` | `POST https://github.com/login/oauth/access_token` (`Accept: application/json`) |
| 회원 정보 | `GET https://openidconnect.googleapis.com/v1/userinfo` | `GET https://api.github.com/user`, `GET https://api.github.com/user/emails` |
| 회원번호 | `sub` | `id` |
| 이메일 | `email`, `email_verified` | `/user/emails`의 대표(`primary`) 이메일과 `verified` |
| 닉네임 후보 | `name` | `login` |

- GitHub는 회원이 이메일을 비공개로 두면 `/user`의 `email`이 비어 있다. 그래서 `user:email` 권한으로 `/user/emails`를 따로 부른다.
- GitHub는 대표 이메일만 쓴다. 대표 이메일이 인증되지 않았으면 다른 인증된 이메일이 있어도 가입시키지 않는다. 어떤 이메일로 가입될지 회원이 예상할 수 있게 하기 위해서다.
- GitHub는 잘못된 인가 코드에도 200과 `{"error": ...}`로 답한다. `access_token`이 없으면 인증 실패로 본다.
- GitHub API는 `User-Agent`가 없으면 거절해 `AnswerFit`을 보낸다.
- 닉네임 후보가 규칙(2~12자, 한글·영문·숫자)에 맞지 않으면 카카오와 같이 `회원` 뒤에 숫자를 붙인다. GitHub `login`의 `-`가 여기에 걸린다.

## 범위 밖

- 계정 설정의 소셜 계정 연결·해제
- 리프레시 토큰, 로그아웃 API

## 작업 순서

1. 카카오 전용 구조를 제공자 공통 구조로 바꾸기(`auth/client`, `impl/`, 메서드명)
2. 구글·GitHub 클라이언트와 `POST /api/v1/auth/social/{provider}`
3. 프론트: 제공자별 동의 화면 주소, `/auth/{provider}/callback`, 제공자 이름이 들어간 안내
4. 구글 OAuth 클라이언트, GitHub OAuth App을 등록하고 실제 계정으로 `#46-S1`, `#46-S4` 확인

## 가정

- Redirect URI는 `{SITE_URL}/auth/google/callback`, `{SITE_URL}/auth/github/callback`이다.
- GitHub OAuth App `AnswerFit`(소유자 `jh09-13`)에 Redirect URI를 등록한다. 앱 하나에 10개까지 넣을 수 있어 테스트 서버 주소도 같은 앱에 더한다.
- 구글 OAuth 클라이언트는 Google Cloud 프로젝트 `AnswerFit`에 있다. 앱이 테스트 상태라 테스트 사용자로 등록한 계정만 로그인할 수 있다.
- 구글은 `localhost`가 아닌 Redirect URI에 `https`를 요구한다. 테스트 서버(`answerfit.newlecture.com`)에서 구글 로그인을 쓰려면 https가 필요하다.

## 참고

- 구글 웹 서버 OAuth: https://developers.google.com/identity/protocols/oauth2/web-server
- 구글 OpenID Connect: https://developers.google.com/identity/openid-connect/openid-connect
- GitHub OAuth App 인증: https://docs.github.com/ko/apps/oauth-apps/building-oauth-apps/authorizing-oauth-apps
- GitHub 이메일 API: https://docs.github.com/ko/rest/users/emails
