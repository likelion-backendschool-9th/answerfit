# AI 토큰 소진 시 관리자 알림 (#125)

관련: [이슈 #125](https://github.com/likelion-backendschool-9th/answerfit/issues/125), [도메인](README.md), [알림](../notification/README.md), [AI 서버 오류 코드](../../../ai-server/docs/api-examples/README.md)

## 시나리오

- `#125-S1` Claude나 GPT의 크레딧·사용 한도가 소진되면 AI 서버는 `LLM_QUOTA_EXCEEDED`(503)로 답하고 다시 부르지 않는다. 그 제공자의 장애를 `outageId`와 시작 시각으로 기록한다.
- `#125-S2` 장애 중 같은 제공자 호출이 다시 실패해도 `outageId`는 그대로다. 한 번이라도 성공하면 장애가 끝난다.
- `#125-S3` Spring은 1분마다 `POST /internal/v1/llm-status`로 제공자 상태를 읽는다. 새 `outageId`가 보이면 정지·탈퇴하지 않은 관리자 전원에게 인앱 알림 "Claude(GPT) 크레딧이나 사용 한도가 소진돼 AI 면접을 진행할 수 없어요."를 보낸다. 알림을 누르면 `/admin/ai-tokens`로 간다.
- `#125-S4` 같은 장애로는 다시 알리지 않는다. 장애가 끝난 뒤 다시 소진되면 새 장애로 다시 알린다.
- `#125-S5` AI 서버가 꺼져 있으면 알리지 않고 다음 주기에 다시 본다.
- `#125-S6` [직접] 크레딧이 없는 키로 면접 질문을 만들어 관리자 알림이 한 번 오는지 본다.

## 범위 밖

- 분당 토큰·요청 한도(일시적인 429), 임베딩·음성(Groq STT·Edge TTS) 오류
- 메일·슬랙 알림

## 가정

- AI 서버는 한 대다. 장애 상태를 메모리에 두어 AI 서버를 다시 켜면 이어지던 장애도 새 장애로 보고 한 번 더 알린다. Spring을 다시 켜면 알린 장애 목록이 비지만, 이벤트 키(`AI_QUOTA_EXHAUSTED:<제공자>:<outageId>`)가 같아 알림 표의 유일 조건이 중복을 막는다.
- 장애는 요청이 실패해야 알 수 있다. 면접이 없는 동안 소진되면 다음 요청 때 알린다.

## 참고

- 알림은 `answerfit.notification.enabled=true`일 때만 저장된다. 알림 주기는 `answerfit.ai-token.alert-delay-ms`(기본 60000), 끄려면 `answerfit.ai-token.alert-enabled=false`다. 알림을 꺼도 상태·모델 선택·사용량 폴링은 계속한다. 폴링 자체를 멈추는 `answerfit.ai-token.poll-enabled=false`는 AI를 쓰지 않는 테스트·점검에만 사용한다.
- Anthropic 오류 형식: [Errors](https://platform.claude.com/docs/en/api/errors)(402 `billing_error`). OpenAI는 크레딧·월 한도 소진을 429와 `insufficient_quota` 코드로 알린다.

- outbox 저장이나 커밋이 실패한 장애는 완료로 표시하지 않고 다음 폴링에서 다시 알린다.
- Anthropic 429의 `error.details.error_code=enforced_spend_limit_reached`는 일시 속도 제한과 구분해 재시도하지 않고 소진 알림 대상으로 처리한다.
