# AI 서버 API 예시

Spring에서 AI 서버를 부를 때 쓰는 요청·응답 예시다. JSON 파일은 외부 AI만 가짜로 바꾸고 실제 서버 코드를 돌린 결과이며, 테스트(`tests/contract`)가 서버 응답과 같은지 확인한다. `<모델 ID>`와 `promptHash`, 토큰 수, 지연 시간은 예시 값이다.

## 공통 규칙

- 모든 요청은 `POST /internal/v1/...`이고 `X-Internal-Token` 헤더가 필요하다. `GET /internal/v1/health`만 예외다.
- 필드 이름은 camelCase다. 모르는 필드는 무시한다.
- `/question-answers`는 `requestId` 대신 `generationId`를 받고 응답에는 `answer`와 `keywords`만 있다. 같은 `generationId`로 다시 불러도 저장된 결과가 없어 새로 만든다. `PERSONALITY`는 정답 대신 답변 방향을 안내한다. `answer`의 첫 문단은 화면의 요약이고 빈 줄 뒤가 본문이다.
- 그 밖의 API에서 `requestId`는 Spring이 만든 UUID다. 응답에 그대로 돌려준다. TTS만 `X-Request-Id` 헤더로 돌려준다.
- AI 서버는 아무것도 저장하지 않는다. 앞 단계의 결과는 Spring이 저장했다가 다음 요청에 다시 넣는다.
- 지금은 `companyType`이 `PRIVATE`일 때만 동작한다. `PUBLIC`은 422 `TRACK_NOT_SUPPORTED`다.
- 회피 같은 사전 검사에 걸리면 LLM을 부르지 않고 `llm`이 `null`이다.

## API와 읽기 타임아웃

타임아웃은 AI 서버의 제한보다 조금 길게 잡은 권장값이다. 더 짧으면 AI 서버의 504 응답을 받지 못한다.

| 경로 | 예시 | 권장 타임아웃 |
| --- | --- | --- |
| `/document-analysis` | [ok](document-analysis/ok.json) | 100초 |
| `/competency-extractions` | [ok](competency-extractions/ok.json) | 125초(비동기 호출) |
| `/transcriptions` | [ok](transcriptions/ok.json) | 12초 |
| `/transcriptions/upload` | [녹음 파일 본문](transcriptions/upload.json) | 30초(파일 전송 포함) |
| `/speech-syntheses` | [ok](speech-syntheses/ok.json) | AI 서버의 `TTS_TIMEOUT_S` + 2초 |
| `/embeddings` | [ok](embeddings/ok.json) | AI 서버의 `EMBEDDING_TIMEOUT_S` + 2초 |
| `/error-logs` | [ok](error-logs/ok.json) | 5초 |
| `/llm-status` | [ok](llm-status/ok.json) | 5초 |
| `/experience/question-sets` | [ok](experience-question-sets/ok.json) | 65초 |
| `/experience/turn-checks` | [꼬리질문](experience-turn-checks/follow-up.json), [다음 질문](experience-turn-checks/next-main.json), [회피](experience-turn-checks/evasive.json), [STT 재요청](experience-turn-checks/retry-stt.json) | 10초 |
| `/experience/thread-evaluations` | [정상](experience-thread-evaluations/ok.json), [회피 0점](experience-thread-evaluations/evasive.json), [평가 불가](experience-thread-evaluations/not-assessable.json) | 95초 |
| `/experience/experience-fits` | [정상](experience-fits/ok.json) | 95초 |
| `/cs/turn-evaluations` | [메인 답변](cs-turn-evaluations/supplement.json), [꼬리 답변](cs-turn-evaluations/follow-up-answer.json), [회피](cs-turn-evaluations/evasive.json) | 10초 |
| `/cs/thread-feedbacks` | [정상](cs-thread-feedbacks/ok.json), [회피 0점](cs-thread-feedbacks/evasive.json) | 95초 |
| `/personality/question-sets` | [정상](personality-question-sets/ok.json) | 5초 |
| `/personality/turn-checks` | [STAR 질문](personality-turn-checks/star.json), [가정형 질문](personality-turn-checks/situational.json), [가정형 답변](personality-turn-checks/situational-answer.json) | 10초 |
| `/personality/thread-evaluations` | [가정형 답변](personality-thread-evaluations/situational.json) | 95초 |
| `/pt/question-sets` | [정상](pt-question-sets/ok.json) | 65초 |
| `/pt/thread-evaluations` | [정상](pt-thread-evaluations/ok.json) | 95초 |
| `/pt/tasks` | [공기업 과제 목록](pt-tasks/ok.json) | 5초 |
| `/question-answers` | [정상](question-answers/ok.json) | 30초 |
| `/section-scores` | [경험](section-scores/experience.json), [CS](section-scores/cs.json) | 5초 |

경험 면접의 꼬리질문 문장은 아직 승인 전이다. 승인될 때까지 실제 서버는 [꼬리질문 예시](experience-turn-checks/follow-up.json)의 요청에도 `NEXT_MAIN`을 돌려준다.

## 저장했다가 다시 보낼 값

