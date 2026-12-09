# 00. 개요 — AnswerFit AI 서버 개발 계획 (v1, 2026-12-01)

근거 자료: MVP 기획서 v2(2026-11-30), 사기업 평가 기준 v4(`common/experience/cs/personality/pt.json`, 2026-12-01), 프로토타입 코드(`common_prompts.py`, `exp_prompts.py`, `pt_prompts.py`), ERD, DB 변경 계획(2026-12-01), 팀원 1차 계획서(경험면접, 13-1 추천).

## 1. 범위와 우선순위

| 면접 유형 | 기획서 우선순위 | 이 계획의 범위 | 문서 |
|---|---|---|---|
| 경험(프로젝트 심층) | P0 | 구현 | `10_experience.md` |
| CS | P0 | 구현 | `20_cs.md` |
| 인성/컬쳐핏 | P1 | P0 두 유형 완료 후 구현 | `30_personality.md` |
| PT | P1 | 구현(#91·#145). 사기업 기사 견해 발표, 공기업 NCS 발표과제 | `40_pt.md` |
| 약점 기반 문제 추천(팀원 13-1) | 기획서에 없음 | **P2, MVP 제외** | `90_recommendation.md` |

트랙(`company_type`): **PRIVATE만 구현**한다. PUBLIC은 레지스트리 자리와 오류 응답만 만든다. 공기업 평가 기준 파일(`exp_guide.json`, `pt_tasks.json`, 공기업 common)을 받으면 같은 구조로 연결한다. 사기업 기준으로 공기업을 대신 채점하지 않는다.

## 2. 시스템 구성과 책임

```
[React, 기구현] ──HTTPS──> [Spring Boot] ──내부 HTTP(X-Internal-Token)──> [Python AI 서버] ──> OpenAI / Anthropic / Groq(STT) / Edge(TTS)
                        │                                               (DB 연결 없음, 상태 없음)
                        ├── PostgreSQL(+pgvector)
                        └── S3 (영상·음성·서류 원본)
```

| 책임 | Spring | Python |
|---|---|---|
| 인증, 이용 한도, 면접 회차·섹션·질문 저장 | ✅ | |
| 면접 진행 상태(현재 질문, 꼬리질문 수, STT 재요청 수, 종료, 일시 정지, 취소) | ✅ | 요청으로 받은 값만 사용 |
| 문제은행 조회·출제(CS 질문 선정), pgvector 저장·검색 | ✅ | |
| 서류 원본 저장, PDF/URL 텍스트 추출(`extracted_text`) | ✅ (기본안, 99 확인) | |
| 직무역량·핵심가치 추출 | 저장 | ✅ LLM 호출 + 인용 검증 |
| 경험면접 메인 질문 생성 | 저장 | ✅ |
| 인성면접 질문 구성(은행 질문 선택 + 가치 질문) | 후보 전달·저장 | ✅ (LLM 없음) |
| STT(Groq Whisper), TTS(Edge 소리 내어 읽기) | 오디오 업로드·URL 발급·결과 저장 | ✅ |
| 답변 사전 검사, 턴 점검, 꼬리질문 결정 | 실전: 자동 적용 / 연습: 선택지 표시 | ✅ 추천 행동 반환 |
| 최종 판정, 근거 검증, 점수 계산, 피드백 | 작업 등록·상태 관리·저장 | ✅ |
| 임베딩 생성 | 벡터 저장 | ✅ |
| 시선(Azure Face), 답변 시간, 비언어 점수 | ✅ (이 계획 범위 밖) | |
| 질문별 종합 점수(정확도 + 비언어 결합) | ✅ 가중치 미정 | 정확도 점수만 반환 |

원칙
- **프론트엔드는 이미 구현되어 있다.** 이 계획은 화면 변경 없이 동작하도록 썼다. 화면 변경이 꼭 필요하면 구현 중에 멈추고 사용자에게 묻는다(`CLAUDE.md` 전제, 후보는 `99` 4-2). Python 응답은 기존 결과 화면이 쓰는 값(질문별 점수, 총평, 심화 학습 키워드, 면접관 팁, CS 유사도, 유형별 점수)을 채우는 것이 우선이다. 그 밖의 응답 필드(`coverage`, `zeroReason`, `warnings`, `lateMatched`, `feedback_detail` 등)는 Spring이 저장·로그용으로 받고, 화면 표시는 기존 화면이 지원할 때만 한다.
- Python은 **무상태**다. 세션·질문·판정을 저장하지 않는다. 앞 턴의 결과가 필요하면 Spring이 저장해 둔 값을 요청에 다시 넣어 보낸다.
- Python은 **모드(연습/실전)를 몰라도 된다.** 항상 `recommendedAction`과 꼬리질문 후보를 반환하고, 실전이면 Spring이 그대로 적용, 연습이면 사용자에게 고르게 한다. (팀원 계획의 `RECOMMEND_FOLLOW_UP` 대신)
- 면접 종료(`END`)는 Spring이 판단한다. Python은 `NEXT_MAIN`까지만 반환한다.
- LLM은 판정·인용·문장만 만든다. 점수, 꼬리질문 여부, ID 유효성은 코드가 정한다.

## 3. 면접 한 회차의 흐름

```mermaid
sequenceDiagram
    participant F as React(기구현)
    participant S as Spring
    participant P as Python
    Note over S,P: 사전(서류 등록 시)
    S->>P: POST /competency-extractions (JD 텍스트)
    P-->>S: 직무역량·핵심가치 + 원문 인용
    Note over F,P: 면접 설정 → 카메라 점검 중 질문 준비
    S->>P: POST /experience/question-sets (경험) 또는 /personality/question-sets (인성)
    P-->>S: 메인 질문 N개 (CS는 Spring이 문제은행에서 직접 출제)
    S->>P: POST /speech-syntheses (질문 TTS, 캐시 가능)
    loop 질문마다
        F->>S: 답변 음성 업로드
        S->>P: POST /transcriptions (S3 presigned URL)
        P-->>S: STT 원문
        S->>P: POST /{type}/turn-checks (CS는 /cs/turn-evaluations)
        P-->>S: 사전 검사 결과 + recommendedAction + 꼬리질문 후보
        S->>F: 실전: 자동 진행 / 연습: 선택지 표시
    end
    Note over S: 상태 ANALYZING, 질문별 평가 작업 등록
    par 메인 질문(스레드)마다
        S->>P: POST /{type}/thread-evaluations (CS는 /cs/thread-feedbacks)
        P-->>S: 준거 판정 + 질문 점수 + 피드백
    end
    S->>P: POST /section-scores (저장된 스레드 결과 전체)
    P-->>S: 유형별 점수
    Note over S: COMPLETED 또는 CANCELLED 확인 후에만 저장
```

## 4. Python API 목록 (prefix `/internal/v1`)

| 경로 | 용도 | 유형 | LLM | 우선 |
|---|---|---|---|---|
| `POST /competency-extractions` | JD에서 직무역량(JOB_SKILL)·핵심가치(CORE_VALUE) 추출 | 공통 | ✅ | P0 |
| `POST /transcriptions` | Groq Whisper STT | 공통 | | P0 |
| `POST /speech-syntheses` | Edge TTS(키 없음, 비공식) | 공통 | | P0 |
| `POST /embeddings` | 텍스트 임베딩 (CS 모범답안 등) | 공통 | 임베딩 | P0 |
| `POST /section-scores` | 스레드 결과들 → 유형별 점수 | 공통 | | P0 |
| `POST /experience/question-sets` | 경험면접 메인 질문 생성·검증 | 경험 | ✅ | P0 |
| `POST /experience/turn-checks` | 사전 검사 + 준거 관찰 + 꼬리질문 선택 | 경험 | ✅ | P0 |
| `POST /experience/thread-evaluations` | 메인 질문 1개 대화 묶음 최종 판정·점수·피드백 | 경험 | ✅ | P0 |
| `POST /experience/experience-fits` | 경험 적합도·대안 경험 추천 | 경험 | ✅ | P1 |
| `POST /cs/turn-evaluations` | 턴 판정(점수용) + 키워드 + 유사도 + 꼬리질문 | CS | ✅ | P0 |
| `POST /cs/thread-feedbacks` | 스레드 점수 계산 + 질문별 코멘트 일괄 생성 | CS | ✅ | P0 |
| `POST /personality/question-sets` | 은행 질문 선택 + 가치 질문 구성 | 인성 | | P1 |
| `POST /personality/turn-checks` | STAR 점검 + 꼬리질문 선택 | 인성 | ✅ | P1 |
| `POST /personality/thread-evaluations` | 최종 판정·점수·피드백 | 인성 | ✅ | P1 |
| `POST /error-logs` | 최근 경고·오류 로그(메모리 500건, 예외 메시지 제외). Spring이 1분마다 읽어 관리자 오류 로그에 저장 | 공통 | | 운영 |
| `GET /health` | 헬스 체크 (설정 로딩 성공 여부 포함) | | | P0 |

모든 응답(LLM을 부른 경우)에 `llm` 메타를 싣는다: `{provider, model, promptId, promptVersion, promptHash, rubricVersion, inputTokens, outputTokens, latencyMs}`. Spring은 `answer_evaluations.llm_model`, `prompt_version`, `rubric_version`과 사용량 기록에 쓴다.

## 5. 지연 시간 예산 (실전 모드 한 턴)

| 단계 | 목표 p95 | 초과 시 |
|---|---|---|
| STT (답변 1~2분) | 3초 | Python 타임아웃 10초 → `STT_FAILED` → Spring이 재답변 요청 |
| 턴 점검 LLM | 4초 | Python 타임아웃 8초, 재시도 없음 → `LLM_TIMEOUT` → Spring이 `NEXT_MAIN`으로 진행 |
| 꼬리질문 TTS | 1.5초 | Spring이 텍스트만 표시 |

턴 점검에는 빠른 모델을 쓰고(`providers.py`의 `TURN_CHECK`), 경험·인성의 꼬리질문 문장은 미리 정한 템플릿이라 생성 호출이 없다. CS는 턴 판정 호출 한 번에 꼬리질문 초안까지 받는다.

## 6. Spring 쪽 선행 작업 (Python 구현에 필요)

자세한 내용은 `99_open_issues.md` 3장(D1~D11). 요약:
1. `interview_questions.rubric_meta JSONB`, `answer_precheck` 추가 — 질문 생성 결과(목표 능력단위·준거, 근거 인용, 출처 서류), 꼬리질문 정보(probeId, followUpType), 턴별 사전 검사 결과를 저장해 다음 요청에 다시 보낸다.
2. `answer_evaluations.criteria_judgments JSONB`, `rubric_version` (DB 변경 계획에 이미 있음) + `feedback_detail JSONB`, `similarity` 추가 제안.
3. `document_competencies.kind` (DB 변경 계획에 이미 있음).
4. 모범답안 임베딩 테이블(pgvector) — ERD에 없음.
5. 인성 은행 질문 ↔ 능력단위(U1~U4) 연결 — ERD에 없음.

## 7. 작업 순서와 일정 (12 작업일 기준)

작업 ID T01~T12는 하루 단위 작업이다(99 문서의 D 번호는 Spring·DB 선행 작업이라 다르다). 실행용 체크리스트는 `docs/plan/TASKS.md`. Python 담당 인원이 정해지지 않아 1명 기준으로 썼다. 2명이면 "병렬 가능" 표시 단계를 나눈다.

| 작업 ID | 작업 | 산출물 | 의존 |
|---|---|---|---|
| T01 | 저장소 뼈대, settings, providers enum, errors, security, LLM 클라이언트 2종, Azure STT 스파이크 | `app/core/*`, `app/clients/llm/*`, 스파이크 메모 | — |
| T02 | 평가 기준 로더·레지스트리·검증, domain 이식(사전 검사, 근거 검증, 점수, 스키마 빌더) + 경계값 테스트 | `app/rubrics/*`, `app/domain/*` | T01 |
| T03 | STT·TTS·임베딩 엔드포인트, 프롬프트 공통 블록 | `api/v1/speech.py` 등, `prompts/blocks.py` | T01 (병렬 가능) |
| T04 | 직무역량·핵심가치 추출 | `/competency-extractions` | T02, T03 |
| T05 | 경험 질문 생성 + 검증·재생성 | `/experience/question-sets` | T04 |
| T06 | 경험 턴 점검 + 꼬리질문 정책 | `/experience/turn-checks` | T02 |
| T07 | 경험 스레드 판정 + 점수 + 섹션 점수 | `/experience/thread-evaluations`, `/section-scores` | T02 |
| T08 | CS 턴 판정 + 키워드 점수 + 유사도 + 꼬리질문 정책 | `/cs/turn-evaluations` | T02, T03 (병렬 가능) |
| T09 | CS 스레드 점수 + 코멘트 일괄 생성 | `/cs/thread-feedbacks` | T08 |
| T10 | Spring 연동 계약 테스트, E2E 1회차 리허설(경험·CS) | 계약 테스트 | Spring API |
| T11 | 인성(P1): 질문 구성, STAR 턴 점검, 스레드 판정 | `/personality/*` | T07 |
| T12 | 검증 세트(유형별 20~30건) 실행, 5회 반복 일관성, 버그 수정 | 검증 리포트 | 정답지 |

P1 여유가 있으면: 경험 적합도(`/experience/experience-fits`), 의미 기반 질문 중복 검사.

## 8. MVP에서 제외하는 것
- PUBLIC 트랙 실제 채점, PT 면접 전체
- 약점 기반 문제 추천(13-1), 사용자 질문 모범답안 초안 생성(기획서 P1, 별도 계획)
- 시선 분석(Azure Face), PDF 리포트
- 프롬프트 A/B, 판정 결과 캐시
