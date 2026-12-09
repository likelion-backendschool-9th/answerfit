# 관리자 문제은행 DB와 생성 작업 연결

관리자 질문·신고의 HTTP 계약은 [공통 계약](admin-question-contracts.md)을 따른다. [헥사고날 전환 청사진](admin-hexagonal.md)의 관리자 API는 질문을 읽고 변경하는 출력 포트와 답안 생성 작업을 기록하는 출력 포트를 사용한다. 질문 수정·심사에서 사용자의 수정·삭제와 같은 질문 행을 먼저 잠근 뒤 편집 버전을 비교한다. 신고 조치도 질문 행을 먼저 잠그므로 사용자 신고와 조치의 순서가 일관된다.

## PostgreSQL 스키마 적용 순서

[질문 버전 SQL](../../../backend/sql/question-revisions-postgresql-draft.sql), [관리자 심사·생성 작업 SQL](../../../backend/sql/admin-question-generation-postgresql-draft.sql) 순으로 기존 운영 스키마의 복제본에서 적용한다. 두 파일은 운영용 migration 도구에서 실행할 스크립트의 초안이다.

1. DB 담당자와 대상 DB 버전, 테이블 제약과 migration 도구를 확인한다. 기존 데이터 복제본에서 두 SQL을 하나의 트랜잭션으로 적용한다. 기존 질문의 버전 초기값, 600단위 조치 사유, 작업 중복 제약과 기존 데이터 보존을 확인한다.
2. 배포 중에는 버전을 갱신하지 않는 구버전 인스턴스의 질문 쓰기를 중단한다. 스키마를 먼저 적용하고 새 버전을 배포한 뒤 질문 쓰기를 연다. 운영 DB 스키마에서 Hibernate 자동 DDL 대신 팀의 migration 절차를 사용한다.
3. 생성 작업 기록 없이 답안 상태가 PENDING인 기존 행이 있는지 확인한다. 기존 작업을 연결할 수 없는 경우 AI 담당자와 재생성 가능한 상태로 복구할 대상을 정한다.
4. 이전 앱으로 되돌릴 때 확장한 컬럼과 작업 기록은 보존한다. 관리자 변경 및 생성 작업 처리를 중지하고, 구버전 쓰기 이후에는 이전 버전을 신뢰하지 않도록 운영 절차에서 확인한다.

## AI 어댑터 계약

`ANSWERFIT_QUESTION_AI_ENABLED=true`에서 `ANSWERFIT_QUESTION_AI_URL`로 등록한 단일 HTTP(S) 경로를 사용한다. AI 서버의 경로는 `/internal/v1/question-answers`다. `ANSWERFIT_QUESTION_AI_TOKEN`에는 AI 서버의 `INTERNAL_TOKEN`과 같은 값을 넣고, 설정되면 `X-Internal-Token` 헤더로 보낸다. 주소는 서버 설정으로 주며 관리자 요청 본문에서는 받지 않는다.

- POST 요청 필드는 `generationId`, `questionId`, `inputRevision`, `major`, `categoryId`, `content`, `hint`다. 서버 간 ID와 버전은 JSON 정수다. `categoryId`와 `hint`는 null일 수 있다. `Idempotency-Key` 헤더와 `generationId`는 재시도에도 같다.
- 정상 응답은 `{"answer":"답안","keywords":["키워드"]}`다. 답안의 첫 문단은 화면의 요약이고 빈 줄 뒤가 본문이다. 화면이 Markdown을 그리므로(#35) 본문에 굵게·목록·코드·표를 쓸 수 있고, 제목·링크·이미지·HTML은 쓰지 않는다. CS는 모범답안을, 인성은 답변 방향을 만든다. 생성된 답안은 확인 절차 없이 공개한다. 결과의 답안과 키워드는 관리자 입력 상한에 맞춰 검사한다. 유효하지 않은 출력은 반영하지 않는다.
- 연결 대기 5초, 요청 읽기 30초를 기준으로 한다. 408, 429, 5xx 및 I/O 실패는 최대 세 번 시도한다. 작업 임대는 120초이며 중단된 실행은 임대가 끝난 뒤 회수한다. 마지막 실패는 기존 답안·키워드를 보존하고 FAILED로 기록한다.
- 승인 또는 재생성에서 질문 변경과 작업 삽입이 같은 트랜잭션에 있다. 작업이 없으면 성공 응답도 없다. 외부 호출은 잠금 밖에서 실행하고, 결과 반영 전에 질문과 작업을 다시 잠가 입력 버전·현재 상태·임대를 비교한다. 수동 답안·키워드를 선택하거나 질문을 삭제하면 이전 작업 결과가 반영되지 않는다.
- AI가 설정되지 않은 상태에서 승인·재생성은 기존 503 계약을 반환한다. 제공자 배포 전 URL·인증·멱등 처리·정상/실패 응답을 담당자와 확인한다. 운영의 AI 트래픽과 migration 실행 여부는 배포 시 별도로 확인한다.

## 생성 기능 중지와 재개

- 계획된 중지라면 승인·재생성 요청을 일시 중단한다. 생성 워커는 `question_answer_jobs`의 READY·RUNNING 작업을 모두 처리할 때까지 유지한 뒤 끈다.
- 큐에 작업이 남은 채 `ANSWERFIT_QUESTION_AI_ENABLED=false`로 배포하면 질문은 PENDING에 머물고 재생성은 409를 반환한다. 제공자를 복구한 뒤 동일 DB를 쓰는 인스턴스에서 워커를 다시 켜면 READY 작업은 예정 시각에, RUNNING 작업은 임대 만료 뒤 재개된다.
- 제공자를 다시 켤 수 없으면 DB 담당자와 작업 종료를 조정한다. 모든 워커를 중지한 뒤 질문과 작업을 같은 트랜잭션에서 잠근다. 미삭제이며 PENDING인 질문의 현재 `input_revision`과 작업 버전이 같을 때만 질문을 FAILED로 전환하고 `revision`과 `updated_at`을 갱신한다. 해당 작업은 FAILED, 삭제됐거나 이전 버전인 작업은 STALE로 종료하고 임대를 해제한다. 기존 답안·키워드와 `input_revision`은 보존한다.
