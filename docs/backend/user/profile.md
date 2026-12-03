# 프로필·비밀번호 변경 (#61)

화면: [마이페이지](../../frontend/my.md#계정-설정-61) 계정 설정(`/my/settings`). 결정은 [README](README.md#정한-것)에 있다.

## 시나리오

- `#61-S1` 로그인한 회원은 `GET /api/v1/members/me/profile`로 닉네임, 이메일, 비밀번호가 있는지(`hasPassword`), 카카오·구글·GitHub 연결 상태(`links`)를 받는다.
- `#61-S2` `PUT /api/v1/members/me/profile`(multipart)로 닉네임과 프로필 사진을 바꾼다. 사진은 가입과 같은 규칙(JPG·PNG, 5MB, 4096픽셀 이하)이다. `useDefaultPhoto=true`면 기본 사진으로 되돌린다. 사진이 바뀌면 예전 사진은 지운다.
- `#61-S3` 다른 회원이 쓰는 닉네임이면 `DUPLICATE_NICKNAME`(409)이다. 자기 닉네임을 그대로 보내는 것은 된다.
- `#61-S4` `PUT /api/v1/members/me/password`(`{ current, next }`)는 현재 비밀번호가 맞을 때만 바꾼다. 틀리면 `PASSWORD_MISMATCH`(400), 새 비밀번호가 규칙에 맞지 않거나 지금과 같으면 `INVALID_INPUT`(400)이다.
- `#61-S5` 소셜 전용 회원(`hasPassword=false`)에게는 비밀번호 변경 폼을 보이지 않는다. 백엔드도 `PASSWORD_NOT_SET`(409)으로 거절한다.
- `#61-S6` [직접] 개발 모드 계정 설정 화면에서 닉네임·사진·비밀번호를 바꾸고, 소셜 전용 회원은 비밀번호 폼 대신 안내를 본다.

## 응답 형식

```json
{
  "nickname": "지우",
  "email": "jiwoo@kakao.com",
  "hasPassword": false,
  "photoVersion": null,
  "links": [
    { "provider": "google", "label": "구글", "account": null },
    { "provider": "github", "label": "GitHub", "account": null },
    { "provider": "kakao", "label": "카카오", "account": "jiwoo@kakao.com" }
  ]
}
```

`links`는 로그인 화면의 소셜 버튼과 같은 순서(구글, GitHub, 카카오)다. `account`는 연결한 제공자 계정의 이메일이고, 연결하지 않았으면 `null`이다.

## 범위 밖

- 소셜 계정 연결·해제는 [마이페이지 #66](../mypage/README.md)의 OAuth 검증 흐름을 사용한다. 단순 버튼 요청으로 계정 식별자를 신뢰하지 않는다.
- 소셜 전용 회원이 비밀번호를 새로 만드는 것.

## 참고

- BCrypt는 비밀번호의 앞 72바이트만 쓰고, Spring Security의 `BCryptPasswordEncoder.matches`는 그 뒤를 잘라 비교한다. 막지 않으면 현재 비밀번호 뒤에 아무 글자나 붙여도 맞다고 답한다(2026-12-01 테스트로 확인). 그래서 `BcryptPasswordHashAdapter`가 UTF-8 72바이트를 넘는 입력은 비교하지 않고 틀린 것으로 본다. 비밀번호 변경에서는 `PASSWORD_MISMATCH`다. (고침 #61: #63 리뷰의 경계 테스트에서 발견)

- 프로필·비밀번호 변경은 회원 행을 잠근 뒤 최신 값을 읽는다. 동시에 사진·닉네임과 비밀번호를 바꿀 때 이전 해시를 덮어쓰지 않기 위해서다. (#66)

## 저장된 프로필 사진 (#127)

- 프로필 응답의 `photoVersion`은 저장 키의 SHA-256 해시이며 기본 사진이면 `null`이다.
- `GET /api/v1/members/me/profile/photo`는 JWT 회원 자신의 JPG·PNG를 반환한다. 사진이 없거나 원본이 사라졌으면 204이며 임의 회원 ID·파일 키를 받지 않는다.
- 인증·활성 회원 검사와 `X-Content-Type-Options: nosniff`를 적용한다. 현재 버전과 일치하는 `v`가 있는 사진 응답만 `private, max-age=300, immutable`로 브라우저에 5분 캐시한다. 버전 없음·불일치·사진 없음·오류는 캐시하지 않는다.
- 화면은 인증 프록시 `/api/members/me/profile/photo?v=버전`을 사용한다. 교체 시 버전이 바뀌고 기본 사진 설정 시 비워진다. 이미지 조회 실패 시 기본 로고를 표시한다.
- #127-S1~S5: 조회·교체·초기화, 타 회원 접근 방지, 미인증·정지·탈퇴 차단, 원본 유실을 자동 검증한다. #127-S6: 기존 업로드 규칙과 목업을 유지한다. [직접] 브라우저에서 사진을 저장한 뒤 새로고침·재로그인해 설정과 사이드바 사진이 유지되는지 확인한다.
