# 하루 면접 이용 한도 (#72)

화면: 관리자 회원 관리(`/admin/members`), 면접 준비(`/interviews/new`). 결정은 [README](README.md#정한-것)에 있다.

## 시나리오

- `#72-S1` 하루 한도의 기본값은 설정 `answerfit.interview.daily-limit`(환경 변수 `INTERVIEW_DAILY_LIMIT`, 없으면 3)이다. 0~20을 벗어나면 서버가 켜지지 않는다.
- `#72-S2` 관리자는 `PUT /api/v1/admin/members/{id}/daily-limit`(`{ dailyLimit }`)로 회원별 한도를 0~20회로 정한다. `null`이면 기본값으로 돌아간다. 범위 밖은 `INVALID_INPUT`(400), 없는 회원은 `USER_NOT_FOUND`(404)다.
- `#72-S3` 관리자 회원 목록(`GET /api/v1/admin/members`)의 한 줄에 실제 한도(`dailyLimit`)와 따로 정했는지(`customDailyLimit`)가 있다. 화면의 "하루 한도" 칸을 누르면 바꿀 수 있다.
- `#72-S4` 회원은 `GET /api/v1/members/me/usage`로 `{ dailyLimit, usedToday, remainingToday }`를 받는다. 날짜는 한국 시간 00:00에 바뀌고, `remainingToday`는 0 밑으로 내려가지 않는다.
- `#72-S5` 면접 준비 화면은 "오늘 남은 면접 n회 (하루 m회)"를 보이고, 남은 횟수가 0이면 안내와 함께 시작 버튼을 막는다.
- `#72-S6` [직접] 관리자 화면에서 한도를 바꾸고, 그 회원의 면접 준비 화면에서 남은 횟수가 바뀌는지 본다.

## 오늘 본 면접 수

- `usedToday`는 한국 시간 오늘 00:00 이후 시작한 면접 회차 수다. 회차(`interview_sessions`)의 섹션(`interview`)에 있는 `users_id`로 센다. 섹션이 여럿이어도 회차 하나가 1회다.
- 취소했거나 지운 회차도 센다. 시작하면 음성·AI 비용이 들고, 기록을 지워 횟수를 되돌리지 못하게 하기 위해서다. 관리자 목록의 면접 수는 이와 달리 취소·삭제한 회차를 뺀다. (고침 #72: 처음에 회원 연결이 없다고 잘못 보고 0으로 두었음)

## 아직 안 되는 것

- **한도를 넘긴 면접 시작을 백엔드가 막지 않는다. 운영 배포 전에 막아야 한다.** 지금은 화면의 시작 버튼만 막아서, 면접 생성 API(`POST /api/v1/interviews`, #88)를 직접 부르면 한도를 넘겨 음성·AI 비용이 든다. 면접 생성 API가 develop에 들어오면, 그쪽이 `user`의 in 포트 `UsageUseCase.getUsage`로 남은 횟수를 확인해 0이면 막는다.

## 참고

- PostgreSQL에는 [SQL 초안](../../../backend/sql/daily-limit-postgresql-draft.sql)으로 `users.daily_interview_limit`(NULL 허용, 0~20)을 더한다.
- 회원별 한도는 도메인 `User`가 아니라 `UserPort.changeDailyInterviewLimit`으로만 바꾸고, `UserPort.findActiveDailyLimit`으로 탈퇴 여부와 함께 한 번에 읽는다. 다른 회원 규칙과 얽히지 않는 운영 설정이기 때문이다.
