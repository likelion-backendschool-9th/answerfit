# 면접 질문 음성(TTS)

관련: [이슈 #48](https://github.com/likelion-backendschool-9th/answerfit/issues/48), [이슈 #134](https://github.com/likelion-backendschool-9th/answerfit/issues/134), [면접 도메인](README.md)

## 시나리오

1. 면접 준비 1단계에서 면접관 목소리(남성·여성)와 말하는 속도(느리게·보통·빠르게)를 고른다. 기본은 남성·보통이다. (고침 #134: 사용자가 듣기 편한 목소리와 빠르기를 고르게 함)
2. 면접실에서 질문을 서버가 만든 음성으로, 고른 목소리와 속도로 듣는다. 다 들으면 답변 단계로 넘어간다
3. 꼬리질문도 같은 목소리·속도다. 면접 준비 2단계의 미리 듣기는 1단계에서 고른 값으로 들려준다
4. 같은 문장·목소리·속도의 음성은 처음 한 번만 만들고 저장해 다시 쓴다. 문제은행 질문은 여러 회원이 같은 음성을 듣는다
5. 음성을 만들지 못하거나 재생하지 못하면(AI 서버 오류, 자동 재생 차단, 시연 모드) 브라우저 내장 음성으로 대신 읽는다. 이때는 고른 속도가 반영되지 않는다
6. 면접을 멈추면 읽던 음성도 멈춘다
7. 본인의 진행 중인 면접 질문만 들을 수 있다. 다른 회원은 403, 끝난 면접은 409다

## 정한 것

- 제공자는 AI 서버에 구현된 Azure AI Speech다. 이슈 본문의 OpenAI 대신 쓴다. (#48, 2026-12-02) (고침 2026-12-03: 유료 관리 부담 때문에 키가 필요 없는 Edge 소리 내어 읽기(`edge-tts`)로 바꿨다. Azure와 같은 신경망 음성이라 목소리 이름과 이미 저장한 음성은 그대로 쓴다. 공식 API가 아니어서 막히면 브라우저 음성으로 읽는다)
- 목소리는 남성 `ko-KR-InJoonNeural`과 여성 `ko-KR-SunHiNeural` 중에서 고른다. 음성 이름은 Spring 설정 `answerfit.interview.tts-voice`(남성), `answerfit.interview.tts-voice-female`(여성)로 바꾼다. (#48, 2026-12-02) (고침 #134: 남성 하나로 고정하던 것을 고르게 함)
- 속도는 AI 서버가 음성 속도(`rate`)로 바꾼다. 느리게 -15%, 빠르게 +15%이고 보통은 `prosody` 없이 읽는다. 차이가 들리되 질문을 알아듣기 어렵지 않은 폭으로 정했다. (#134, 2026-12-03)
- 고른 목소리·속도는 면접 회차(`interview_sessions.speech_voice`, `speech_rate`)에 저장한다. 면접 중 질문과 꼬리질문이 모두 같은 값을 쓰게 하려는 것이다. 값이 없는 예전 회차는 남성·보통으로 읽는다. (#134, 2026-12-03)
- 음성은 `question_speeches`에 목소리·속도·문장의 SHA-256을 키로 저장한다. 실패한 음성은 저장하지 않는다. (#48, 2026-12-02) (고침 #134: 속도마다 소리가 달라 따로 저장함)
- 보통 속도는 키에 속도를 넣지 않는다. #134 전에 저장한 음성(모두 보통 속도)을 그대로 다시 쓰기 위해서다. (#134, 2026-12-03)
- 문제은행 질문과 미리 듣기 문장만 저장한다. 생성·꼬리질문은 회원 답변·서류에서 나온 문장이라 회원과 연결 없이 쌓이지 않게 매번 만든다. (#114 리뷰, 2026-12-02)
- 실패하면 브라우저 내장 음성으로 읽는다. 서버 음성이 4초 안에 재생을 시작하지 않아도 넘어간다. (#48, 2026-12-02)

## API

| 요청 | 응답 |
| --- | --- |
| `GET /api/v1/interviews/{id}/questions/{questionId}/speech` | `audio/mpeg` |
| `GET /api/v1/interviews/speech-sample?voice=male&speed=normal` | `audio/mpeg`. 문장은 "안녕하세요. 면접관 목소리가 잘 들리나요?". `voice`(`male`·`female`)와 `speed`(`slow`·`normal`·`fast`)는 비우면 남성·보통이다 |
| `POST /api/v1/interviews`의 `voice`, `speed` | 면접 회차에 저장한다. 비우면 남성·보통이다 |

화면은 Next 경로 `/api/interviews/...`로 받는다. 토큰은 Next 서버 안에서만 쓴다.

## 설정

- AI 서버의 `TTS_VOICES`(기본값)에 `ko-KR-InJoonNeural`과 `ko-KR-SunHiNeural`이 있어야 한다. 키는 필요 없다. 없는 목소리는 400이 나고 브라우저 음성으로 읽는다.
- PostgreSQL에는 `backend/sql/question-speech-postgresql.sql`과 `backend/sql/question-speech-choice-postgresql.sql`을 먼저 적용한다.

## 범위 밖

- 오래 쓰지 않은 음성 지우기

## 참고

- 브라우저는 사용자 동작 없이 시작한 소리를 막을 수 있다. 막히면 4번처럼 브라우저 음성으로 넘어가는데, 브라우저 음성도 막힐 수 있어 그때는 읽는 시간만큼 기다린 뒤 넘어간다.
