# 30. 인성(컬쳐핏) 면접 — P1

평가 기준: `rubrics/data/private/personality.json` (task `PERSONALITY-PRIVATE`), 공통 `common.json`.
P0(경험·CS)를 마친 뒤 구현한다. 경험면접의 턴 점검·스레드 판정 구조를 그대로 쓰고, 다른 점만 적는다.

## 1. 성격 검사가 아니라 행동 역량 면접이다
`personality.json`은 협업(U1), 오너십(U2), 학습(U3), 실패 대응(U4), 핵심가치 정합(U5)을 **과거 행동(STAR)** 으로 확인하는 행동사건 면접이다. 성향(내향·외향 등)을 추론하거나 감점하지 않는다(`_notes[1]`, `common.json _fairness[3]`). 프롬프트와 피드백 문장 어디에도 "성격이 ~하다"는 판단을 쓰지 않는다(→ 99 Q-P3).

## 2. 경험면접과 다른 점

| 항목 | 경험 | 인성 |
|---|---|---|
| 메인 질문 | LLM이 서류에서 생성 | 문제은행(`major=PERSONALITY`, 관리자 등록) 선택 + 핵심가치 질문 템플릿. **LLM 없음** |
| 서류 | 필수 | 선택. 핵심가치(CORE_VALUE)가 있으면 가치 질문 추가, 없으면 U5 미측정 |
| 턴 점검 기준 | 목표 준거 관찰 여부 | STAR 요소(S_T, A, R, L) 유무 (`_star_probes`) |
| 꼬리질문 문장 | `_probe_templates`(초안, 승인 필요) | `_star_probes` 문장(이미 JSON에 있음) |
| 경험 없음 | 다음 메인 | 가정형 질문 1회 허용 → 가정형 상한 적용 (`_star_probes.no_experience`) |
| 경험 적합도 | P1 | 없음 |

## 3. 질문 구성 — `POST /internal/v1/personality/question-sets`

### 3-1. 요청
```json
{
  "requestId": "uuid",
  "companyType": "PRIVATE",
  "questionCount": 5,
  "bankCandidates": [
    { "bankQuestionId": 301, "unitId": "U1", "text": "팀원과 의견이 달랐던 경험을 말씀해 주세요.", "hint": "..." }
  ],
  "coreValues": [
    { "coreValueId": 41, "name": "고객 집착", "sourceQuote": "우리는 고객에서 출발합니다" }
  ],
  "excludedBankQuestionIds": [301]
}
```
- `bankCandidates`: Spring이 APPROVED 인성 질문 전부를 보낸다(관리자만 등록하므로 수가 적음). 각 질문에 `unitId`(U1~U4)가 있어야 한다 — **현재 ERD에 연결 컬럼이 없다**(→ 99 3장 D5).
- `coreValues`: `document_competencies(kind=CORE_VALUE)` 또는 사용자가 직접 입력·수정한 값(`_question_rules.values_extract`: "사용자가 직접 입력·수정할 수 있게 한다"). 직접 입력이면 `coreValueId=null`, `sourceQuote=""`.
- `excludedBankQuestionIds`: 최근 회차에 낸 질문(선택). 다양성용.

### 3-2. 처리 (`question_planner.py`, 순수 함수 + 시드 고정 난수)
1. 가치 질문 수 `v`: 핵심가치가 없으면 0. 있으면 `_question_rules.values_question`의 "1~2개" — `questionCount ≤ 4`이면 1, 아니면 2, 단 핵심가치 개수 이하. (숫자 규칙을 JSON에 키로 추가: `"values_question_count": {"max_total_for_one": 4, "max": 2}` — 기준 소유자 승인)
2. 은행 질문 수 `b = questionCount - v`.
3. 은행 선택(`_question_rules.bank`: "역량 단위가 겹치지 않게"): 단위를 가중치 내림차순(U1, U2, U3, U4; 같으면 ID 순)으로 돌며 한 바퀴에 단위당 1개씩 고른다. 단위의 후보는 제외 목록을 뺀 것, 그 안에서 시드 고정 무작위(`seed = requestId 해시`). 모든 단위를 한 번씩 쓴 뒤에만 같은 단위를 다시 쓴다. 후보가 모자라면 제외 목록을 무시하고 다시 시도, 그래도 모자라면 `QUESTION_GENERATION_FAILED`("인성 문제은행 질문 부족").
4. 가치 질문: `values_question` 템플릿 `'저희가 중요하게 여기는 가치 중 {{ value }}에 맞게 행동했던 경험을 말씀해 주세요.'`에 가치 이름을 넣는다. 목표 단위 U5, 목표 준거 U5-C1·U5-C2.
5. 순서: 은행 질문 → 가치 질문(마지막).

### 3-3. 응답
```json
{
  "requestId": "uuid",
  "questions": [
    { "order": 1, "source": "BANK", "bankQuestionId": 301, "text": "...", "hint": "...",
      "targetUnitIds": ["U1"], "targetCriteriaIds": ["U1-C1","U1-C2","U1-C3"], "coreValueId": null, "intent": "협업과 갈등 조정: ..." },
    { "order": 5, "source": "GENERATED", "bankQuestionId": null, "text": "저희가 중요하게 여기는 가치 중 고객 집착에 맞게 ...",
      "hint": null, "targetUnitIds": ["U5"], "targetCriteriaIds": ["U5-C1","U5-C2"], "coreValueId": 41, "intent": "핵심가치 정합: ..." }
  ],
  "coverage": { "plannedUnits": ["U1","U2","U3","U4","U5"], "unmeasurableUnits": [] }
}
```
- 핵심가치가 없으면 `unmeasurableUnits: ["U5"]`. 화면 변경 없이 전달하려면, 최종 판정 피드백의 `notVerified`에 "공고에 핵심가치가 없어 가치 정합은 확인하지 않았습니다"를 코드가 넣는다.
- `intent`는 능력단위 정의에서 만든다(LLM 없음).

