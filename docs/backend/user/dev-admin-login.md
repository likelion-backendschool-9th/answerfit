# 임시 관리자 로그인 (#69) — 운영 배포 전 삭제

개발 중 관리자 화면(`/admin/questions`, `/admin/members`)을 확인하기 위한 임시 기능이다. **누구나 관리자가 되므로 운영에 나가기 전에 반드시 지운다.**

## 시나리오

- `#69-S1` 로그인 화면(페이지·모달)의 "관리자로 로그인 (임시)"를 누르면 고정된 시연 관리자(`admin@answerfit.local`)로 로그인하고 `/admin`으로 간다. 목업 모드에서는 목업의 관리자로 로그인한다.
- `#69-S2` `POST /api/v1/auth/dev/admin`은 토큰 없이 부를 수 있고 관리자 토큰(`{ accessToken }`)을 준다. 계정이 없으면 처음 부를 때 만든다(비밀번호 없음). 닉네임 "관리자"가 쓰이고 있으면 숫자를 붙인다.
- `#69-S3` 같은 이메일로 가입한 일반 회원이 있으면 관리자로 올리지 않고 `EMAIL_ALREADY_REGISTERED`(409)다.
- `#69-S4` [직접] 개발 모드에서 버튼을 눌러 관리자 화면에 들어간다.

## 지울 때

- 백엔드: `DevAdminLoginController`, `DevAdminLoginUseCase`·`DevAdminLoginService`(auth), `DevAdminUseCase`·`DevAdminService`(user), `User.createAdmin`, `DevAdminLoginIntegrationTest`
- 프론트: `app/_components/DevAdminLogin`, `LoginCard`의 사용처, `features/auth`의 `loginAsDevAdmin`·`devAdminLoginAction`
- 코드에서 "운영 배포 전 삭제"로 찾을 수 있다.
