# 임시 관리자 로그인 (#69) — 운영 배포 전 삭제

개발 중 관리자 화면(`/admin/questions`, `/admin/members`)을 확인하기 위한 임시 기능이다. **누구나 관리자가 되므로 운영에 나가기 전에 반드시 지운다.**

## 켜는 법

기본은 꺼져 있다. 로컬에서만 켠다.

- 백엔드: `backend/.env`에 `DEV_ADMIN_ENABLED=true` (`answerfit.dev-admin.enabled`). 꺼져 있으면 컨트롤러·서비스 빈을 만들지 않는다.
- 프론트: `frontend/.env.local`에 `DEV_ADMIN_LOGIN=true`. 꺼져 있으면 버튼을 그리지 않고, 액션을 직접 불러도 로그인시키지 않는다.

## 시나리오

- `#69-S1` 로그인 화면(페이지·모달)의 "관리자로 로그인 (임시)"를 누르면 고정된 시연 관리자(`admin@answerfit.local`)로 로그인하고 `/admin`으로 간다. 목업 모드에서는 목업의 관리자로 로그인한다.
- `#69-S2` `POST /api/v1/auth/dev/admin`은 토큰 없이 부를 수 있고 관리자 토큰(`{ accessToken }`)을 준다. 계정이 없으면 처음 부를 때 만든다(비밀번호 없음). 닉네임 "관리자"가 쓰이고 있으면 숫자를 붙인다.
- `#69-S3` 같은 이메일로 가입한 일반 회원이 있으면 관리자로 올리지 않고 `EMAIL_ALREADY_REGISTERED`(409)다.
- `#69-S4` [직접] 개발 모드에서 버튼을 눌러 관리자 화면에 들어간다.
- `#69-S5` 설정이 꺼져 있으면 `POST /api/v1/auth/dev/admin`은 404이고, 로그인 화면에 버튼이 없다.

## 지울 때

- 설정: `application.properties`의 `answerfit.dev-admin.enabled`, 두 `.env.example`의 `DEV_ADMIN_ENABLED`·`DEV_ADMIN_LOGIN`
- 백엔드: `DevAdminLoginController`, `DevAdminLoginUseCase`·`DevAdminLoginService`(auth), `DevAdminUseCase`·`DevAdminService`(user), `User.createAdmin`, `DevAdminLoginIntegrationTest`·`DevAdminLoginDisabledIntegrationTest`
- 프론트: `app/_components/DevAdminLogin`, `LoginCard`의 사용처, `features/auth`의 `isDevAdminLoginEnabled`·`loginAsDevAdmin`·`devAdminLoginAction`
- 코드에서 "운영 배포 전 삭제"로 찾을 수 있다.
