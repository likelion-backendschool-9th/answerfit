# 관리자 AI 토큰 관리 (#126)

관련: [이슈 #126](https://github.com/likelion-backendschool-9th/answerfit/issues/126), [도메인](README.md), [화면](../../frontend/aitoken/ai-tokens.md), [소진 알림](quota-alert.md)

## 시나리오

- `#126-S1` 관리자는 `GET /api/v1/admin/ai-tokens?range=day|week|month`(기본 day)로 제공자 카드 두 개(Claude, GPT)를 받는다. 카드마다 사용 중인 모델, 한도 소진 여부, 관리자 키 연결 여부, 월 예산, 이번 달 비용, 남은 한도, 사용량 구간이 있다. 다른 range는 `INVALID_INPUT`(400), 관리자가 아니면 403이다.
- `#126-S2` 사용 중인 모델은 AI 서버 `/llm-status`의 작업별 배치 모델이다. AI 서버에 닿지 못하면 빈 목록이고 나머지는 그대로 보인다.
- `#126-S3` 남은 한도 = 월 예산 − 이번 달(UTC 1일 00:00부터) 비용. 예산이나 비용이 없으면 `null`, 예산을 넘으면 음수다.
- `#126-S4` 사용량 구간: day는 최근 24시간(1시간), week는 최근 7일(1일), month는 최근 30일을 3일씩 묶은 10개다. 값은 입력·출력 토큰이고, 제공자가 비워 둔 구간은 0이다.
- `#126-S5` 관리자는 `PUT /api/v1/admin/ai-tokens/{provider}/budget`(`{ "monthlyBudgetUsd": 100 }`)로 월 예산을 정한다. `null`이면 지운다. 0.01~1,000,000달러, 소수 둘째 자리까지다. 없는 제공자나 범위 밖은 400이다.
- `#126-S6` 관리자 키가 없으면 그 제공자를 부르지 않고 `connected: false`로 둔다. 제공자 호출이 실패하면 `usageUnavailable: true`로 두고 다른 제공자는 그대로 보인다.
- `#126-S7` [직접] 관리자 키를 넣고 화면의 사용량·비용이 제공자 콘솔과 맞는지 본다.

## 범위 밖

- 실제 남은 크레딧 잔액(제공자 API 없음), 예산 초과 시 자동 차단
- 다른 앱이 같은 조직에서 쓴 사용량 빼기. Admin API는 조직 전체를 센다

## 가정

- 제공자는 일별 비용을 UTC 날짜로 묶는다. 그래서 이번 달과 일별 구간은 UTC 기준이고, 시간별 구간만 한국 시각으로 이름 붙인다.
- 제공자 집계는 늦게 들어온다(Anthropic 사용량 약 30분, 일별 비용은 그날이 끝난 뒤). 화면 설명에 몇 시간 늦을 수 있다고 적는다.
- 제공자 Admin API는 분당 한 번 정도로 부르라고 안내해 결과를 5분 동안 서버 메모리에 둔다.

## 적용

- `backend/sql/ai-token-budget-postgresql.sql`로 `ai_token_budgets`를 만든다.
- 서버 환경 변수 `ANTHROPIC_ADMIN_KEY`(sk-ant-admin…), `OPENAI_ADMIN_KEY`를 넣는다. Anthropic 관리자 키는 조직 계정에서만 만들 수 있다. 일반 API 키로는 읽지 못한다.

## 참고

- Anthropic: [Usage and Cost API](https://platform.claude.com/docs/en/build-with-claude/usage-cost-api). `cost_report`의 `amount`는 센트 단위 소수 문자열이다("123.45"는 1.2345달러). 문서는 이 두 보고서를 legacy로 표시하고 Usage and Cost Analytics API를 권한다(아직 beta 헤더가 필요하다).
- OpenAI: [Usage API](https://platform.openai.com/docs/api-reference/usage). 시각은 유닉스 초이고, 비용 `amount.value`는 달러다.
