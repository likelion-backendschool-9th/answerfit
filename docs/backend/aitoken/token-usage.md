# 관리자 AI 토큰 관리 (#126)

관련: [이슈 #126](https://github.com/likelion-backendschool-9th/answerfit/issues/126), [도메인](README.md), [화면](../../frontend/aitoken/ai-tokens.md), [소진 알림](quota-alert.md)

## 시나리오

- `#126-S1` 관리자는 `GET /api/v1/admin/ai-tokens?range=week|month|quarter`(최근 7·30·90일, 기본 week)로 제공자 두 개(Claude, GPT)의 모델, 한도 소진, API 키, 사용 중 여부, 관리자 키 연결, 월 예산, 이번 달 비용, 남은 한도(`providers`)와 기간 사용량(`usage`)을 받는다. 다른 range는 `INVALID_INPUT`(400), 관리자가 아니면 403이다.
- `#126-S2` `models`는 AI 서버 `/llm-status`가 알려 주는, 그 제공자를 고르면 쓰는 모델이다. `keyConfigured`는 AI 서버에 그 제공자의 API 키(`OPENAI_API_KEY`·`ANTHROPIC_API_KEY`)가 있는지, `active`는 지금 전체 기능에 쓰는 제공자인지다. AI 서버에 닿지 못하면 모델은 빈 목록, 두 값은 `false`이고 나머지는 그대로 보인다.
- `#126-S8` 관리자는 `PUT /api/v1/admin/ai-tokens/active-provider`(`{ "provider": "openai" }`)로 전체 기능에 쓸 제공자를 고른다. API 키가 없는 제공자나 없는 제공자는 400, AI 서버에 닿지 못해 키를 확인하지 못하면 `AI_STATUS_UNAVAILABLE`(502)이다. 선택은 `ai_active_provider`에 저장하고, Spring이 `/llm-status`를 부를 때마다 `activeProvider`와 DB의 `providerVersion`으로 보내 AI 서버를 다시 켜도 다음 확인(1분 안)에 돌아온다. AI 서버는 적용한 버전 이하의 변경 요청을 무시해 이전 폴링이 새 선택을 덮지 못한다. 고른 적이 없으면 AI 서버의 `LLM_PROVIDER`(기본 anthropic, 키가 없으면 키가 있는 쪽)를 쓴다.
- `#126-S3` 남은 한도 = 월 예산 − 이번 달(UTC 1일 00:00부터) 비용. 예산이나 비용이 없으면 `null`, 예산을 넘으면 음수다.
- `#126-S4` 한 번에 한 제공자만 쓰므로 같은 시간대가 아니라 요청 1건당 값으로 비교한다. 요청 수와 토큰은 AI 서버가 센 값이다. AI 서버는 제공자·작업별로 요청 수(`requests`), 첫 시도가 실패해 다시 부른 요청 수(`retried`), 끝내 실패한 요청 수(`failed`), 응답을 받은 모든 시도의 입력·출력 토큰을 모아 `/llm-status` 응답의 `usage`로 누적값을 제공하며 조회해도 비우지 않는다. `usageSource`는 AI 서버 시작마다 바뀌는 인스턴스 ID다. Spring은 `ai_usage_checkpoints`에 저장한 누적값과의 차이만 `ai_usage_hourly`에 더하고 두 기록을 같은 트랜잭션으로 저장한다. 같은 값의 재전송·역순 도착은 중복 반영하지 않는다. 저장이 실패해도 소진 상태는 전달하며 다음 조회의 누적값으로 다시 기록한다.
  - `usage.providers`: 제공자별 기간 합계와 `costUsd`(제공자 Admin API의 기간 비용, 관리자 키가 없거나 읽지 못하면 `null`). 화면은 건당 비용 = `costUsd` ÷ `requests`를 근사치로 보인다(다른 앱 사용량과 집계 지연이 섞인다).
  - `usage.tasks`: 작업별·제공자별 요청 수와 토큰. 요청이 많은 작업이 먼저다.
  - `usage.days`: 오늘까지 기간 일수만큼의 한국 날짜별 제공자 요청 수.
- `#126-S5` 관리자는 `PUT /api/v1/admin/ai-tokens/{provider}/budget`(`{ "monthlyBudgetUsd": 100 }`)로 월 예산을 정한다. `null`이면 지운다. 0.01~1,000,000달러, 소수 둘째 자리까지다. 없는 제공자나 범위 밖은 400이다.
- `#126-S6` 관리자 키가 없으면 그 제공자를 부르지 않고 `connected: false`로 둔다. 제공자 호출이 실패하면 `usageUnavailable: true`로 두고 다른 제공자는 그대로 보인다.
- `#126-S7` [직접] 관리자 키를 넣고 화면의 이번 달 비용이 제공자 콘솔과 맞는지 본다.

## 범위 밖

- 실제 남은 크레딧 잔액(제공자 API 없음), 예산 초과 시 자동 차단
- 다른 앱이 같은 조직에서 쓴 사용량 빼기. Admin API는 조직 전체를 센다

## 가정

- 제공자는 일별 비용을 UTC 날짜로 묶는다. 그래서 이번 달 비용과 기간 비용은 UTC 날짜 기준이고, 요청 수는 시간 단위로 저장해 한국 날짜로 묶는다. 둘의 경계가 9시간 어긋나 건당 비용은 근사치다.
- 요청 통계는 한국 날짜 기준 오늘을 포함한 7·30·90일의 00:00부터 같은 경계로 합산한다.
- 사용량은 AI 서버 메모리에 누적한다. 통신·DB 오류 중에는 다음 조회로 복구하지만, 미저장 상태에서 AI 서버가 재시작하면 마지막 DB 기록 이후 사용량은 복구하지 못한다.
- 제공자 집계는 늦게 들어온다(Anthropic 사용량 약 30분, 일별 비용은 그날이 끝난 뒤). 화면 설명에 몇 시간 늦을 수 있다고 적는다.
- 제공자 Admin API는 분당 한 번 정도로 부르라고 안내해 결과를 5분 동안 서버 메모리에 둔다.

## 적용

- `backend/sql/ai-token-budget-postgresql.sql`로 `ai_token_budgets`, `ai_active_provider`, `ai_usage_hourly`, `ai_usage_checkpoints`를 만든다. 기존 설치도 이 SQL을 재실행해 선택 `version` 열과 체크포인트 표를 추가한다.
- 서버 환경 변수 `ANTHROPIC_ADMIN_KEY`(sk-ant-admin…), `OPENAI_ADMIN_KEY`를 넣는다. Anthropic 관리자 키는 조직 계정에서만 만들 수 있다. 일반 API 키로는 읽지 못한다.

## 참고

- Anthropic: [Usage and Cost API](https://platform.claude.com/docs/en/build-with-claude/usage-cost-api). `cost_report`의 `amount`는 센트 단위 소수 문자열이다("123.45"는 1.2345달러). 문서는 이 두 보고서를 legacy로 표시하고 Usage and Cost Analytics API를 권한다(아직 beta 헤더가 필요하다).
- OpenAI: [Usage API](https://platform.openai.com/docs/api-reference/usage). 시각은 유닉스 초이고, 비용 `amount.value`는 달러다.

- 누적 사용량 계약이 바뀌므로 AI 서버와 Spring을 함께 갱신한다. 예전 Spring은 누적값을 델타로 잘못 더할 수 있어 혼합 버전 운영을 피한다.
