# aitoken 도메인

Claude·GPT 같은 LLM 제공자의 사용 모델, 크레딧·한도 소진, 사용량을 운영자에게 보여 준다.

화면: [AI 토큰 관리](../../frontend/aitoken/ai-tokens.md)

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#125](https://github.com/likelion-backendschool-9th/answerfit/issues/125) | AI 토큰 소진 시 관리자 알림 | [quota-alert.md](quota-alert.md) |
| [#126](https://github.com/likelion-backendschool-9th/answerfit/issues/126) | 관리자 AI 토큰 관리 페이지 | [token-usage.md](token-usage.md) |

## 정한 것

- 크레딧·한도 소진은 AI 서버가 제공자 응답으로 가린다(Anthropic 402 `billing_error`·"credit balance is too low", OpenAI 429 `insufficient_quota`). 분당 속도 제한(다른 429)은 소진으로 보지 않는다. (#125, 2026-12-02)
- 장애는 같은 제공자 호출이 다시 성공할 때 끝난다. 알림은 장애마다 관리자 전원에게 한 번이다. (#125, 2026-12-02)
- AI 서버 설정은 면접 진행과 같은 `answerfit.interview.ai.*`를 쓴다. (#125, 2026-12-02)
- 남은 한도는 관리자가 정한 월 예산에서 제공자 Admin API가 알려 준 이번 달 비용을 뺀 값이다. 두 제공자 모두 남은 크레딧을 알려 주는 API가 없기 때문이다. (#126, 2026-12-02)
- 사용량·비용은 제공자 Admin API(Anthropic `usage_report/messages`·`cost_report`, OpenAI `organization/usage/completions`·`organization/costs`)에서 읽는다. 관리자 키는 서버 환경 변수로만 둔다. (#126, 2026-12-02)
