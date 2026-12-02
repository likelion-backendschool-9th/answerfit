# 관리자 회원 관리 (#71)

화면: 관리자 회원 관리(`/admin/members`). 결정은 [README](README.md#정한-것)에 있다.

## 시나리오

- `#71-S1` 관리자는 `GET /api/v1/admin/members`로 탈퇴하지 않은 회원 전체를 가입 순서로 받는다. 한 줄은 `id`(문자열), 닉네임, 이메일, 로그인 방식(`provider`), 가입일(`joinedOn`), 마지막 로그인일(`lastSeenOn`), 면접 수, 등록 질문 수, 지금의 정지(`suspension`, 없으면 null)다.
- `#71-S2` `GET /api/v1/admin/members/summary`는 이번 주 가입(`joinedThisWeek`), 오늘 로그인(`seenToday`), 이번 달 면접(`interviewsThisMonth`), 이번 주 정지 해제(`releasedThisWeek`)를 준다. 주는 오늘을 포함한 최근 7일이고 날짜는 모두 한국 시간이다.
- `#71-S3` `PUT /api/v1/admin/members/{id}/suspension`(`{ releaseOn, reason }`)으로 정지한다. `releaseOn`(YYYY-MM-DD)이 null이면 영구이고, 그 날 00:00(한국 시간)부터 저절로 정지가 아니다. 사유는 1~300자다.
- `#71-S4` 자기 자신은 `CANNOT_SUSPEND_SELF`(409), 이미 정지 중이면 `ALREADY_SUSPENDED`(409), 없거나 탈퇴한 회원은 `USER_NOT_FOUND`(404), 풀리는 날이 오늘이거나 지났거나 형식이 틀리면 `INVALID_INPUT`(400)이다. 다른 관리자는 정지할 수 있다.
- `#71-S5` `DELETE /api/v1/admin/members/{id}/suspension`으로 정지를 푼다. 정지 중이 아니면 `NOT_SUSPENDED`(409)다.
- `#71-S6` 정지된 회원은 로그인·가입(`/api/v1/auth/**`)을 뺀 기본 체인의 모든 API에서 `SUSPENDED`(403)와 사유·해제일 문장을 받는다. 프론트는 세션을 확인할 때 이 응답을 받으면 `/auth/suspended`에서 로그아웃시키고 로그인 화면에 그 문장을 보인다. 머리글·알림처럼 세션 오류를 비회원으로 넘기는 곳도 이 이동은 막지 않는다. `/auth/suspended`는 백엔드가 정지라고 답할 때만 세션을 지우고, 아니면 홈으로 보낸다.
- `#71-S7` 이메일·소셜·임시 관리자 로그인에 성공하면 마지막 로그인 시각을 남긴다. 정지된 회원의 로그인 시도는 거절되므로 남기지 않는다.
- `#71-S8` [직접] 임시 관리자로 `/admin/members`에서 회원을 정지·해제하고, 정지된 회원의 브라우저가 로그인 화면으로 돌아가 사유를 보는지 확인한다.

## 정지 안내 문장

- 기간: `이용이 정지된 계정이에요. 2026년 12월 8일 00:00에 풀려요. 사유: 광고 반복 등록`
- 영구: `이용이 정지된 계정이에요. 기간은 영구예요. 사유: 욕설`

로그인 거절과 로그인 뒤 API 거절이 같은 문장(`SuspendedMembers.message`)을 쓴다. 로그인 뒤 API는 토큰 확인(`ActiveMemberJwtAuthenticationConverter`)이 읽은 회원을 인증 details로 넘겨 받아, 요청마다 회원을 한 번만 읽는다.

## 값을 정하는 방법

| 값 | 기준 |
| --- | --- |
| `provider` | 비밀번호가 있으면 `local`, 없으면 가장 먼저 연결한 소셜 제공자. 둘 다 없으면(임시 관리자) `local` |
| `lastSeenOn` | `users.last_login_at`의 날짜. 로그인 기록이 없으면 가입일 |
| `questions` | 지우지 않은 질문 중 그 회원이 등록한 수(`questions.author_id`) |
| `interviews`, `interviewsThisMonth` | 회원이 본 면접 회차 수. 회차(`interview_sessions`)의 섹션(`interview`)에 있는 `users_id`로 센다. 섹션이 여럿이어도 회차 하나가 1회이고, 취소(`CANCELLED`)했거나 지운 회차는 빠진다. 이번 달은 한국 시간 1일 00:00부터 시작한 회차다 (고침 #71: 처음에 회원 연결이 없다고 잘못 보고 0으로 두었음) |
| `releasedThisWeek` | 최근 7일 안에 마지막 해제가 있었던 회원 수(`suspension_released_at`). 한 회원을 여러 번 풀어도 1이다 |

## 범위 밖

- 하루 이용 한도와 남은 면접 횟수(별도 이슈)
- 서버 쪽 목록 페이지·검색. 지금은 전체를 주고 화면이 나눈다
- 문제은행·관리자 체인의 정지 응답. 그 체인은 원래 자체 규칙으로 정지 회원에게 403을 준다(오류 코드는 그 도메인 것)

## 참고

- PostgreSQL에는 [SQL 초안](../../../backend/sql/admin-members-postgresql-draft.sql)으로 `users`에 열 세 개(`suspended_until`, `suspension_released_at`, `last_login_at`)를 더한다. 모두 NULL 허용이다.
- 정지 기간이 지나도 `users.status`는 `SUSPENDED`로 남는다. 읽을 때 오늘 날짜와 비교해 정지가 아닌 것으로 본다(`User.isSuspendedOn`). 따로 풀어 주는 예약 작업이 없어도 된다.
