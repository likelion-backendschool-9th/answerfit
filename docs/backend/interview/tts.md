# 면접 질문 음성(TTS)

관련: [이슈 #48](https://github.com/likelion-backendschool-9th/answerfit/issues/48), [#134](https://github.com/likelion-backendschool-9th/answerfit/issues/134), [#135](https://github.com/likelion-backendschool-9th/answerfit/issues/135), [면접 도메인](README.md)

## 시나리오

1. 면접실에서 질문을 서버가 만든 목소리로 듣는다. 다 들으면 답변 단계로 넘어간다
2. 면접 준비 화면에서 면접관 목소리(남성 `ko-KR-InJoonNeural`·여성 `ko-KR-SunHiNeural`)와 말하는 속도(느리게 -15%·보통·빠르게 +15%)를 고른다. 기본은 남성·보통이다 (#134)
3. 꼬리질문과 면접 준비 화면의 미리 듣기도 고른 목소리·속도다
4. 같은 문장·목소리·속도의 음성은 처음 한 번만 만들고 저장해 다시 쓴다. 문제은행 질문은 여러 회원이 같은 음성을 듣는다
5. 음성을 만들지 못하거나 재생하지 못하면(AI 서버 오류, 자동 재생 차단, 시연 모드) 브라우저 내장 음성으로 대신 읽는다
6. 면접을 멈추면 읽던 음성도 멈춘다
7. 만든 지 30일이 지난 저장 음성은 매일 04:30(한국 시간)에 지운다. 다시 필요하면 새로 만든다 (#135)
8. 본인의 진행 중인 면접 질문만 들을 수 있다. 다른 회원은 403, 끝난 면접은 409다

## 정한 것

- 제공자는 AI 서버에 구현된 Azure AI Speech다. 이슈 본문의 OpenAI 대신 쓴다. (#48, 2026-12-02)
- 남성 목소리는 `answerfit.interview.tts-voice`(기본 `ko-KR-InJoonNeural`), 여성은 `ko-KR-SunHiNeural`이다. 회차에 `tts_voice`(male·female)·`tts_speed`(slow·normal·fast)로 저장하고, 없으면(예전 회차) 남성·보통이다. (#48, 2026-12-02) (고침 #134: 목소리·속도 선택)
- 속도는 AI 서버가 SSML `<prosody rate>`로 바꾼다. 저장 키는 보통 속도면 예전과 같이 목소리와 문장으로, 아니면 목소리에 속도를 붙여 만든다. 저장해 둔 보통 속도 음성을 그대로 다시 쓰기 위해서다. (#134, 2026-12-02)
- 브라우저 내장 음성으로 대신 읽을 때는 목소리·속도를 따르지 않는다. (#134, 2026-12-02)
- 오래 쓰지 않은 음성을 세지 않고 만든 지 30일로 지운다. 문제은행 문장은 거의 바뀌지 않아 다시 만들어도 비용이 작고, 쓸 때마다 시각을 남기는 쓰기를 줄인다. (#135, 2026-12-02)
- 음성은 `question_speeches`에 목소리와 문장의 SHA-256을 키로 저장한다. 실패한 음성은 저장하지 않는다. (#48, 2026-12-02)
- 문제은행 질문과 미리 듣기 문장만 저장한다. 생성·꼬리질문은 회원 답변·서류에서 나온 문장이라 회원과 연결 없이 쌓이지 않게 매번 만든다. (#114 리뷰, 2026-12-02)
- 실패하면 브라우저 내장 음성으로 읽는다. 서버 음성이 4초 안에 재생을 시작하지 않아도 넘어간다. (#48, 2026-12-02)

## API

| 요청 | 응답 |
| --- | --- |
| `GET /api/v1/interviews/{id}/questions/{questionId}/speech` | `audio/mpeg` |
| `GET /api/v1/interviews/speech-sample?voice=male\|female&speed=slow\|normal\|fast` | `audio/mpeg`. 문장은 "안녕하세요. 면접관 목소리가 잘 들리나요?". 정해 두지 않은 값은 400 |
| `POST /api/v1/interviews`의 `voice`·`speed` | 보내지 않으면 남성·보통. 정해 두지 않은 값은 400 |

화면은 Next 경로 `/api/interviews/...`로 받는다. 토큰은 Next 서버 안에서만 쓴다.

## 설정

- AI 서버의 `AZURE_TTS_VOICES`에 `ko-KR-InJoonNeural,ko-KR-SunHiNeural`이 있어야 한다. 없으면 400이 나고 브라우저 음성으로 읽는다.
- PostgreSQL에는 `backend/sql/interview-tts-option-postgresql.sql`(`interview_sessions.tts_voice`·`tts_speed`)도 적용한다.
- PostgreSQL에는 `backend/sql/question-speech-postgresql.sql`을 먼저 적용한다.

## 범위 밖

- 목소리 종류 더하기(남성·여성 둘)

## 참고

- 브라우저는 사용자 동작 없이 시작한 소리를 막을 수 있다. 막히면 4번처럼 브라우저 음성으로 넘어가는데, 브라우저 음성도 막힐 수 있어 그때는 읽는 시간만큼 기다린 뒤 넘어간다.
