# errorlog 도메인

Spring과 AI 서버가 남긴 경고·오류 로그를 모아 관리자에게 보여 준다.

화면: [오류 로그](../../frontend/errorlog/error-logs.md)

## 정한 것

- 모으는 것은 WARN·ERROR 로그다. 화면 기본은 ERROR만이고 경고나 전체를 고를 수 있다. (2026-12-03)
- Spring 로그는 루트 로거에 붙인 Logback appender가 메모리 큐(1000건)에 모으고, 5초마다 묶어서 `error_logs` 테이블에 저장한다. 로그를 남기는 스레드에서 DB를 쓰지 않으려는 것이고, 큐가 차면 새 로그를 버린다. 이 기능 자체의 로그는 저장 실패가 다시 저장되며 돌지 않게 모으지 않는다. (2026-12-03)
- AI 서버는 DB에 연결하지 않으므로 최근 경고·오류 500건을 메모리에 두고, Spring이 1분마다 내부 API `POST /internal/v1/error-logs`로 읽어 와 같은 테이블에 저장한다. (2026-12-03)
  - 읽은 위치는 테이블의 마지막 AI 로그(`ai_boot_id`, `ai_seq`)로 정한다. AI 서버를 다시 띄우면 `bootId`가 바뀌어 남은 것을 처음부터 읽는다.
  - AI 서버가 꺼져 있던 동안이나 500건을 넘게 쌓인 동안의 로그는 놓친다.
- 보관은 14일이다. 1시간마다 지난 것을 지우고, AI 서버에서 읽어 온 것 중 이미 지난 것은 저장하지 않는다. (2026-12-03)
- 답변·서류 원문이 섞이지 않게 예외는 종류와 호출 위치만 남기고 예외 메시지는 뺀다. 메시지는 2000자, 예외는 8000자(Spring은 예외마다 호출 위치 30줄)까지 자른다. (2026-12-03)
- 라이브러리가 예외 메시지를 로그 본문에 넣는 경우도 거른다. PostgreSQL 오류의 `Detail:`·`Where:` 등은 행 값(이메일, 답변 원문)을 담아 그 앞까지만 남기고, Spring MVC의 `Resolved [예외: 메시지]`는 예외 종류만 남긴다(`ErrorLogAppender.message`). (#164 리뷰, 2026-12-03)
- 조회는 `GET /api/v1/admin/error-logs?level&source&from&to&page&pageSize`다. 날짜는 서울 기준 `yyyy-MM-dd`이고 `to`는 그날을 포함한다. 최근 것부터 쪽마다 최대 100건이다. (2026-12-03)
- ERROR가 저장되면 관리자에게 한 시간에 한 번까지 알린다. [관리자 메시지와 오류 알림](../notification/admin-message.md#오류-알림) (#175, 2026-12-05)

## 데이터 구조

`error_logs`: `occurred_at`, `source`(BACKEND·AI), `level`(WARN·ERROR), `logger`, `message`, `exception`, `ai_boot_id`·`ai_seq`(AI 로그만). 인덱스는 `occurred_at`. 운영 DB는 [error-logs-postgresql.sql](../../../backend/sql/error-logs-postgresql.sql)로 만든다.

## 아직 정하지 않은 것

- 없음.
