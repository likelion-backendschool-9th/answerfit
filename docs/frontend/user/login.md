# 로그인

백엔드: [user README](../../backend/user/README.md), [이메일 로그인](../../backend/user/local-login.md) · 주소 `/login`, `/auth/{kakao|google|github}/callback`

## 소셜 로그인 (#12 카카오, #46 구글·GitHub)

시나리오는 [kakao-login.md](../../backend/user/kakao-login.md), [social-login.md](../../backend/user/social-login.md)를 따른다. 세 제공자가 같은 흐름을 쓰고, 제공자마다 다른 동의 화면 주소와 권한은 `features/auth/social.ts`의 `SOCIAL_LOGIN_PROVIDERS`에 둔다.

1. 소셜 버튼을 누르면 서버 액션이 `state`를 만든다. `state`와 돌아갈 주소를 httpOnly 쿠키(`social-login`, 10분, 그 제공자의 콜백 경로에만 보냄)에 두고 제공자의 동의 화면으로 보낸다.
2. 제공자가 `/auth/{provider}/callback`으로 돌려보내면 라우트 핸들러가 쿠키의 `state`와 비교한다. 맞으면 인가 코드를 백엔드 `POST /api/v1/auth/social/{provider}`로 넘기고, 받은 토큰으로 로그인한다. 모르는 제공자는 404다.
3. 실패하면 `/login?error=<코드>`로 보낸다. 로그인 화면은 코드에 맞는 안내를 소셜 버튼 아래에 보인다. 모르는 코드는 안내하지 않는다.
   - 안내 문장(정지 사유처럼 백엔드가 쓴 문장, "구글 로그인을 취소했어요"처럼 제공자 이름이 들어간 문장)은 주소에 넣지 않고 1분짜리 쿠키(`login-notice`)로 넘긴다. 쿠키가 없으면 제공자 이름이 없는 공통 문장을 보인다. 주소에 문장을 넣으면 누구나 가짜 안내를 담은 링크를 만들 수 있다.
   - 쿠키에는 오류 코드를 함께 담고, 주소의 코드와 같을 때만 그 문장을 쓴다. 앞선 실패의 문장이 다른 실패의 안내를 덮지 않게 하기 위해서다.

- 목업 모드에서는 제공자로 가지 않고 시연 회원으로 바로 로그인한다.
- 소셜 로그인은 "로그인 상태 유지"를 따르지 않고, 브라우저를 닫을 때까지 유지한다.

## 환경 변수

| 이름 | 설명 |
| --- | --- |
| `KAKAO_CLIENT_ID` | 카카오 앱 REST API 키(`AnswerFit`) |
| `GOOGLE_CLIENT_ID` | 구글 OAuth 클라이언트 ID |
| `GITHUB_CLIENT_ID` | GitHub OAuth App의 Client ID |
| `SITE_URL` | 이 사이트의 주소. Redirect URI `{SITE_URL}/auth/{provider}/callback`을 만든다 |

키가 없으면 그 제공자의 버튼이 "○○ 로그인이 아직 설정되지 않았어요"라고 안내한다.

## 이용 정지 (#71)

- 로그인한 회원이 정지되면 다음 화면을 열 때 세션 확인(`/api/v1/members/me`)이 `SUSPENDED`로 거절된다. 화면을 그리는 중에는 쿠키를 지울 수 없어 `/auth/suspended` 라우트로 보내고, 거기서 토큰을 지운 뒤 `/login?error=SUSPENDED`로 보낸다.
- 정지 사유·해제일 문장은 백엔드가 쓴 그대로 1분짜리 `login-notice` 쿠키로 넘긴다(소셜 로그인 실패와 같은 방식).
