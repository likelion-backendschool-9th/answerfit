# 99. 충돌 · 미정 · 선행 작업 · 검토 의견

Claude Code 작업 규칙: 이 문서에서 "결정"이 있는 항목은 그대로 구현한다. "확인 필요" 항목은 기본안으로 구현하되 값은 설정 키로 남기고, 코드에 숫자나 문장을 박지 않는다.

## 1. 자료 간 충돌과 결정

출처 약어: 기획=MVP 기획서 v2, JSON=사기업 평가 기준 v4, 팀원=팀원 1차 계획서, 프로토=`common_prompts.py`·`exp_prompts.py`·`pt_prompts.py`, ERD, DB=DB 변경 계획.

| ID | 충돌 | 결정 | 상태 |
|---|---|---|---|
| C1 | 팀원: "기존 OpenAI TTS 재사용" / 기획: STT·TTS는 Azure AI Speech | Azure. OpenAI는 LLM·임베딩만 (고침 2026-12-03: 비용 때문에 STT는 Groq Whisper, TTS는 키 없는 Edge 소리 내어 읽기) | 결정 |
| C2 | 팀원: Python이 pgvector 직접 검색 / 사용자 제약: Python DB 연결 없음 | 벡터 저장·검색은 Spring, Python은 임베딩 생성·재정렬만 | 결정 |
| C3 | JSON·`_prompt_rules`: `not_observed` / 프로토: `not_measured`, PT `not_applicable` / 팀원: `not_measured` 권장 | `not_observed` 하나로 통일. 사기업 JSON 4개와 프롬프트 규칙이 이미 이 이름이고, Python 코드는 새로 쓰므로 바꿀 비용이 없음. `not_applicable`은 공통 enum에 넣지 않고 공기업 PT 프롬프트에서만 받아 `not_observed`로 바꾼다(40_pt) | 결정 |
| C4 | JSON `_precheck.min_chars=20` / 프로토 `MIN_MAIN_ANSWER_CHARS=10` | JSON 값만 읽고 코드 상수 삭제. 유형 JSON에 `_precheck.min_chars`가 있으면 우선(CS에서 짧은 정답이 0점 처리되는지 검증 세트로 확인 후 조정) | 결정 + 확인 필요 |
| C5 | JSON: 근거 부족 시 한 단계 하향 / 프로토: full·mostly 모두 partial | 한 단계(full→mostly, mostly→partial, 상→중) | 결정 |
| C6 | JSON `situational_cap` / 프로토 `ScoreConfig`가 읽지 않음 | 읽고 적용. 준거마다 `basis` 판정 + 인성은 가정형 질문 턴 근거를 코드로도 확인 | 결정 |
| C7 | 프로토 `persona()`: "공공기관 지원자" 하드코딩 / 사기업 전용 JSON | 트랙별 `PromptProfile`(`common.json _prompt_profile` 키 추가) | 결정, 키 추가는 기준 소유자 승인 |
| C8 | JSON `_fairness`: 학교·학점·나이·성별·종교·건강 포함 / 프로토 `BLIND_ITEMS`: 학점·종교·건강 없음, "공공기관 가이드라인" 문구 | JSON을 단일 출처로 `_prompt_profile.blind_items` | 결정 |
| C9 | 기획 3-2: "키워드 점수 = 30 × 찾은 수 ÷ 전체 수" / JSON: U2 가중치 0.25, 비율→관찰 수준 변환 | JSON(더 최근, 기준 소유자 문서) | 결정 |
| C10 | 기획 2-2: 키워드 누락·점수 미달·유사도 미달 중 하나면 꼬리질문 / JSON `_followup_policy`: 정답→심화, 부분→보완 1회, 오답·회피→다음 (`[미정, Q1]`) | JSON 정책. 숫자는 `_followup_policy`에 키(`correct_keyword_ratio`, `similarity_threshold`) 추가 | 확인 필요 (Q-R6) |
| C11 | 팀원: "턴 점검은 점수 없음" + "OFF_TOPIC은 턴 점검에서 0점" / JSON `_precheck.off_topic`: 턴 점검 LLM이 표시 → 0점 / CS JSON: 턴마다 판정 | 경험·인성: 턴 점검은 진행만 결정, 0점(동문서답)은 최종 판정의 `off_topic`으로 확정. 코드 사전 검사 EVASIVE는 그대로 0점. CS: 턴 판정이 채점 판정이므로 턴의 `off_topic`이 0점 근거 | 결정 |
| C12 | JSON `evasive_phrases`에 "없습니다", "못 했습니다" / 팀원: NO_EXPERIENCE는 회피와 따로 | 발화 전체가 그 문장일 때만 매칭. 경험·인성에서는 NO_EXPERIENCE, CS에서는 EVASIVE | 결정 |
| C13 | 프로토 `exp_prompts.py`·`pt_prompts.py`는 NCS 공기업용(`exp_guide.json`·`pt_tasks.json`은 뒤에 받아 `rubrics/data/public/`에 둠), `max_probes` 기본 3 / 사기업 JSON 2 | 프로토는 PUBLIC 참고 자료로만. 사기업은 JSON 기준(메인당 2) | 결정 |
| C14 | 기획 미정: "경험 면접 질문 방식 — 자소서 기반 생성 vs NCS 문항 선택·다듬기" | 두 트랙 모두 서류 기반 생성. PUBLIC은 주 질문을 사기업 생성기로 만들고 목표만 `exp_guide.json`의 NCS 능력단위로 바꾼다. 은행 주 질문은 쓰지 않는다(`rubrics/public_experience.py`) | 결정 |
| C15 | 팀원 STEP 3: 경험면접 RAG / 기획에 없음 | 한도(15,000자)를 넘는 서류만 요청마다 조각·임베딩해 발췌(#139, `10_experience.md` 3-3) | 결정 |
| C16 | 팀원 13-1 약점 추천 / 기획에 없음 | P2, 경계 재설계(`90_recommendation.md`) | 결정 |
| C17 | DB: 인성은 `document_group_id` 필수 / `personality.json`: 핵심가치는 없을 수 있고 사용자가 직접 입력 가능, 없으면 U5 미측정 | 선택으로 둔다. 필수로 하면 서류 없는 사용자가 인성 면접을 못 봄. 면접 준비 화면에 "서류 없이 보기"를 둔다(#143) | 결정 |
| C18 | 팀원: `RECOMMEND_FOLLOW_UP`, `END` 행동 | Python은 모드와 무관하게 `recommendedAction` + 후보 반환, `END`는 Spring이 판단 | 결정 |
| C19 | 프로토 `ScoreConfig` 기본값(우수 80, 미흡 50, 비율 90/70/50/20, max, 80:20) / JSON(85·55, 85/70/55/35, mean, 85:15) | 기본값 삭제, JSON 필수 키로만 동작 | 결정 |
| C20 | 프로토 `final_score`: 준거를 스레드 너머로 병합 / 팀원: 회피 0점이 집계에서 빠지지 않게 | 질문 점수 → 능력단위별 평균 → 가중 합(01 10-3). 준거 병합은 스레드 안에서만 | **확인 필요 (Q-R1)** |
| C21 | 프로토 `PROMPT_VERSION` 하나 | 프롬프트마다 ID·버전 + 기준 `_version` 키 | 결정 |
| C22 | 기획: LLM은 OpenAI / 사용자 요구: 개발자가 Claude·GPT를 enum으로 선택 | `providers.py` 작업별 선택. 임베딩은 OpenAI 고정(Anthropic 임베딩 API 없음) | 결정 |
| C25 | 전달력 하위능력의 근거 하향 규칙 없음 | 상→중 한 단계 | 결정 |
| C26 | 모든 유형 JSON에 `_level_guide`가 있으나 프로토 공통 블록에 렌더링 블록 없음 | `LEVEL_GUIDE_BLOCK` 신규 | 결정 |
| C27 | `experience.json _probe_rules`: 단위 우선순위 U2→U1→U4→U3→U5 + 문장 템플릿 없음 / 질문은 목표 단위 1~2개 | 우선순위는 목표 단위 사이 순서로만 사용. 템플릿은 `_probe_templates` 키 추가(초안 제공, 승인 전에는 꼬리질문 없음) | **확인 필요 (Q-R3)** |
| C28 | ERD `answer_evaluations.total_score`(정확도+비언어), `interview.total_score` 가중치 미정 | Python은 정확도 점수만. 비언어 결합은 Spring | 결정 |
| C29 | 팀원 7-7: 인용이 있어도 적절한 근거인지는 모름 | 문자열 검증만 코드로, 의미 적절성은 검증 세트로 사람이 확인(evidenceFlag와 원래 수준 기록) | 결정 |
| C30 | CS 점수에 `전달력.용어 정확성`(15% 안) + U1 정확성 + U2 키워드 → 용어 사용이 세 번 반영 | 확인 필요: CS에서는 전달력 하위능력을 두괄식·구조화 둘만 쓰는 안 | **확인 필요 (Q-R8)** |
| C31 | CS 보완 질문 뒤에 말한 키워드를 U2에 넣을지 규정 없음 | 메인 답변만(유도된 답 인플레이션 방지). 피드백에는 `lateMatched`로 표시 | 확인 필요 (Q-R5) |
| C32 | `personality.json _star_probes.no_experience` 문장에 평가자 메모(괄호)가 섞여 TTS로 읽힐 위험 | 질문 문장과 메모를 키로 분리(`no_experience_text`) | 확인 필요 (Q-R4) |
| C35 | Python 관례 snake_case / Spring Jackson 기본 camelCase | 통신은 camelCase, Python 내부는 snake_case(Pydantic alias) | 확인 필요 (Q-S3) |

## 2. Spring에 확인할 것 (Q-S)
| ID | 질문 | 기본안 |
|---|---|---|
| Q-S1 | STT·TTS(Azure)를 Python이 맡는가 | Python이 맡음(외부 AI 호출을 한 곳에 모으고, STT 용어 사전·사전 검사와 붙어 있음) |
| Q-S2 | PDF 텍스트 추출·URL 크롤링을 누가 하는가 | Spring(`extracted_text`, `extract_status`를 Spring이 관리). Python은 추출된 텍스트만 받음 |
| Q-S3 | 통신 JSON 필드 표기 | camelCase |
| Q-S4 | Spring `ApiResponse` 형식과 Python 오류를 어떻게 매핑할지 | Python은 01 13장 형식, Spring 어댑터가 ErrorCode 대역으로 변환 |
| Q-S5 | Python 담당 인원 | 1명 기준 일정(00 7장) |
| Q-S6 | 경험·인성 꼬리질문 행에 `answer_evaluations` 행을 만드는가 | 만들지 않음(판정은 메인 질문 행에 스레드 단위로). CS는 턴 판정을 각 행에 저장 |
| Q-S8 | 저장소 기획문서와 이슈 #48은 TTS를 OpenAI로 적음(C1은 Azure) | Azure 유지. 팀 확인과 #48 구현 주체 결정 필요 |
| Q-S9 | `accuracy_score`가 정수(Short)인데 Python 점수는 소수 둘째 자리 | Spring이 저장 방식을 정함 |
| Q-S10 | `rubric_version` 길이. 값이 50자를 넘음 | VARCHAR(100) |
| Q-S11 | CS 턴 판정이 시간 초과로 실패한 턴은 저장된 judgment가 없음 | 면접 종료 후 Spring이 `/cs/turn-evaluations`를 다시 불러 채운 뒤 `/cs/thread-feedbacks` 호출 |
| Q-S12 | Spring `HttpQuestionAnswerGenerator`(문제은행 답안 생성)에 대응하는 API가 없고 인증이 Bearer. 이 계획에서는 P1 별도 계획으로 제외 | 담당과 일정 결정. 맡는다면 요청·응답은 Spring 레코드를 따르고 인증은 한 방식으로 통일 |
| Q-S7 | 질문 생성·평가 호출의 타임아웃·동시성 | 질문 생성 60초, 스레드 평가 60초·동시 3개, 턴 10초 |

## 3. Spring·DB 선행 작업 (D)
| ID | 변경 | 이유 | DB 변경 계획에 있음? |
|---|---|---|---|
| D1 | `interview_questions.rubric_meta JSONB` | 목표 단위·준거, 근거 인용, 출처 서류, experienceRef, probeId·followUpType을 저장해 다음 요청에 다시 보냄(무상태) | 없음 → 추가 |
| D2 | `interview_questions.answer_precheck VARCHAR(20)` | 턴마다 사전 검사 결과를 저장해 최종 판정 요청에 다시 보냄 | 없음 → 추가 |
| D3 | `answer_evaluations.criteria_judgments JSONB`, `rubric_version` | 준거별 판정·근거·점수 재계산 | 있음 |
| D4 | `answer_evaluations.feedback_detail JSONB`, `similarity NUMERIC(5,4)` | 잘한 점·개선점·다시 답한다면 / CS 유사도 표시(기획 2-5) | 없음 → 추가 |
| D5 | 인성 은행 질문 ↔ 능력단위(U1~U4): `questions.rubric_unit_id VARCHAR(10)`(PERSONALITY면 필수, CHECK) 또는 인성 중분류를 능력단위로 등록 | 인성 질문 구성 규칙 "역량 단위가 겹치지 않게" | 없음 → 추가 |
| D6 | 모범답안 임베딩 테이블: `question_embeddings(question_id, embedding_model, dimension, embedding vector, content_hash, created_at)` | 기획 2-7 유사도(P0). ERD에 벡터 컬럼이 없음 | 없음 → 추가 |
| D7 | `document_competencies.kind` | 직무역량·핵심가치 구분 | 있음 |
| D8 | 사용자가 직접 입력한 핵심가치 저장 위치 | `document_competencies.documents_id`가 NOT NULL이라 서류 없는 직접 입력을 못 담음 | `interview_sessions.core_values`(text[])에 회차별로 저장. 최대 5개, 각 30자 (#143) |
| D9 | `interview_questions.depth SMALLINT` | CS 꼬리질문 깊이 | 있음 |
| D10 | `cs_question_bank.csv` 17건 검수 → APPROVED + `question_keywords` 분리 등록 | 출제 대상 | 있음 |
| D11 | 저장 직전 회차 상태 확인(CANCELLED면 Python 결과 버림) | 취소 후 늦게 온 결과 저장 방지 | Spring 로직 |

ERD 참고(Python 영향 없음, Spring 확인용): `interview_sessions.id2`·`pt_presentations.id22`·`answer_evaluations.id2`가 PK에 섞여 있음(DB 변경 계획에 있음), `interview.mode`와 `interview_sessions.run_mode`가 겹침, `interview_questions.gaze_score` 주석이 MediaPipe(기획 v2는 Azure Face), `answer_experience_fits`의 경험 ID 두 컬럼에 FK 표시 없음(주석은 SET NULL), 기획 2-7의 질문 항목 중 난이도·상위 질문·출처가 `questions`에 없음.

## 4. 기준 소유자에게 확인할 것 (Q-R)
| ID | 질문 | 기본안 |
|---|---|---|
| Q-R1 | 섹션 점수 집계 방식(C20) | 질문 점수 → 능력단위 평균 → 가중 합 |
| Q-R2 | 회피 0점과 기준미달 40점의 간격 (아래 5장 1번) | 현행 유지 + 회피 답변 피드백 문장에 "모를 때 아는 개념에서 출발해 말하는 법" 안내(화면 변경 없음) |
| Q-R3 | 경험면접 꼬리질문 템플릿 승인 (10_experience 4-4 초안) | 승인 전에는 꼬리질문 없음 |
| Q-R4 | JSON 키 추가 승인: `_version`, `_prompt_profile`, `_probe_templates`, `_followup_policy` 숫자 키, `values_question_count`, `no_experience_text` | 초안대로 |
| Q-R5 | CS 보완 질문 키워드를 U2에 넣을지(C31) | 메인만 |
| Q-R6 | CS 꼬리질문 정책 확정(C10), 유사도 기준값 | JSON 정책, 유사도 미사용(null) |
| Q-R7 | 인성 가치 질문 개수 규칙 | 4문항 이하 1개, 이상 2개 |
| Q-R8 | CS의 전달력 중복(C30) | 확인 전 현행 |
| Q-R9 | 앵커 확정 일정. 지금 네 파일 모두 확정 앵커가 0개라 판정 프롬프트에 예시가 하나도 없음 | 검증 세트 판정 때 나온 합의 예시로 유형별 최소 3개씩 확정 권장 |

## 4-1. 제품 결정 (Q-P)
| ID | 질문 | 기본안 |
|---|---|---|
| Q-P1 | 기존 화면에서 공기업(PUBLIC)을 고를 수 있는가 | 고를 수 있다. 경험면접·PT는 공기업 기준, CS·인성은 공기업 기준이 없어 사기업 기준으로 진행한다(`rubrics/loader.py`). 기준 파일이 없는 조합만 422 `TRACK_NOT_SUPPORTED` |
| Q-P2 | 작업별 LLM 모델 | 턴 점검·CS 턴 판정은 빠른 모델, 최종 판정은 상위 모델. `providers.py`에서 결정 |
| Q-P3 | 인성 면접이 성격 검사로 읽히지 않게 하기 | 화면 명칭은 그대로 두고, 피드백 문장에서 성향 단정 표현을 코드로 막음(30_personality 5장) |

## 4-2. 화면 변경 후보 (필요할 때만, 승인 후)
지금 계획은 아래를 화면 변경 없이 처리한다. 화면을 바꾸면 더 나아지는 항목이라, 프론트 담당 여유가 있거나 검증 결과 필요하다고 판단되면 사용자에게 묻고 진행한다. Python 쪽 데이터는 이미 응답에 들어 있어 추가 작업이 거의 없다.

| 후보 | 지금 방식(화면 변경 없음) | 화면을 바꾸면 | Python 응답 필드 |
|---|---|---|---|
| 회피 답변 표시 | 피드백 문장으로 안내 | 점수와 별도로 "답변 회피" 표시 → 0점의 이유가 분명해짐 (5장 1번) | `zeroReason` |
| 가정형 답변 포함 표시 | `notVerified` 문장 | "가정형 답변 포함" 표시 (5장 6번) | `criteria[].basis` |
| 측정 범위 | Spring 저장만 | 측정한 역량·못 한 역량 표시 → 다른 회차와 잘못 비교하는 것을 막음 (5장 2번) | `coverage` |
| 핵심가치 없음(U5 미측정) | `notVerified` 문장 | 결과 화면 안내 문구 | `unmeasurableUnits` |
| 인성 면접 명칭 | 그대로 | "컬쳐핏(행동) 면접" — 성격 검사로 오해 방지 (Q-P3) | — |
| 판정 근거 보기 | 없음 | 준거별 판정과 답변 인용 펼쳐 보기 → 피드백 신뢰도 | `criteria[].evidence` |

## 5. 평가 설계 검토 (심리측정 관점)

1. **회피 0점과 무응답 수준 40점의 간격.** 연속 점수 보간에서 모든 준거가 none이어도 40점인데, "모르겠습니다"는 0점이다. 지원자 입장에서는 정직하게 모른다고 말하는 것보다 아무 말이나 하는 것이 40점 더 유리하다. 연습 서비스에서 이 차이는 허세 답변을 부추길 수 있다. 0점을 유지한다면 화면은 그대로 두고, 피드백에서 "모를 때 아는 개념에서 추론해 말하는 방법"을 안내하는 편이 행동 변화에 낫다(Kluger & DeNisi의 과제 중심 피드백 원칙과 일치).
2. **꼬리질문 수에 따른 측정 기회 차이.** 구조화 면접의 핵심은 같은 자극과 같은 척도다. 경험면접은 질문 자체가 지원자 서류마다 달라서 고전적 구조화 면접보다 표준화가 낮고, 꼬리질문 0~2개 차이도 측정 기회를 바꾼다. 이번 설계는 미측정 제외와 가중치 재정규화로 불이익을 막고, `coverage`를 함께 보여 줘 다른 사람 점수와 직접 비교하지 않게 했다. 검증 때 `followUpCount`와 점수의 상관을 같이 본다. 상관이 크면 꼬리질문이 유도한 답이 점수를 부풀리고 있다는 신호다.
3. **후광 효과.** 한 호출이 여러 준거와 피드백을 같이 쓰므로 준거 간 판정이 서로 끌려갈 위험이 있다. 독립 판정 규칙, 질문별로 고정한 준거 순서 섞기, 근거 먼저 쓰는 필드 순서로 줄이고, 검증 때 순서를 바꾼 두 판정의 일치도로 크기를 잰다.
4. **LLM 판정자 편향.** 길이 편향은 프롬프트 규칙만으로 충분하지 않다. 같은 내용에 군더더기만 늘린 답변 쌍을 테스트 세트에 넣어 점수가 오르지 않는지 확인한다. 질문 생성과 판정에 같은 모델을 쓰면 자기 질문의 의도에 맞춰 후하게 볼 수 있으니, 검증 단계에서 판정 모델을 바꿔 비교해 볼 가치가 있다(`providers.py`로 바로 가능).
5. **신뢰도 검증 설계.** 유형별 20~30건은 신뢰구간이 넓어 "검증"보다 "조기 경보" 수준이다. ① 먼저 사람 2인 간 일치도를 재고(5단계 순서형이므로 가중 카파, `not_observed`는 따로 일치율), 이것이 낮으면 LLM 문제가 아니라 기준 문장 문제다. ② 합의값 대비 LLM 일치도, ③ 온도 0에서도 결과가 흔들리므로 5회 반복 등급 일치율, ④ 등급 분포 쏠림. 수치는 신뢰구간과 함께 보고한다.
6. **가정형 상한**은 과거 행동형 질문의 타당도가 직무 복잡도가 높을수록 상황형보다 유지된다는 근거(S6)와 맞고, 꾸며 내기 저항(S7)과도 맞다. 단 인성에서 가정형 질문 자체를 허용하면 같은 질문 세트 안에 두 측정 방식이 섞인다. 화면을 바꾸지 않는 대신, 판정 결과에 `basis`를 저장하고 피드백의 `notVerified`에 "가정형으로 답한 부분은 실제 경험보다 낮게 반영됩니다"를 코드가 넣는다.
7. **컬쳐핏 유사성 편향**(S27)은 U5를 행동 근거로만 판정하도록 이미 막혀 있다. 프롬프트에 `values_definition` 문장을 반드시 넣는다(30_personality 5장).
8. **CS 키워드 체크리스트**는 용어 나열을 보상할 수 있다. U3(원리 연결)가 이를 상쇄하지만, U2 가중치(0.25)가 U3(0.2)보다 크다는 점은 기준 소유자가 의도한 것인지 확인할 만하다. 유사도를 점수에서 뺀 결정은 타당하다(표면 형태 유사성은 정답성과 다름 — 기획 2-7이 이미 지적).

## 6. 위험과 대응
| 위험 | 영향 | 대응 |
|---|---|---|
| CS 턴 판정 지연(판정 + 꼬리 초안 한 호출) | 실전 모드 대기 | 턴 모델은 빠른 모델. 계속 느리면 턴 호출은 분기용(U1·키워드·초안)만, 정밀 판정은 `/cs/thread-feedbacks`로 옮기는 안(스키마 분리만 하면 됨) |
| Azure STT가 기구현 프론트의 녹음 형식을 받지 않거나 일괄 인식에서 구문 목록 미지원 | STT 품질 | T01 스파이크, ffmpeg 변환, SDK 연속 인식 |
| 두 LLM 제공자 스키마 호환 | 제공자 전환 시 실패 | 공통 부분집합 스키마 + 첫날 live 스모크 |
| 긴 서류 발췌 | 관련도 낮은 경험이 빠짐 | 직무역량·등록 경험으로 검색, 임베딩 실패 시 고르게 발췌 (#139) |
| 앵커 0개 | 판정 일관성 저하 | Q-R9 |
| 공기업 기준 파일이 배포에서 빠짐 | 공기업 경험면접·PT 불가 | 그 조합만 422 `TRACK_NOT_SUPPORTED`, Spring 기존 오류 처리 |

## 7. 추가로 필요한 자료
1. 공기업 평가 기준 파일(`exp_guide.json`, `pt_tasks.json`, 공기업 common·`공기업_PT.json`) — `exp_guide.json`·`pt_tasks.json`은 받음. 공기업 common은 따로 없이 사기업 공통 기준을 쓴다
2. Spring `ApiResponse`·`ErrorCode` 실제 코드(또는 예시 JSON) — Python 오류 매핑용
3. Azure Speech 리소스 리전, 쓸 목소리 1~2종 이름
4. 유형별 정답지(답변 20~30건 + 2인 판정) — T12 검증
5. 사용할 LLM·임베딩 모델 ID(기획 미정 항목)
6. 기구현 프론트엔드의 녹음 형식(MediaRecorder `mimeType`, 예: `audio/webm;codecs=opus`) — STT 입력 형식 확정용
7. 기존 결과 화면이 쓰는 필드 목록(또는 Spring 결과 API 응답 예시) — Python 응답이 화면에 필요한 값을 빠짐없이 채우는지 대조용

## 8. 확인 전까지 적용한 결정 (2026-12-01)
담당자가 다르게 정하면 그 결정을 따른다. 코드로 정할 수 없는 항목은 추천만 적는다.

| 항목 | 적용 또는 추천 |
|---|---|
| 작업별 모델 | 점수·질문 분석은 GPT-6 Sol과 Sonnet 5.5, 추출·점검·문장은 Haiku 5.5. `providers.py` |
| 온도 | 지금 모델이 받지 않아 `effort`로 대신한다. `_prompt_rules`의 온도 문장은 기준 소유자가 삭제 여부를 정한다 |
| 음성 제공자 | Azure 유지. 기획문서와 이슈 #48 수정 필요 |
| 메인 답변이 "경험 없음" | 다른 턴에 유효한 답이 없으면 0점이 아니라 평가 제외(`NOT_ASSESSABLE`). 한 회차에 허용할 횟수는 기준 소유자 확인 |
| CS 턴 판정이 8초를 넘을 때 | 실측 후 전달력 판정을 면접 뒤로 옮긴다 |
| CS 용어 중복(Q-R8) | 추천은 전달력에서 용어 정확성 제외. 척도 변경이라 확인 전에는 현행 |
| 문제은행 답안 생성(Q-S12) | AI 서버에 `POST /question-answers`로 구현. Spring 어댑터도 `X-Internal-Token`을 보낸다. 화면과 같이 확인 절차 없이 바로 공개하고, 첫 문단을 요약으로 쓴다. 인성은 답변 방향을 안내한다 |
| 모범답안 벡터 | `text-embedding-3-small`, 1536차원, 모델 이름 함께 저장 |
| 녹음 | 추천은 음성만 따로 녹음해 S3 업로드(프론트) |
| 공기업 선택 | 고를 수 있다. 경험면접·PT는 공기업 기준, CS·인성은 사기업 기준(Q-P1) |
