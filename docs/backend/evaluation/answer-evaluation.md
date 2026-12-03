# 면접 종료 후 답변 평가와 결과 집계

관련: [이슈 #90](https://github.com/likelion-backendschool-9th/answerfit/issues/90), [평가 도메인](README.md), [AI 서버 API 예시](../../../ai-server/docs/api-examples/README.md)

## 요구사항

면접이 끝나 회차가 `ANALYZING`이 되면, 백그라운드 작업이 스레드마다 AI 판정을 받아 저장한다. 모든 스레드가 끝나면 유형별 섹션 점수와 회차 점수를 기록하고 `COMPLETED`로 바꾼다.

## 시나리오

1. 면접이 끝나면 스레드마다 유형에 맞는 AI 판정(`/experience/thread-evaluations`, `/cs/thread-feedbacks`, `/personality/thread-evaluations`)을 받아 메인 질문과 꼬리질문의 평가를 저장한다
2. 모든 스레드가 끝나면 섹션 점수(`/section-scores`)를 받아 섹션과 회차 점수를 저장하고 회차를 완료한다
3. 평가할 수 없는 스레드는 점수를 비워 저장하고, 0점으로 바꾸지 않는다
4. AI 서버 오류는 15초, 30초 뒤 다시 시도하고, 세 번 실패하면 회차를 `ANALYSIS_FAILED`로 바꾼다. 잘못된 요청(4xx)은 바로 실패로 처리한다
5. 사용자가 실패한 회차의 분석을 다시 요청하면 실패한 스레드와 CS 보충 판정 실패로 미평가 완료한 스레드를 다시 시도한다. 대상 섹션의 집계 값도 비워 다시 계산한다
6. 처리 중 서버가 꺼져도 5분 뒤 다른 작업이 이어받는다. 같은 스레드를 두 작업이 동시에 저장하지 않는다
7. 분석 중 회차가 취소·삭제되면 늦게 온 결과를 저장하지 않는다
8. 다른 회원의 회차는 다시 분석할 수 없다
9. 답변과 서류 원문을 로그에 남기지 않는다
10. CS 보충 판정은 AI 호출 뒤에도 같은 작업 토큰·RUNNING 상태와 분석 중인 미삭제 회차를 확인한 트랜잭션에서만 저장한다. 소유권이나 회차 상태가 바뀌면 이후 스레드 AI 호출도 중단한다.
11. CS 보충 판정을 끝내 받지 못하면 점수 없이 DONE으로 표시하고 기존 error_message에 CS_TURN_JUDGMENT_MISSING을 기록한다. 회차는 계속 집계하되, 이후 회차 실패로 재분석하면 이 표시가 있는 질문도 PENDING으로 되돌린다. 정상적인 평가 불가·미답변 DONE은 재시도하지 않는다. (#141)

## API

`POST /api/v1/interviews/{sessionId}/analysis/retry` — `ANALYSIS_FAILED`인 본인 회차만 받는다. 다른 상태면 409(`INTERVIEW_STATE_CONFLICT`), 본인 회차가 아니면 403이다. 결과와 진행률 조회는 #78의 API를 쓴다.

## 범위 밖

- 면접 진행과 턴 점검 결과 저장(#88). 이 문서의 `answer_precheck`, `rubric_meta`를 채운다
- 결과 화면의 실패 안내와 다시 분석 버튼(프론트 요청)
- #78 결과 조회의 빈 점수 처리: `Item.score`, `accuracy`를 `Integer`로 받아야 한다
- 시선 점수(#92), PT 평가(#91), 핵심가치(#108)

## 작업 순서

1. 엔티티: 평가 행의 작업 컬럼과 판정 결과, 질문의 사전 검사와 `rubric_meta`, 회차의 `ANALYSIS_FAILED`
2. AI 서버 호출 어댑터와 유형별 요청 만들기
3. 작업: 스레드 가져오기 → AI 호출 → 저장, 재시도와 실패
4. 섹션·회차 집계
5. 다시 분석 API
6. PostgreSQL 변경 SQL

## 가정

- 면접 진행(#88)은 회차를 끝낼 때 `startAnalyzing()`만 부른다. 평가 행은 이 작업이 만든다.
- 답하지 않은 질문은 AI에 보내지 않는다. 메인 질문에 답이 없으면 그 스레드는 평가 불가로 저장한다.
- CS 메인 질문은 문제은행의 카테고리, 모범답안, 키워드를 쓴다. 모범답안이 없으면 그 스레드는 실패한다.
- 경험 면접의 `hasJobDescription`은 서류 그룹에 직무기술서가 있는지로 정한다.

## 참고

- 외부 호출 중에는 DB 잠금을 잡지 않는다. 작업은 `lease_token`으로 소유를 표시하고, 저장할 때 토큰과 회차 상태를 다시 확인한다.
- 대기 행 선택은 `for update skip locked`로 여러 서버가 같은 행을 가져가지 않게 한다. 문제은행 답안 생성 작업(`QuestionAnswerJobs`)과 같은 방식이다.
