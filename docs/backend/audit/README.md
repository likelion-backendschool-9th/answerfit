# audit 도메인

관리자가 회원·질문·공지·AI 설정을 바꾼 기록(관리자 이력)을 남기고 보여 준다.

화면: [관리자 화면 계획 4단계](../../frontend/admin.md#4-관리자-이력)

## 정한 것

- 조치를 하는 서비스가 같은 트랜잭션 안에서 `RecordAdminAction.record`를 부른다. `@Transactional(propagation = MANDATORY)`라 트랜잭션 밖에서 부르면 예외가 난다. 조치가 실패해 롤백되면 기록도 남지 않는다. (2026-12-05)
- 남기는 조치(`AdminAction`): 관리자 지정·해제, 회원 정지·정지 해제·면접 한도 변경, 질문 등록·수정·삭제·복구·평가 단위 변경·승인·반려·모범 답안 재생성, 신고 질문 숨김·삭제·기각, AI 모델 변경·예산 변경, 공지 등록·수정·삭제. 화면의 이름은 프론트(`AUDIT_ACTION_LABEL`)가 정한다. (2026-12-05)
- 회원 개인정보가 담긴 목록을 본 것도 남긴다: 회원 목록(`MEMBER_LIST_VIEW`), 관리자 목록(`ADMIN_LIST_VIEW`), 문제은행 목록(`QUESTION_LIST_VIEW`), 신고 목록(`REPORT_LIST_VIEW`). 통계·오류 로그·이력 화면은 개인정보가 거의 없어 남기지 않는다. (#175, 2026-12-05)
  - `AdminReadAuditInterceptor`가 `/api/v1/admin/**`의 위 네 주소 GET을 컨트롤러 전에 `RecordAdminRead.recordRead`로 남긴다. 읽기 서비스의 읽기 전용 트랜잭션 밖이라 자체 트랜잭션으로 쓴다. 요약(`detail`)은 요청의 쿼리 문자열(검색어, 쪽)이다.
  - 남기지 못하면 예외가 나서 목록을 주지 않는다. 기록 없이 개인정보를 보는 일이 없게 하려는 것이다.
  - 컨트롤러 전에 남기므로, 잘못된 조건으로 400을 받은 요청도 "열람 시도"로 남는다.
  - 같은 관리자가 같은 목록을 같은 검색 조건으로 10분 안에 다시 보면(쪽 넘기기, 새로고침) 남기지 않는다. 검색 조건(`page`·`pageSize`를 뺀 주소 조건)이 바뀌면 10분 안에도 다시 남긴다. 열람 기록에서 중요한 것이 무엇을 찾아봤는지이기 때문이다. 서버 메모리로 세서, 서버가 여러 대면 서버마다 한 번씩 남을 수 있다.
- 대상 이름(`target`)은 조치할 때의 닉네임, 질문 내용, 공지 제목, AI 제공자 이름이다. 나중에 대상이 바뀌거나 지워져도 그때의 이름이 남는다. 사유(`reason`)와 요약(`detail`)은 300자까지 자른다. (2026-12-05)
  - 요약 예: 정지는 "영구" 또는 "2026-12-08 해제", 면접 한도는 "무제한"·"기본값"·"5회", 예산은 "$50.00"·"예산 없음", 신고 조치는 "신고 3건", 평가 단위 변경은 단위 id.
- 문제은행(`question/admin`)은 다른 도메인을 직접 부르지 않으려고 자체 포트 `AdminAuditTrail`을 두고, 어댑터가 `RecordAdminAction`으로 옮긴다. (2026-12-05)
- AI 설정 변경(`AiTokenService`)과 회원 정지 해제·면접 한도 변경은 기록을 위해 관리자 id를 받도록 바꿨다. API 모양은 그대로다. (2026-12-05)
- 보관은 1년이다. 분쟁·문의에 답하기에 충분하고, 관리자 닉네임·사유 같은 개인정보를 오래 두지 않으려는 것이다. 매일 04:30(한국 시간) `AdminAuditPurgeWorker`가 1년(365일)이 지난 것을 지운다. `answerfit.retention.purge-enabled=false`면 돌지 않는다. (#175, 2026-12-05)
- 조회는 `GET /api/v1/admin/audit-logs?actorId&action&from&to&page&pageSize`다. 날짜는 서울 기준 `yyyy-MM-dd`이고 `to`는 그날을 포함한다. 최근 것부터 기본 50건, 쪽마다 최대 100건이다. `id`·`actorId`는 문자열이다. 알 수 없는 조치, 잘못된 날짜, `from`이 `to`보다 늦으면 400이다. (2026-12-05)

## 데이터 구조

`admin_audit_logs`: `occurred_at`, `actor_id`, `action`, `target_id`, `target`, `reason`, `detail`. 인덱스는 `occurred_at`. 조회할 때 `users`를 붙여 관리자 닉네임을 보인다. 운영 DB는 [admin-audit-logs-postgresql.sql](../../../backend/sql/admin-audit-logs-postgresql.sql)로 만든다.
