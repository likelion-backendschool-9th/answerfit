# 계정당 면접 이용 한도 (#72, #124)

화면: 관리자 회원 관리(`/admin/members`), 면접 준비(`/interviews/new`). 결정은 [README](README.md#정한-것)에 있다.

처음(#72)에는 하루 한도였다. 운영 요청으로 계정당 전체 횟수로 바꿨다(#124). 하루 기준으로 정해 둔 회원별 값은 뜻이 달라 옮기지 않고 기본값으로 돌린다.

## 시나리오

- `#124-S1` 계정당 한도의 기본값은 설정 `answerfit.interview.limit`(환경 변수 `INTERVIEW_LIMIT`, 없으면 3)이다. 0~100을 벗어나면 서버가 켜지지 않는다.
- `#124-S2` 관리자는 `PUT /api/v1/admin/members/{id}/interview-limit`로 회원별 한도를 정한다. `{ "interviewLimit": 5 }`는 5회, `{ "unlimited": true }`는 무제한, `{ "interviewLimit": null }`은 기본값이다. 소수·문자열 및 0~100 밖은 `INVALID_INPUT`(400), 없는 회원은 `USER_NOT_FOUND`(404), 관리자가 아니면 403이다.
- `#124-S3` 관리자 회원 목록(`GET /api/v1/admin/members`)의 한 줄에 실제 한도(`interviewLimit`, 무제한이면 `null`)와 따로 정했는지(`customInterviewLimit`, 무제한도 true)가 있다. 화면의 "면접 한도" 칸을 누르면 숫자를 바꾸거나 무제한으로 둘 수 있다.
- `#124-S4` 회원은 `GET /api/v1/members/me/usage`로 `{ interviewLimit, used, remaining }`을 받는다. 무제한이면 `interviewLimit`과 `remaining`이 `null`이다. `remaining`은 0 밑으로 내려가지 않는다.
- `#124-S5` 면접 준비 화면은 "남은 면접 n회 (계정당 m회)"를 보이고, 남은 횟수가 0이면 관리자에게 문의하라는 안내와 함께 시작 버튼을 막는다. 무제한이면 "면접 횟수 제한 없이 볼 수 있어요."를 보인다.
- `#124-S6` 면접 생성 API(`POST /api/v1/interviews`)는 남은 횟수가 0이면 409 `INTERVIEW_LIMIT_REACHED`(BUSINESS-602)로 막는다. CS·경험·인성 모두 최종 한도 확인과 회차 저장을 같은 트랜잭션에서 처리하고 회원 행 잠금을 저장 완료까지 유지한다. AI 질문 생성 중에는 트랜잭션·잠금을 잡지 않는다. 무제한이면 막지 않는다. (#116)
- `#124-S7` [직접] 관리자 화면에서 한도를 바꾸거나 무제한으로 두고, 그 회원의 면접 준비 화면에서 남은 횟수가 바뀌는지 본다.

## 본 면접 수

- `used`는 지금까지 시작한 면접 회차 수다. 회차(`interview_sessions`)의 섹션(`interview`)에 있는 `users_id`로 센다. 섹션이 여럿이어도 회차 하나가 1회다.
- 취소했거나 지운 회차도 센다. 시작하면 음성·AI 비용이 들고, 기록을 지워 횟수를 되돌리지 못하게 하기 위해서다. 관리자 목록의 면접 수는 이와 달리 취소·삭제한 회차를 뺀다.

## 참고

- PostgreSQL에는 [SQL 초안](../../../backend/sql/interview-limit-postgresql-draft.sql)으로 `users.interview_limit`(NULL 허용, 0~100)과 `users.interview_unlimited`(기본 false)를 더하고, 하루 한도 초안의 `daily_interview_limit`을 지운다.
- 무제한을 숫자(예: -1)로 두지 않고 따로 둔 것은 "기본값", "숫자", "무제한" 세 상태를 섞지 않기 위해서다.
- 회원별 한도는 도메인 `User`가 아니라 `UserPort.changeInterviewLimit`으로만 바꾸고, `UserPort.findActiveInterviewLimit`으로 탈퇴 여부와 함께 한 번에 읽는다. 다른 회원 규칙과 얽히지 않는 운영 설정이기 때문이다.

- 한도 열은 전용 갱신 쿼리로만 수정하며 정지·해제 등 일반 회원 저장에서는 UPDATE 대상에서 제외한다. 신규 운영 DB 초기화에서도 한도 SQL을 실행한다(#130과 함께 적용).
