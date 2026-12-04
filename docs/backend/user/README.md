# user 도메인

회원(`users`), 소셜 계정(`user_social_accounts`), 로그인과 로그인 토큰을 다룬다.

화면: [로그인](../../frontend/user/login.md)

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#12](https://github.com/likelion-backendschool-9th/answerfit/issues/12) | 카카오 소셜 로그인 | [kakao-login.md](kakao-login.md) |
| [#15](https://github.com/likelion-backendschool-9th/answerfit/issues/15) | 이메일 회원가입 | [local-signup.md](local-signup.md) |
| [#46](https://github.com/likelion-backendschool-9th/answerfit/issues/46) | 구글·GitHub 소셜 로그인 | [social-login.md](social-login.md) |
| [#51](https://github.com/likelion-backendschool-9th/answerfit/issues/51) | user·auth를 헥사고날 구조로 옮기기 | 이 문서의 [구조](#구조) |
| [#55](https://github.com/likelion-backendschool-9th/answerfit/issues/55) | 회원 탈퇴 | [withdrawal.md](withdrawal.md) |
| [#61](https://github.com/likelion-backendschool-9th/answerfit/issues/61) | 프로필·비밀번호 변경 | [profile.md](profile.md) |
| [#63](https://github.com/likelion-backendschool-9th/answerfit/issues/63) | 이메일 로그인 | [local-login.md](local-login.md) |
| [#69](https://github.com/likelion-backendschool-9th/answerfit/issues/69) | 임시 관리자 로그인 (운영 배포 전 삭제) | [dev-admin-login.md](dev-admin-login.md) |
| [#71](https://github.com/likelion-backendschool-9th/answerfit/issues/71) | 관리자 회원 관리와 정지 회원 차단 | [admin-members.md](admin-members.md) |
| [#72](https://github.com/likelion-backendschool-9th/answerfit/issues/72), [#124](https://github.com/likelion-backendschool-9th/answerfit/issues/124) | 계정당 면접 이용 한도(처음에는 하루 한도) | [interview-limit.md](interview-limit.md) |
| (이슈 미정) | 관리자 계정 지정·해제 | [admin-roles.md](admin-roles.md) |

## 정한 것

- 로그인 상태는 백엔드가 발급한 JWT 액세스 토큰으로 유지한다. 서버 세션은 쓰지 않는다. 프론트 서버가 토큰을 httpOnly 쿠키에 두고 백엔드를 부를 때 `Authorization: Bearer`로 보낸다. (#12, 2026-11-26)
- 토큰은 HS256으로 서명하고, 비밀키는 환경 변수 `JWT_SECRET`으로 받는다. 리프레시 토큰은 아직 없다. (#12, 2026-11-26)
- 소셜 로그인의 인가 코드는 프론트가 받고, 카카오와의 토큰 교환은 백엔드가 한다. 클라이언트 시크릿은 백엔드에만 둔다. (#12, 2026-11-26)
- 소셜 계정은 제공자의 회원번호(`provider_user_id`)로 찾는다. 이메일은 바뀔 수 있어 식별에 쓰지 않는다. (#12, 2026-11-26)
- 같은 이메일의 회원이 이미 있으면 소셜 계정을 자동으로 연결하지 않는다. 남의 계정에 들어가는 사고를 막기 위해서다. 연결은 계정 설정에서 로그인한 회원이 직접 한다. (#12, 2026-11-26)
- 소셜 가입은 제공자가 인증했다고 표시한 이메일만 받는다. (#12, 2026-11-26)
- 이용 정지된 회원은 로그인할 때 막는다. 이미 발급한 토큰은 만료될 때까지 쓸 수 있다. (#12, 2026-11-26)
- API 경로는 `/api/v1`로 시작한다. 나중에 형식이 크게 바뀌어도 `/api/v2`를 따로 열어 프론트와 함께 옮길 수 있게 하기 위해서다. (#12, 2026-11-26)
- `/api/v1/auth/**` 말고는 모든 API가 토큰을 요구한다. 비회원도 써야 하는 API는 `SecurityConfig`의 공개 경로에 추가한다. 새 API가 실수로 열리지 않게 하기 위해서다. (#12, 2026-11-26)
- 카카오 같은 외부 호출은 트랜잭션 밖에서 하고, 연결·응답 시간 제한을 둔다. 외부 서비스가 느려도 DB 커넥션을 잡고 기다리지 않게 하기 위해서다. (#12, 2026-11-26)
- 응답과 오류는 [API 응답 형식](../../api-response.md)을 따른다. Security 필터에서 막힌 401·403도 같은 `ApiResponse`로 답한다. (#12, 2026-11-26)
- 소셜 로그인 제공자는 `SocialUserInfoPort` 어댑터 하나로 붙인다. 로그인 API는 `POST /api/v1/auth/social/{provider}` 하나이고, 가입 규칙은 제공자와 관계없이 같다. (#46, 2026-11-30)
- 소셜 로그인 오류 코드는 제공자 공통(`SOCIAL_*`)으로 두고, 어느 제공자인지는 `detail` 문장에 넣는다. 제공자가 늘어도 코드와 프론트의 코드 표가 늘지 않게 하기 위해서다. (#46, 2026-11-30)
- `user`와 `auth`는 경험(`experience`)과 같은 헥사고날 구조다. `domain`은 스프링·JPA·Lombok 없는 순수 자바이고, 저장은 `adapter/out/persistence`의 JPA 엔티티(`UserJpaEntity` 등)가 도메인 모델과 서로 바꾼다. (#51, 2026-11-30)
- `auth`는 회원을 찾거나 만들 때 `user`의 in 포트(`SocialMemberUseCase`)를 부르고, `user`의 저장소·엔티티를 쓰지 않는다. 다른 도메인도 회원이 필요하면 `user`의 in 포트(`MemberUseCase`)를 쓴다. (#51, 2026-11-30)
- in 포트는 도메인 모델 `User` 대신 읽기 전용 `MemberView`를 돌려준다. 다른 도메인이 `suspend()` 같은 변경 메서드를 부르거나, `User`가 바뀔 때 같이 깨지지 않게 하기 위해서다. (고침 #51: 리뷰에서 `User`를 그대로 넘기는 문제 지적, 2026-11-30)
- 다른 도메인이 import해도 되는 `user` 타입은 in 포트(`port/in`의 UseCase·Command·`MemberView`)와 값 타입 `Role`·`UserStatus`·`SocialProvider`뿐이다(공유 커널). `User`·`SocialAccount`·`Nickname`과 `application/service`·`exception`·`adapter`는 `user` 안에서만 쓴다. (고침 #51: 리뷰에서 허용 범위가 문서에 없다는 지적, 2026-11-30)
- 동시 가입 충돌(유일 조건)의 재시도는 유일 조건을 가진 `user`가 맡는다. 저장 어댑터가 유일 조건 위반을 `DuplicateUserException`으로 바꾸고, `SocialMemberService`(트랜잭션 없음)가 `SocialMemberWriter`의 새 트랜잭션으로 한 번 다시 한다. `auth`는 `user`의 예외나 Spring DAO 예외를 모른다. (고침 #51: 리뷰에서 auth가 user 내부 예외를 잡는 문제 지적, 2026-11-30)
- URL 경로의 제공자 이름(`kakao` 등)을 `SocialProvider`로 바꾸는 일은 웹 어댑터(`AuthController`)가 한다. 도메인 모델은 URL 형식을 모른다. (고침 #51: 리뷰 반영, 2026-11-30)
- 탈퇴는 soft delete다. 회원 행을 남겨 다른 도메인이 `user_id`로 가리키는 기록이 깨지지 않게 하고, 이메일·닉네임은 알아볼 수 없는 값으로 바꾸고 비밀번호 해시와 프로필 사진은 지운다. 개인정보는 탈퇴하면 바로 파기하는 것이 원칙이기 때문이다. (#55, 2026-11-30)
- 탈퇴하면 소셜 연결을 지워 같은 소셜 계정·이메일로 바로 다시 가입할 수 있게 한다. 다시 가입하면 새 회원이다. (#55, 2026-11-30)
- 기본 보안 체인은 JWT 서명만 믿지 않고, 요청마다 토큰의 회원이 탈퇴하지 않았는지 `user`의 in 포트(`MemberUseCase.findActiveMember`)로 확인한다(`ActiveMemberJwtAuthenticationConverter`). 탈퇴해도 발급한 토큰은 만료(14일)까지 남기 때문이다. 문제은행·관리자 체인은 원래 같은 확인을 한다. (#55, 2026-12-01)
- 소셜 전용 회원은 비밀번호가 없고, 계정 설정에서도 비밀번호를 만들지 않는다. 프로필에 `hasPassword`를 내려 화면이 비밀번호 폼을 숨기고, 백엔드는 변경 요청을 `PASSWORD_NOT_SET`으로 거절한다. (#61, 2026-11-30)
- 프로필 사진 검사·저장은 이메일 가입과 프로필 수정이 같은 규칙(`ProfilePhotoStore`)을 쓴다. 사진을 바꾸면 예전 사진을 지운다. (#61, 2026-11-30)
- 이메일 로그인이 실패하면 이유(없는 이메일, 틀린 비밀번호, 소셜 전용 회원, 탈퇴 회원)와 관계없이 같은 `LOGIN_FAILED`(401)로 답한다. 어떤 이메일이 가입돼 있는지 알 수 없게 하기 위해서다. 정지 회원은 비밀번호가 맞을 때만 `SUSPENDED`로 알린다. (#63, 2026-12-01)
- 이메일 로그인도 소셜 로그인처럼 `auth`가 `user`의 in 포트(`LocalMemberUseCase`)로 회원을 확인하고 토큰은 `auth`가 발급한다. 정지 회원 거절은 두 로그인이 같은 규칙(`SuspendedMembers`)을 쓴다. (#63, 2026-12-01)
- 이용 정지에는 풀리는 날(`suspended_until`, null이면 영구)을 둔다. 그 날 00:00(한국 시간)부터 정지가 아니고, 별도 작업 없이 읽을 때 판단한다. 자기 자신을 뺀 누구나(다른 관리자 포함) 정지할 수 있다. (#71, 2026-12-01)
- 정지된 회원은 이미 받은 토큰으로도 기본 체인의 API를 쓸 수 없다(`SUSPENDED` 403, 사유·해제일 문장). 로그인·가입은 막지 않고, 로그인 자체가 같은 문장으로 거절된다. 프론트는 이 응답을 받으면 로그아웃시키고 로그인 화면에 문장을 보인다. (고침 #71: 정지해도 토큰 만료까지 쓸 수 있던 것을 막음, 2026-12-01)
- 관리자 회원 목록·요약은 읽기 전용 포트(`AdminMemberReadPort`)로 한 번에 읽고, 다른 도메인의 활동 수(질문·면접)는 `MemberActivityPort`로 센다. 정지·해제는 도메인 `User`의 규칙을 거친다. (#71, 2026-12-01)
- 면접 한도는 계정당 전체 횟수다. 설정의 기본값(3회)과 회원별 값(0~100회 또는 무제한, 없으면 기본값)으로 정한다. 본 면접 수는 지금까지 시작한 회차 수(취소·삭제 포함)이고, 한도 초과 막기는 면접 시작 API가 `UsageUseCase`로 한다. (#72, 2026-12-01) (고침 #124: 하루 한도에서 계정당 한도로 바꾸고 무제한 추가)

## 구조

```text
user/
├── domain/model         User, SocialAccount, Role, UserStatus, SocialProvider, Nickname
├── application
│   ├── port/in          MemberUseCase(내 정보, 다른 도메인의 회원 확인), SignupUseCase(이메일 가입·이메일·닉네임 확인),
│   │                    SocialMemberUseCase(소셜 계정으로 찾기·가입), WithdrawUseCase(탈퇴), MemberView(밖으로 넘기는 읽기 전용 회원),
│   │                    ProfileUseCase(계정 설정: 프로필 조회·수정, 비밀번호 변경), LocalMemberUseCase(이메일·비밀번호 확인),
│   │                    AdminMemberUseCase(관리자 회원 목록·요약·정지·해제·면접 한도), UsageUseCase(남은 면접 횟수)
│   ├── port/out         UserPort, SocialAccountPort, ProfileImagePort, PasswordHashPort,
│   │                    AdminMemberReadPort(관리자 목록 조회), MemberActivityPort(다른 도메인의 활동 수)
│   ├── service          MemberService, SignupService, SocialMemberService(재시도) → SocialMemberWriter(트랜잭션), WithdrawService,
│   │                    ProfileService, ProfilePhotoStore(가입·프로필 공통 사진 검사), LocalMemberService, AdminMemberService, UsageService, InterviewLimits(면접 한도 기본값)
│   └── exception        DuplicateUserException
└── adapter
    ├── in/web           MemberController, ProfileController, AdminMemberController, LocalSignupController, NicknameAvailabilityController
    └── out              persistence(UserJpaEntity…, JPA 저장소, 관리자 목록 조회), activity(질문·면접 수), security(BCrypt)

auth/
├── domain/model         SocialUserInfo
├── application
│   ├── port/in          SocialLoginUseCase, LocalLoginUseCase
│   ├── port/out         SocialUserInfoPort(제공자), AccessTokenPort(토큰 발급)
│   └── service          SocialLoginService → user의 SocialMemberUseCase(MemberView를 받음),
│                        LocalLoginService → user의 LocalMemberUseCase, SuspendedMembers(정지 회원 거절)
└── adapter
    ├── in/web           AuthController
    └── out              social(카카오·구글·GitHub), token(JWT 발급, JwtConfig)
```

## 데이터 구조

- `users`: 이메일(로그인 아이디), 비밀번호 해시(소셜 전용 회원은 NULL), 닉네임, 역할(`USER`·`ADMIN`), 상태(`ACTIVE`·`SUSPENDED`), 탈퇴 일시
- `user_social_accounts`: 회원 하나에 제공자마다 하나. `(provider, provider_user_id)`가 유일하다.

## 아직 정하지 않은 것

- [ ] 리프레시 토큰과 로그아웃할 때 토큰을 무효로 만드는 방법
- [ ] 관리자 권한 확인. 토큰에 `role` 클레임은 있지만 Spring Security 권한(`GrantedAuthority`)으로 연결하지 않았다. 관리자 API를 만들 때 `JwtAuthenticationConverter`를 설정한다.
- [ ] 탈퇴 회원의 서류·경험·질문·면접 기록을 지울지, 언제 지울지 (각 도메인)
- [ ] 계정 설정의 소셜 계정 연결·해제
- [ ] **운영 배포 전 임시 관리자 로그인(#69) 삭제.** 누구나 관리자가 된다. 그 전에 관리자 지정 화면이 있어야 하고, 첫 관리자는 운영 DB에서 SQL로 지정한다([관리자 화면 구성 2단계](../../frontend/admin.md#2-관리자-계정))
- [ ] application 계층이 `global`의 `CustomException`·`ErrorCode`(HTTP 상태 포함)에 의존한다. `global`을 정리할 때 도메인 예외와 HTTP 변환을 나눌지 같이 본다. (#51 리뷰)
