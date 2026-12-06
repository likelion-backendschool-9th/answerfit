# stats 도메인

관리자 통계. 회원·면접 표를 읽기만 하고, 활성 회원만 따로 기록한다.

화면: [관리자 화면 계획 5단계 이용 통계](../../frontend/admin.md#5-이용-통계), [6단계 질문 통계](../../frontend/admin.md#6-질문-통계)

## 정한 것

- 활성 회원은 그날(한국 날짜) 토큰으로 인증된 요청을 한 번이라도 보낸 회원이다. 로그인만 세면 리프레시 토큰으로 로그인이 이어지는 회원이 빠지기 때문이다. (2026-12-05)
  - 기본 보안 체인의 `MemberActivityFilter`가 이용 정지 확인 뒤에 `RecordMemberActivity.markActive`를 부른다. 정지된 회원과 관리자·문제은행 체인의 요청은 세지 않는다. 프론트는 화면마다 `/api/v1/members/me`를 부르므로 이 체인으로 충분하다.
  - `user_daily_activities`에 회원·날짜마다 한 줄을 남긴다. 서버는 오늘 이미 남긴 회원을 메모리에 두어 요청마다 DB에 묻지 않는다. 서버가 여러 대이거나 다시 시작해도 유일 제약이 중복을 막는다.
  - 기록이 실패해도 요청은 그대로 처리하고 경고 로그만 남긴다.
  - 이 표를 만든 날부터 쌓이므로 그 전 날짜의 활성 회원은 0이다.
  - 보관은 오늘을 포함한 90일이다. 통계 화면이 보는 가장 긴 기간과 같고, 회원별 접속 날짜를 오래 두지 않으려는 것이다. 매일 04:30(한국 시간) `DailyActivityPurgeWorker`가 그보다 앞선 날짜를 지운다. `answerfit.retention.purge-enabled=false`면 돌지 않는다. (#175, 2026-12-05)
- 조회는 `GET /api/v1/admin/usage?range=7|30|90`(기본 30)이다. 오늘을 포함한 최근 기간을 하루씩, 오래된 날부터 준다. 다른 기간은 400이다. (2026-12-05)
  - 하루: `date`, `signups`, `withdrawals`, `activeMembers`, `interviewsStarted`, `interviewsCompleted`.
  - 가입은 `users.created_at`(탈퇴한 회원 포함), 탈퇴는 `users.deleted_at`, 면접은 `interview_sessions.started_at`(회원이 지운 회차 포함)이다.
  - `interviewsCompleted`는 그날 시작한 면접 중 지금 완료(`COMPLETED`)된 수다. 완료율은 이 값을 시작 수로 나누고 프론트가 계산한다.
- 기간 안의 행을 읽어 서버에서 날짜로 묶는다. 면접이 아주 많아지면 SQL에서 묶는다. (2026-12-05)
- 질문 통계는 `GET /api/v1/admin/question-stats?kind=CS|PERSONALITY|EXPERIENCE&range=7|30|90`(기본 CS, 30)이다. 기간 안에 낸 메인 질문만 센다. 꼬리질문은 메인 질문의 점수를 복사해 두므로 세지 않는다. 많이 나온 순서로 최대 100줄이다. (2026-12-05)
  - CS·인성은 문제은행 질문(`bank_question_id`)으로 묶는다. 내용은 지금 질문 내용이고, 질문이 지워졌으면 출제 때 내용이다. `code`는 질문 관리 화면의 코드(Q-0001, U-0001)이고 질문이 지워졌으면 null이다. 문제은행 밖에서 만든 질문은 뺀다.
  - 경험 면접은 질문을 매번 새로 만들어 문제은행 id가 없다. 서류의 역량 이름은 회원마다 AI가 자유롭게 써서 묶이지 않으므로, 질문을 만들 때 AI가 고른 평가 단위(`rubric_meta`의 `rubricMeta.targetUnitIds` 첫 값, 예: `U2`, `ITO-J01`)로 묶는다. 단위가 없는 질문은 뺀다. 단위 이름은 프론트가 AI 서버 기준 데이터의 사본(`features/admin/rubric-units.ts`)으로 보인다.
  - 한 줄: `key`, `code`, `content`, `asked`(출제), `answered`(답함), `evasive`(답한 것 중 사전 검사가 `EVASIVE`·`NO_EXPERIENCE`인 것. 녹음·인식 문제 `STT_NOISE`와 주제 이탈 `OFF_TOPIC`은 질문이 어려워 못 답한 것이 아니라 세지 않는다), `scored`(평가를 마친 것), `averageScore`(평가를 마친 것의 평균, 0~100, 소수 첫째 자리).
  - 면접에는 건너뛰기 기록이 없어서, "건너뛴 비율" 대신 답하지 못한 비율(`evasive / answered`)을 보인다.

## 데이터 구조

`user_daily_activities`: `user_id`, `activity_date`(한국 날짜). (`user_id`, `activity_date`) 유일, `activity_date` 인덱스. 운영 DB는 [user-daily-activities-postgresql.sql](../../../backend/sql/user-daily-activities-postgresql.sql)로 만든다.
