# 면접 질문 음성(TTS)

관련: [이슈 #48](https://github.com/likelion-backendschool-9th/answerfit/issues/48), [면접 도메인](README.md)

## 시나리오

1. 면접실에서 질문을 서버가 만든 남성 목소리(Azure `ko-KR-InJoonNeural`)로 듣는다. 다 들으면 답변 단계로 넘어간다
2. 꼬리질문과 면접 준비 화면의 미리 듣기도 같은 목소리다
3. 같은 문장과 목소리의 음성은 처음 한 번만 만들고 저장해 다시 쓴다. 문제은행 질문은 여러 회원이 같은 음성을 듣는다
4. 음성을 만들지 못하거나 재생하지 못하면(AI 서버 오류, 자동 재생 차단, 시연 모드) 브라우저 내장 음성으로 대신 읽는다
5. 면접을 멈추면 읽던 음성도 멈춘다
6. 본인의 진행 중인 면접 질문만 들을 수 있다. 다른 회원은 403, 끝난 면접은 409다

## 정한 것

- 제공자는 AI 서버에 구현된 Azure AI Speech다. 이슈 본문의 OpenAI 대신 쓴다. (#48, 2026-12-02)
- 목소리는 남성 `ko-KR-InJoonNeural` 하나로 고정한다. 바꿀 때는 `answerfit.interview.tts-voice`를 바꾼다. (#48, 2026-12-02)
- 음성은 `question_speeches`에 목소리와 문장의 SHA-256을 키로 저장한다. 실패한 음성은 저장하지 않는다. (#48, 2026-12-02)
- 실패하면 브라우저 내장 음성으로 읽는다. (#48, 2026-12-02)

## API

| 요청 | 응답 |
| --- | --- |
| `GET /api/v1/interviews/{id}/questions/{questionId}/speech` | `audio/mpeg` |
| `GET /api/v1/interviews/speech-sample` | `audio/mpeg`. 문장은 "안녕하세요. 면접관 목소리가 잘 들리나요?" |

화면은 Next 경로 `/api/interviews/...`로 받는다. 토큰은 Next 서버 안에서만 쓴다.

## 설정

- AI 서버의 `AZURE_TTS_VOICES`에 `ko-KR-InJoonNeural`이 있어야 한다. 없으면 400이 나고 브라우저 음성으로 읽는다.
- PostgreSQL에는 `backend/sql/question-speech-postgresql.sql`을 먼저 적용한다.

## 범위 밖

- 사용자가 목소리나 말하는 속도를 고르기
- 오래 쓰지 않은 음성 지우기

## 참고

- 브라우저는 사용자 동작 없이 시작한 소리를 막을 수 있다. 막히면 4번처럼 브라우저 음성으로 넘어가는데, 브라우저 음성도 막힐 수 있어 그때는 읽는 시간만큼 기다린 뒤 넘어간다.