## 4. 턴 점검 — `POST /internal/v1/personality/turn-checks`

요청 형식은 경험면접 4-1과 같다. `askedProbeIds`에는 `STAR-A`, `SITUATIONAL` 같은 인성용 ID가 들어간다. `rubricMeta.targetCriteriaIds`는 받기만 하고 턴 점검에는 쓰지 않는다. 추가 필드: `situationalMode: bool` — 이 스레드에서 가정형 질문을 이미 냈는지.

LLM(`LLMTask.TURN_CHECK`, `PROMPT_ID="personality_turn_check"`) 스키마
```
{ "off_topic_reasoning": str, "off_topic": bool,
  "no_experience": bool,
  "star": { "S_T": {"evidence": str, "present": bool}, "A": {...}, "R": {...}, "L": {...} } }
```
- STAR 요소 정의는 프롬프트에 넣는다(S_T: 상황과 본인 역할, A: 본인이 직접 한 행동, R: 결과, L: 이후 달라진 점). "팀이 했다"는 A로 인정하지 않는다(`input_rules`의 "저희" 규칙).
- `present=true`인데 근거가 스레드 답변 원문에 없으면 `false`.

꼬리질문 정책 (`personality/probe_policy.py`)
| # | 조건 | 결과 |
|---|---|---|
| 1–2 | STT_NOISE | 경험면접과 같음 |
| 3 | EVASIVE / OFF_TOPIC | NEXT_MAIN |
| 4 | `followUpCount >= 2` | NEXT_MAIN (`_star_probes._note` "메인당 최대 2개") |
| 5 | NO_EXPERIENCE이고 `situationalMode == false` | FOLLOW_UP(SITUATIONAL, `_star_probes.no_experience` 문장) |
| 6 | `situationalMode == true` | NEXT_MAIN (가정형 답변에 "직접 한 행동" 같은 STAR 질문은 맞지 않음) |
| 7 | 빠진 STAR 요소를 A → R → S_T → L 순으로, 아직 안 물은 것 | FOLLOW_UP(PROBE, probeId=`STAR-{요소}`, `_star_probes[요소]` 문장) |
| 8 | 그 외 | NEXT_MAIN |

- 가정형 질문도 꼬리질문 2개 한도에 포함한다.
- `_star_probes.no_experience` 문장의 괄호 안 메모("가정형 답변으로 기록, situational_cap 적용 [S6]")는 지원자에게 읽어 주는 문장이 아니다. 로더가 괄호 부분을 잘라 질문 문장만 쓰거나, JSON에 `no_experience_text` 키로 분리한다(→ 99 C32).

## 5. 최종 판정 — `POST /internal/v1/personality/thread-evaluations`

경험면접 5장과 같은 흐름·응답 형식. 차이만:
- 프롬프트 맥락: `task.instruction`, `task.background`(`{{ values }}`를 핵심가치 이름 목록으로 렌더링, 비면 "없음"), `_question_rules.values_definition` 문장(유사성 편향 방지), `_notes` 전부.
- 수준 기준: `personality.json _level_guide`(U4 "장점 포장이나 남 탓은 none" 등).
- `basis`: 가정형 질문(SITUATIONAL) 뒤의 답변에서 나온 근거는 HYPOTHETICAL. 코드도 확인한다: 근거 인용이 SITUATIONAL 턴의 답변에서만 발견되면 LLM 값과 관계없이 HYPOTHETICAL로 바꾼다. 그다음 `situational_cap`(mostly) 적용.
- U5: 가치 질문 스레드에서만 판정. 핵심가치가 없으면 U5 질문이 없으므로 자동으로 미측정.
- 경험 적합도 없음.
- 피드백 검사: 경험면접 5-3의 점수·등급 표현 검사에 더해, 성향 단정 표현(`내향적`, `외향적`, `성격이`, `성향이`, `~한 사람`) 정규식을 검사한다. 걸리면 1회 재생성, 그래도 있으면 그 문장 삭제 + `warnings`.
- 프롬프트 ID `personality_thread_evaluation`.

## 6. 인성 테스트 목록
- 질문 구성: 핵심가치 0개 → 가치 질문 0개·`unmeasurableUnits=[U5]` / questionCount 4·가치 3개 → 가치 질문 1개 / 8개 → 가치 2개, 은행 6개가 U1~U4를 한 번씩 쓴 뒤 반복 / 같은 requestId → 같은 결과(시드) / 은행 부족 → 422 / 질문에 LLM 호출 0회
- 턴 점검: A 없음 → STAR-A, A·R 있고 S_T 없음 → STAR-S_T, 꼬리 2개 후 NEXT_MAIN, NO_EXPERIENCE → SITUATIONAL 1회, 가정형 모드에서 STAR 질문 안 나감, "저희 팀이 했습니다"만 → A 없음
- 최종 판정: SITUATIONAL 턴 근거만 있는 full → HYPOTHETICAL로 바뀌고 mostly 상한, U4 장점 포장 답변 앵커 초안이 판정에 쓰이지 않음(확정 앵커 없음 확인), 성향 표현("내향적이다")이 피드백에 들어가면 금지어 검사에 걸림
