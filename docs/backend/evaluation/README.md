# 답변 평가 도메인

면접이 끝난 뒤 답변을 AI 서버로 평가하고 결과를 저장한다. 화면은 [결과 조회](../../frontend/my.md)가 읽는다. AI 서버의 요청·응답은 [AI 서버 API 예시](../../../ai-server/docs/api-examples/README.md)에 있다.

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#90](https://github.com/likelion-backendschool-9th/answerfit/issues/90) | 면접 종료 후 답변 평가와 결과 집계 | [answer-evaluation.md](answer-evaluation.md) |
| [#118](https://github.com/likelion-backendschool-9th/answerfit/issues/118) | 결과 화면의 분석 실패 안내와 다시 분석, 평가 불가 점수 표시 | 이 문서의 정한 것 |
| [#140](https://github.com/likelion-backendschool-9th/answerfit/issues/140) | 경험 면접의 경험 적합도와 더 맞는 등록 경험 | 이 문서의 정한 것 |

## 정한 것

- 평가 단위는 스레드(메인 질문 1개와 그 꼬리질문)다. AI 서버가 스레드마다 점수 하나를 낸다. (#90, 2026-12-02)
- 꼬리질문의 평가 칸에는 메인 질문의 점수와 코멘트를 복사한다. 결과 화면이 질문마다 점수를 보여 주기 때문이다. 화면의 전체 평균은 꼬리질문이 많은 스레드의 비중이 조금 커진다. (#90, 2026-12-02)
- 평가 불가(`NOT_ASSESSABLE`)는 점수를 비워 저장한다. 0점으로 바꾸지 않는다. 화면은 "측정 없음"으로 보여 준다. (#90, 2026-12-02)
- 자동 재시도 3번 뒤에도 실패한 스레드가 있으면 회차를 `ANALYSIS_FAILED`로 바꾸고, 사용자가 다시 분석을 요청할 수 있다. (#90, 2026-12-02)
- 질문 종합 점수는 AI의 질문 점수(정확도 85 : 전달력 15)를 그대로 쓴다. 시선과 답변 시간은 참고 지표로만 보여 주고 점수에 넣지 않는다(평가 기준 `_fairness`). 비언어 점수는 시선 측정(#92) 전까지 비운다. (#90, 2026-12-02) (고침 #92: 시선은 브라우저가 잰 문항별 `gaze_score`를 답변 저장 때 받아 쓰고, 재지 못했으면 null이다)
- 회차 종합 점수는 값이 있는 섹션 점수의 평균이다. 모두 비면 비운다. (#90, 2026-12-02)
- 결과 조회는 분석 실패 회차를 `state: "failed"`로, 진행률은 `failed: true`로 알린다. 결과 정리 화면이 실패 안내와 "다시 분석" 버튼(`POST /api/v1/interviews/{id}/analysis/retry`)을 보여 준다. 결과 주소로 들어오면 결과 정리 화면으로 보낸다. (#118, 2026-12-02)
- 경험 적합도는 사기업 경험 면접에서 등록 경험이 있는 회원만 본다. 스레드 판정이 `DONE`이면 이어서 `/experience/experience-fits`를 부른다. 보내는 경험은 질문 생성과 같은 최근 10개다(판정 때 다시 읽는다). 점수에 넣지 않으므로 실패해도 다시 시도하지 않고 적합도 없이 결과를 저장한다. 판정하는 동안 지운 경험의 ID는 비운다. 결과 항목의 `experienceFit`은 `level`, `usedTitle`, `recommendedTitle`, `comment`, `mismatch`이고, 판정하지 않았으면 null이다. (#140, 2026-12-03)
- 결과 항목의 `score`, `accuracy`는 평가할 수 없었던 답변이면 null이다. 화면은 "측정 없음"(–)으로 보이고 평균에서 뺀다. 마이페이지 CS 카테고리 통계에서도 뺀다. (#118, 2026-12-02)

## 데이터 구조

| 테이블 | 컬럼 | 쓰는 쪽 → 읽는 쪽 | 내용 |
| --- | --- | --- | --- |
| `interview_questions` | `answer_precheck` | 면접 진행(#88) → 평가 | 턴 점검의 사전 검사 결과(`VALID`, `EVASIVE` 등) |
| `interview_questions` | `rubric_meta` (JSON 문자열) | 면접 진행(#88) → 평가 | AI 응답에서 다음 요청에 다시 보낼 값. 키는 아래 표 |
| `answer_evaluations` | `rubric_version`, `thread_result` (JSON 문자열) | 평가 → 섹션 집계 | 메인 질문 행에만. AI 스레드 판정 응답 전체 |
| `answer_evaluations` | `attempts`, `available_at`, `lease_token` | 평가 작업 | 재시도 횟수, 다음 시도 시각, 작업 소유 표시 |
| `answer_experience_fits` | `used_experience_id`, `fit_level`, `recommended_experience_id`, `fit_comment`, `mismatch_comment` | 평가 → 결과 조회 | 경험 면접 메인 질문의 경험 적합도(#140). 경험 ID는 경험을 지우면 NULL. 적용 SQL은 `backend/sql/answer-experience-fits-postgresql.sql` |

`rubric_meta`의 키는 AI 서버 필드 이름을 그대로 쓴다.

| 키 | 둘 곳 | 유형 | 나오는 곳 |
| --- | --- | --- | --- |
| `rubricMeta` (`targetUnitIds`, `targetCriteriaIds`) | 메인 질문 | 경험, 인성 | 질문 생성 응답 |
| `probeId` | 꼬리질문 | 경험, 인성 | 그 꼬리질문을 낸 턴 점검의 `followUp.probeId` |
| `followUpType` | 꼬리질문 | CS | 그 꼬리질문을 낸 턴 판정의 `followUp.type` |
| `judgment`, `similarity` | 답한 질문마다 | CS | 그 답의 턴 판정 `judgment`, `similarity.value` |

## 아직 정하지 않은 것

- 핵심가치: 인성 판정에는 섹션 서류 그룹의 직무기술서에서 뽑은 핵심가치(`document_competencies.kind = CORE_VALUE`) 이름을 보낸다. 서류 그룹이 없거나 핵심가치가 없으면 빈 목록이다(#108).
- PT 평가(#91): AI 서버에 없어 바로 실패 처리한다.