| 저장할 값 | 나오는 곳 | 다시 쓰는 곳 |
| --- | --- | --- |
| `targetUnitIds`, `targetCriteriaIds`, `intent` | 경험 `question-sets` | `turn-checks`, `thread-evaluations` |
| 은행 질문의 능력단위(`unitId`, U1~U4) | Spring 문제은행 | 인성 `question-sets` |
| 핵심가치 이름 | 역량 추출이나 직접 입력 | 인성 `question-sets`, `thread-evaluations` |
| `presentationMeta`, 기사 제목·요약·언론사, 메모 | PT `question-sets`와 그 요청 | PT `thread-evaluations`의 `rubricMeta`, `article`, `memo` |
| `precheck` | 턴 점검·턴 판정 | `thread-evaluations`, `thread-feedbacks`의 각 턴 |
| `followUp.probeId` | 경험 `turn-checks` | 다음 `askedProbeIds`, 최종 판정의 `probeId` |
| `followUp.type` | CS `turn-evaluations` | `thread-feedbacks`의 `followUpType`, 보완이면 `supplementUsed` |
| `judgment`, `similarity.value` | CS `turn-evaluations` | `thread-feedbacks`의 각 턴 |
| `rubricVersion`, `status`, `scores` | 스레드 판정 | `section-scores` |

- CS 턴 판정이 시간 초과로 실패하면 `judgment`가 없다. 면접이 끝난 뒤 `/cs/turn-evaluations`를 다시 불러 채운 다음 `/cs/thread-feedbacks`를 부른다. 없으면 400이다.
- 인성 `followUp.type`이 `SITUATIONAL`이면 그 스레드의 다음 요청부터 `situationalMode`를 `true`로 보낸다.
- PT는 발표를 메인 질문, 질의응답을 그 꼬리질문으로 보낸다. 턴 점검이 없어 각 턴의 `precheck`는 `VALID`다.
- 메인 답변이 경험 없음(`NO_EXPERIENCE`)이고 다른 유효한 답이 없으면 0점이 아니라 `NOT_ASSESSABLE`이다.
- 경험·인성 턴 점검이 시간 초과로 실패하면 `precheck`를 `VALID`로 보낸다. 회피와 음성 인식 실패는 LLM을 부르기 전에 정해지므로 시간 초과가 나지 않는다.
- `section-scores`에는 같은 `rubricVersion`으로 판정한 스레드만 함께 보낸다. 서버의 기준 버전과 다르면 400이다.
- `totalScore`는 소수 둘째 자리까지다. `rubricVersion`은 50자를 넘는다.
- `followUp`은 `recommendedAction`이 `FOLLOW_UP`일 때만 있다. 실전 모드는 그대로 출제하고 연습 모드는 선택지로 보여 준다. 면접 종료는 Spring이 판단한다.

## 오류

본문은 `{"code", "message", "requestId"}`다. 본문을 읽지 못했거나 예상하지 못한 오류면 `requestId`가 `null`이다.

| code | HTTP | 의미 | 대응 |
| --- | --- | --- | --- |
| `INVALID_INPUT` | 400 | 요청 검증 실패 ([예시](errors/invalid-input.json)) | 재시도하지 않는다 |
| `UNAUTHORIZED_INTERNAL` | 401 | 내부 토큰 불일치 | 설정 확인 |
| `TRACK_NOT_SUPPORTED` | 422 | 지원하지 않는 유형·트랙 ([예시](errors/track-not-supported.json)) | 사용자에게 안내 |
| `DOCUMENT_TEXT_UNAVAILABLE` | 422 | 서류 텍스트가 비어 있음 ([예시](errors/document-text-unavailable.json)) | 서류를 다시 올리도록 안내 |
| `QUESTION_GENERATION_FAILED` | 422 | 검증을 통과한 질문이 부족함 | 서류 보강 안내 또는 재시도 |
| `LLM_TIMEOUT` | 504 | LLM 시간 초과 | 턴은 다음 질문으로, 평가는 작업 재시도 |
| `LLM_UPSTREAM_ERROR`, `LLM_SCHEMA_VIOLATION` | 502 | LLM 오류 | 작업 재시도 후 실패 처리 |
| `LLM_QUOTA_EXCEEDED` | 503 | 제공자 크레딧·사용 한도 소진(Anthropic 402 `billing_error`·크레딧 부족, OpenAI 429 `insufficient_quota`) | 재시도하지 않는다. 관리자 알림은 `/llm-status`로 보낸다 |
| `AUDIO_FETCH_FAILED` | 502 | 녹음 파일을 받지 못함 | 주소를 다시 발급해 재시도 |
| `STT_FAILED`, `TTS_FAILED`, `EMBEDDING_FAILED` | 502 | 외부 음성·임베딩 오류 | 재시도 |
| `STT_REJECTED` | 422 | Groq가 STT 요청을 거절함(읽을 수 없는 녹음 등. 401·403·408·429·5xx 제외) | 재시도하지 않음. AI 서버 로그의 `groq_stt_error` 상태 확인 |
| `SPEECH_NOT_CONFIGURED` | 503 | AI 서버에 `GROQ_API_KEY`가 없거나 Groq가 키를 거절함(401·403, `groq_stt_auth_failed` ERROR 로그) | 설정 확인. STT만 해당 |
| `INTERNAL_ERROR` | 500 | AI 서버의 예상하지 못한 오류 | 작업 실패 처리 후 알림 |

## 아직 맞지 않는 것

- 녹음은 S3 presigned URL로 받는다. 25MB 이하이고 형식은 `audio/webm`, `video/webm`, `audio/ogg`, `audio/wav`, `audio/mpeg`, `audio/flac`이다. MP4 녹화는 400이다. 녹음 방식은 프론트와 정해야 한다.
- TTS 제공자는 키가 필요 없는 Edge 소리 내어 읽기(`edge-tts`, 비공식)다. 이슈 #48에는 OpenAI로 적혀 있다.

## 예시 다시 만들기

API를 바꾸면 `ai-server/`에서 실행하고 차이를 확인한다.

```bash
UPDATE_API_EXAMPLES=1 uv run pytest tests/contract
```
