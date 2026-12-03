# 면접 생성과 질문·꼬리질문 진행

관련: [이슈 #88](https://github.com/likelion-backendschool-9th/answerfit/issues/88), [면접 도메인](README.md), [평가](../evaluation/answer-evaluation.md)

## 시나리오

1. 회원이 사기업 CS 면접을 만들면 승인되고 모범답안이 있는 문제은행 질문 중에서 고른 질문 수만큼 받는다
2. 회원이 분석된 서류 그룹으로 경험 면접을 만들면, AI가 서류와 직무역량으로 질문을 만든다
3. 공기업, PT, 3~8개가 아닌 질문 수, 50일이 넘는 보관 날짜, 남의 서류 그룹은 400이다
4. 답변 텍스트와 함께 답하면 AI 턴 점검을 받아 꼬리질문을 돌려준다. 실전 모드는 바로 묻고 연습 모드는 고르게 한다(프론트)
5. 같은 답을 다시 보내면 AI를 다시 부르지 않고 처음 만든 꼬리질문을 돌려준다
6. 답변 텍스트가 없거나 AI가 실패해도 답을 기록하고 다음 질문으로 넘어간다
7. 면접을 끝내면 묻지 않은 꼬리질문을 지우고 분석을 시작한다. 두 번 끝내도 같다. 끝난 면접에 답하면 409(`INTERVIEW_STATE_CONFLICT`)다
8. 다른 회원의 면접은 조회(404), 답변·종료(403)할 수 없다
9. 답변과 서류 원문을 로그에 남기지 않는다

## API

| 요청 | 본문 | 응답 |
| --- | --- | --- |
| `POST /api/v1/interviews` | `company`, `mode`, `sections: [{type, count}]`(진행 순서), `groupId`, `deleteAfter`, `voice`, `speed`, `coreValues`. `sections`가 없으면 `type`, `count` 하나로 만든다 | 201 `{id}` |
| `GET /api/v1/interviews/{id}` | | `{id, mode, type, sections: [{type, count}], questions: [{id, type, category, text, hint}]}` 진행 중일 때만. `type`은 첫 섹션 |
| `POST /api/v1/interviews/{id}/questions/{questionId}/answer` | `seconds`, `transcript`(선택), `gazeScore`(선택, 0~100. 없거나 null이면 측정 없음, 범위 밖은 400) | `{followUp}` |
| `POST /api/v1/interviews/{id}/finish` | | 200 |

## 유형 묶기 (#144)

- 실전 모드에서만 서로 다른 유형을 3개까지 묶는다. PT는 묶지 않는다. 섹션마다 질문은 3~8개다.
- 섹션마다 질문을 차례로 만든 뒤(AI는 섹션 순서대로 부른다), 회차·섹션(`interview`)·질문을 한 트랜잭션에 저장한다. 질문 `seq`는 섹션을 이어서 매긴다.
- 한 섹션이라도 만들지 못하면 회차를 만들지 않는다. 이용 한도는 묶어도 1회로 센다.
- 서류 그룹은 경험·인성 섹션에만 저장하고 CS 섹션은 비운다.
- 결과(`GET /api/v1/interviews/{id}/result`)는 저장된 회차 점수를 한 번 반올림한 `score`(평가 불가면 null), `sections: [{type, count, score}]`(진행 순서)와 문항마다 `type`을 준다. 문항 번호는 섹션마다 Q1부터 다시 센다. 섹션 점수는 그 섹션 평가의 `totalScore`를 반올림한 값이고, 평가 전이면 null이다.

## 범위 밖

- STT로 답변 텍스트 채우기(#89), 녹화 저장(#86), 질문 음성(#48)
- 인성·PT 면접, 공기업
- 하루 이용 한도(#72)
- 같은 요청을 두 번 눌러 회차가 두 개 생기는 것을 막는 `Idempotency-Key`

## 가정

- 질문 생성(최대 60초)은 요청 안에서 기다린다. 기다리는 동안 DB 트랜잭션을 열지 않는다.
- 영상 보관 날짜(`deleteAfter`)는 회차의 `interview_date`로 저장한다. 다음 날 0시(KST)에 영상이 만료된다.
- CS 질문은 문제은행의 승인된 질문 중 무작위로 고른다. 최근에 낸 질문을 빼는 규칙은 아직 없다.

## 참고

- 답변 기록과 꼬리질문 저장은 회차 행을 잠가 순서 번호(`seq`)가 겹치지 않게 한다.
