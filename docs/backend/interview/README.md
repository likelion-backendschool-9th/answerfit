# 면접 도메인

면접 회차를 만들고 질문을 내고 답을 받는다. 화면은 [면접 준비](../../frontend/interview/setup.md), [PT 면접](../../frontend/interview/pt.md)과 면접실(`/interviews/[id]`)이다. 끝난 회차의 평가는 [평가 도메인](../evaluation/README.md)이 맡는다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#88](https://github.com/likelion-backendschool-9th/answerfit/issues/88) | 면접 생성과 질문·꼬리질문 진행 | [progress.md](progress.md) |
| [#89](https://github.com/likelion-backendschool-9th/answerfit/issues/89) | 답변 녹화를 글자로 바꾸기 | [stt.md](stt.md) |
| [#115](https://github.com/likelion-backendschool-9th/answerfit/issues/115) | 인성 면접 생성·진행과 문제은행 능력단위 | [personality.md](personality.md) |
| [#48](https://github.com/likelion-backendschool-9th/answerfit/issues/48) | 면접 질문 음성 | [tts.md](tts.md) |
| [#91](https://github.com/likelion-backendschool-9th/answerfit/issues/91), [#145](https://github.com/likelion-backendschool-9th/answerfit/issues/145) | PT 면접 진행과 평가 | [pt.md](pt.md) |

## 정한 것

- API는 프론트 `features/interview/api.ts`의 경로와 형식을 따른다. 값은 소문자(`private`, `practice`, `cs`)이고 ID는 문자열이다. (#88, 2026-12-02)
- 지금은 사기업의 CS·경험·인성 면접을 만든다. 공기업은 평가 기준이 없고, PT는 #91이다. (#88, 2026-12-02) (고침 #115: 문제은행 질문에 능력단위를 저장해 인성 면접을 엶)
- 답변 텍스트(`transcript`)는 선택이다. 있으면 AI 턴 점검으로 꼬리질문을 만들고, 없으면 답변 시간만 기록한다. 텍스트가 없으면 저장된 녹화를 STT로 바꾼다. (#88, 2026-12-02) (고침 #89: 녹화를 글자로 바꿈)
- 꼬리질문은 메인 질문마다 하나다. 프론트가 꼬리질문에 다시 꼬리질문을 붙이지 않는다. (#88, 2026-12-02)
- 턴 점검이 실패해도 면접은 다음 질문으로 이어 간다. 평가는 사전 검사 결과가 없으면 `VALID`로 본다. (#88, 2026-12-02)
- 면접을 끝내면 묻지 않은 꼬리질문(연습 모드에서 고르지 않은 것)을 지운다. (#88, 2026-12-02)

## 데이터 구조

턴 점검 결과는 `interview_questions.answer_precheck`, `rubric_meta`에 둔다. 키는 [평가 도메인](../evaluation/README.md#데이터-구조)에 있다.

## 아직 정하지 않은 것

- 경험 면접에 경험 정리(경험 도메인) 함께 보내기

## 모범답안 임베딩 요청 한도 (#142)

한 번에 조회하는 답안은 최대 100개이고, 실제 요청은 UTF-8 합산 240,000바이트 이하로 나눈다. 바이트 기반 토크나이저의 토큰 수를 보수적으로 제한하여 [OpenAI 요청당 합산 300,000토큰 한도](https://developers.openai.com/api/reference/resources/embeddings/methods/create)를 지킨다. 한 묶음이 실패해도 뒤 묶음은 저장하고 실패한 답안은 다음 실행에서 다시 시도한다. (고침 #142: 긴 다중 바이트 답안 100개의 합산 한도 초과 방지)
