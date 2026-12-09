# 10. 경험(프로젝트 심층) 면접 — P0

평가 기준: `rubrics/data/private/experience.json` (task `EXP-PRIVATE`), 공통 `common.json`.
공통 모듈은 `01_common.md`를 따른다. 이 문서는 경험면접에만 해당하는 내용이다.

## 1. 한눈에 보기

| 단계 | 엔드포인트 | LLM | 점수 |
|---|---|---|---|
| 서류 등록 시 | `/competency-extractions` | ✅ 1회 | — |
| 카메라 점검 중 | `/experience/question-sets` | ✅ 1회(+재생성 최대 2회) | — |
| 답변마다 | `/transcriptions` → `/experience/turn-checks` | ✅ 사전 검사 통과 시 1회 | 없음 |
| 면접 종료 후, 메인 질문마다 | `/experience/thread-evaluations` | ✅ 1회 | 질문 점수 |
| 섹션 집계 | `/section-scores` | — | 유형 점수 |
| (P1) 메인 질문마다 | `/experience/experience-fits` | ✅ 1회 | 점수에 넣지 않음 |

- 턴 점검은 꼬리질문을 고르기 위한 중간 분석이다. 점수를 만들지 않고, 그 결과를 최종 판정에 쓰지 않는다. 최종 판정은 면접 종료 후 메인 질문 단위 대화 묶음으로 1회(`experience.json _notes[0]`).
- 트랙: PRIVATE와 PUBLIC. PUBLIC은 `exp_guide.json`(직무별 NCS 능력단위·평가 기준)을 쓴다. 주 질문은 사기업 생성기가 서류로 만들고 목표만 NCS 능력단위로 바꾸며, 은행의 주 질문은 쓰지 않는다(`rubrics/public_experience.py`).

## 2. 직무역량·핵심가치 추출 — `POST /internal/v1/competency-extractions`

경험면접과 인성면접(핵심가치)이 같이 쓴다. Spring이 JD 서류의 텍스트 추출이 끝나면(`extract_status=SUCCESS`) 비동기로 호출하고 `documents.competency_status`를 관리한다.

요청
```json
{
  "requestId": "uuid",
  "companyType": "PRIVATE",
  "documents": [
    { "documentId": 12, "docType": "JOB_DESCRIPTION", "title": "OO사 백엔드 신입 공고", "text": "..." }
  ],
  "maxJobSkills": 8,
  "maxCoreValues": 5
}
```
응답
```json
{
  "requestId": "uuid",
  "jobSkills": [
    { "name": "대용량 트래픽 처리", "description": "...", "sourceDocumentId": 12, "sourceQuote": "일 1천만 건 이상의 트래픽을 처리하는 ...", "sortOrder": 1 }
  ],
  "coreValues": [
    { "name": "고객 집착", "description": "...", "sourceDocumentId": 12, "sourceQuote": "우리는 고객에서 출발합니다", "sortOrder": 1 }
  ],
  "dropped": [ { "kind": "JOB_SKILL", "name": "...", "reason": "QUOTE_NOT_FOUND" } ],
  "llm": { "...": "..." }
}
```
처리
1. `text`가 비었거나 공백뿐이면 `DOCUMENT_TEXT_UNAVAILABLE`. 크롤링 실패 서류를 정상 분석한 것처럼 처리하지 않는다.
2. 프롬프트(`prompts/documents.py`, `PROMPT_ID="competency_extraction"`): JD에 **적힌** 요구 역량만, 중요도 순, 각 항목에 원문 문장 인용. 핵심가치는 `personality.json _question_rules.values_extract` 문장을 그대로 규칙으로 넣는다("공고 원문에 있는 인재상·핵심가치 문장만 인용, 없으면 빈 목록, 추측 금지").
3. 스키마: `{reasoning, job_skills: [{name, description, source_document_id(enum 요청 ID), source_quote}], core_values: [...]}`.
4. 코드 검증: `source_quote`가 **그 문서** 원문에 있는지(`evidence_found`, 대상 문서 하나). 없으면 버리고 `dropped`에 기록. 이름 중복(정규화 후 동일) 제거. 개수 상한 자르기.
5. Spring 저장: `document_competencies(kind=JOB_SKILL|CORE_VALUE, name, description, evidence=sourceQuote, sort_order)`.

## 3. 메인 질문 생성 — `POST /internal/v1/experience/question-sets`

### 3-1. 요청·응답
요청
```json
{
  "requestId": "uuid",
  "companyType": "PRIVATE",
  "questionCount": 5,
  "documents": [
    { "documentId": 11, "docType": "COVER_LETTER", "title": "자소서", "text": "..." },
    { "documentId": 13, "docType": "PORTFOLIO", "title": "포트폴리오", "text": "..." },
    { "documentId": 12, "docType": "JOB_DESCRIPTION", "title": "공고", "text": "..." }
  ],
  "competencies": [
    { "competencyId": 31, "name": "대용량 트래픽 처리", "description": "...", "evidence": "..." }
  ],
  "experiences": [
    { "experienceId": 7, "title": "캡스톤 주문 API 성능 개선", "activityType": "PROJECT",
      "organizationName": "...", "myPosition": "...", "details": [ { "keyword": ["..."], "content": "...", "performance": "..." } ] }
  ]
}
```
- `competencies`는 `kind=JOB_SKILL`만. 없으면 빈 배열(JD 없는 서류 그룹).
- `experiences`는 선택(P1 경험 적합도와 함께 쓰임). 비어도 된다.
- Spring 질문 생성 클라이언트는 본인의 최근 등록 경험을 최대 10개 보낸다. DB에서 ID를 먼저 제한하고 선택한 경험·상세만 읽는다.
- 경험당 제목·활동 유형·기관·역할·키워드·내용·성과를 합쳐 1,500자, 전체 최대 15,000자(자바 문자열 길이 기준)만 전달한다. 메타데이터를 먼저, 상세는 등록 순서로 앞부분을 사용한다. 이모지의 서로게이트 쌍 중간은 자르지 않고 저장한 원본은 변경하지 않는다. (#136 리뷰 반영)
- 검증: `questionCount` 3~8, 문서 ID 중복 없음, COVER_LETTER나 PORTFOLIO 중 텍스트가 있는 문서가 하나 이상(없으면 `DOCUMENT_TEXT_UNAVAILABLE`).

응답
```json
{
  "requestId": "uuid",
  "questions": [
    {
      "order": 1,
      "text": "주문 조회 API 응답 시간을 줄였다고 쓰셨는데, 그때 느려진 원인을 어떻게 찾으셨는지 말씀해 주세요.",
      "targetUnitIds": ["U2"],
      "targetCriteriaIds": ["U2-C1", "U2-C2", "U2-C3"],
      "competencyId": 31,
      "sourceDocumentId": 11,
      "sourceQuote": "주문 조회 API 응답 시간을 3초에서 0.4초로 줄였습니다",
      "experienceRef": "캡스톤 주문 API",
      "claimType": "TECHNICAL",
      "intent": "성능 문제를 관찰 가능한 현상으로 정의하고 원인을 검증했는지 확인",
      "hint": "문제를 처음 알아챈 지표, 원인을 확인한 방법, 개선 효과를 순서대로 말해 보세요."
    }
  ],
  "warnings": ["DOCUMENT_EXCERPTED:13"],
  "attempts": 1,
  "llm": { "...": "..." }
}
```
Spring 저장: `interview_questions(source=GENERATED, question_text=text, intent, hint, competency_id)` + `rubric_meta JSONB = {targetUnitIds, targetCriteriaIds, sourceDocumentId, sourceQuote, experienceRef, claimType}`. 이후 턴 점검·최종 판정 요청에 `rubric_meta`를 그대로 다시 보낸다.

### 3-2. 프롬프트 구성 (`prompts/experience.py`, `PROMPT_ID="exp_question_generation"`)
순서
1. `persona(profile, purpose=질문 생성 목적, judging=False)`
2. `input_rules(tags=["document","experience"], ...)`
3. 지원 직무 맥락: `task.instruction`, `task.background`
4. 능력단위 정의 + 준거 (`UNIT_CRITERIA_BLOCK`, 전 단위) — 질문마다 목표를 고르게 하기 위함
5. 직무역량 목록(ID와 함께)
6. 서류: `<document id="11" type="COVER_LETTER">…</document>` (문서당 최대 15,000자. 넘으면 발췌해 넣고 `warnings`에 `DOCUMENT_EXCERPTED:{id}`를 기록한다 — 3-2-1)
7. 등록 경험: `<experience id="7">…</experience>`
8. 질문 규칙: `experience.json _question_rules`의 `claim_routing, past_behavior_first, evidence, diversity, coverage, fallback, forbidden, hint` 문장 전부 + `QUESTION_COMMON_RULES`
9. 출력 지시: **`questionCount + 2`개 후보**를 만들게 한다(검증 탈락 대비, 재생성 호출을 줄이기 위함). TTS로 읽으므로 두 문장 이내, 100자 내외.

### 3-2-1. 긴 서류 발췌 (#139, `services/experience/document_excerpts.py`)
- 15,000자(`EXP_DOCUMENT_MAX_CHARS`) 이하 서류는 그대로 넣는다. 넘는 서류만 발췌한다.
- 조각: 빈 줄로 나눈 문단을 1,000자 안팎으로 묶는다. 긴 문단은 문장에서, 긴 문장은 1,000자에서 자른다.
- 검색: 직무역량(이름·설명·공고 원문)과 등록 경험 제목을 검색어로, 조각마다 가장 가까운 검색어와의 코사인 유사도를 점수로 쓴다. 점수 순으로 한도까지 채운 뒤 원래 순서로 되돌리고, 빠진 곳은 `…` 줄로 잇는다.
- 검색어가 없거나 임베딩이 실패하면 서류 전체에서 같은 간격으로 고른다. 질문 생성은 멈추지 않는다.
- 긴 서류가 여럿이면 검색어는 한 번만 넣고, 모든 서류의 조각을 함께 임베딩한다(200조각씩 나눈 요청은 동시에 보낸다). 발췌 단계 전체는 `EMBEDDING_TIMEOUT_S` 안에 끝내고, 넘으면 임베딩 실패와 같이 고르게 고른다. 서류마다 차례로 임베딩하면 임베딩이 느릴 때 시간 초과를 서류 수만큼 기다려, 질문 생성(60초 상한) 시간이 모자라 실패하기 때문이다. (#159 리뷰)
- 조각과 벡터는 저장하지 않고 요청마다 만든다(이 서버는 DB에 연결하지 않는다). 같은 서류로 다시 연습하면 다시 임베딩한다.
- 근거 인용(`source_quote`) 검사는 발췌문이 아니라 서류 원문 전체로 한다.

### 3-3. 스키마 (`exp_question_candidates`)
```
{
  "reasoning": str,                                   # 배분 계획 (200자)
  "candidates": [ {
     "text": str,
     "target_unit_ids": [enum(U1..U5)],
     "target_criteria_ids": [enum(모든 준거 ID)],
     "competency_id": enum([요청 competencyId 문자열들] + ["NONE"]),
     "source_document_id": enum([COVER_LETTER·PORTFOLIO 문서 ID 문자열들]),
     "source_quote": str,
     "experience_ref": str,                           # 같은 경험을 묶는 짧은 이름
     "claim_type": enum(TECHNICAL, COLLABORATION),
     "tech_keywords": [str],                          # 중복 검사용
     "intent": str,
     "hint": str
  } ]
}
```
- ID를 enum으로 고정해 존재하지 않는 ID가 나오지 않게 한다. JD는 `source_document_id` 후보에서 뺀다 — 질문의 근거는 지원자 본인의 경험 서류여야 한다.

### 3-4. 코드 검증과 선택 (`question_validator.py`, 순수 함수)
후보마다 검사하고, 탈락 사유를 남긴다.

| 검사 | 기준 | 탈락 사유 코드 |
|---|---|---|
| 목표 단위 | 1~2개, 첫 번째가 주 단위 | BAD_UNITS |
| 목표 준거 | 1개 이상, 모두 목표 단위 소속. JD·직무역량이 없으면 `U1-C4` 제거 후 재검사 | BAD_CRITERIA |
| 인용 | `source_quote`가 **그 문서** 원문에 있음(정규화 후 10자 이상) | QUOTE_NOT_FOUND |
| 길이 | 150자 이하 | TOO_LONG |
| 블라인드 | 질문에 `profile.blind_items` 관련 표현(학교명 질문, 나이, 결혼, 가족 등 정규식 목록) 없음 | BLIND_ITEM |
| 금지 형태 | 정의 묻는 지식 질문("~란 무엇인가요", "~의 차이를 설명") 정규식 | FORBIDDEN_FORM |
| 표면 중복 | 이미 고른 질문과 문자 2-gram Jaccard ≥ 0.6 | DUPLICATE |

선택 알고리즘 (통과한 후보, LLM 순서 유지)
1. 같은 `experience_ref` 최대 2개(`diversity`).
2. `tech_keywords`가 이미 고른 질문과 겹치면 건너뜀(정규화 후 비교).
3. `competency_id`는 아직 안 쓴 역량을 먼저(`coverage`). 모든 역량을 쓴 뒤에는 중복 허용.
4. 주 단위가 U2인 질문이 최소 1개(`coverage`). 마지막 슬롯까지 U2가 없으면 U2 후보로 교체.
5. `questionCount`개를 채우면 종료.

부족하면 **부족한 개수만** 재생성한다(이미 고른 질문과 탈락 사유를 프롬프트에 넣어 피하게 함). 재생성은 최대 2회(`_question_rules.evidence`). 그래도 부족하면 `QUESTION_GENERATION_FAILED` + 탈락 사유 요약. 검증에 실패한 질문을 정상 질문으로 반환하지 않는다.

P1: 의미 기반 중복 검사(임베딩 코사인 ≥ 0.9이면 중복)를 표면 중복 검사 뒤에 추가.

## 4. 턴 점검 — `POST /internal/v1/experience/turn-checks`

### 4-1. 요청·응답
요청
```json
{
  "requestId": "uuid",
  "companyType": "PRIVATE",
  "mainQuestion": {
    "questionId": 101,
    "text": "...",
    "intent": "...",
    "rubricMeta": { "targetUnitIds": ["U2"], "targetCriteriaIds": ["U2-C1","U2-C2","U2-C3"], "sourceQuote": "..." }
  },
  "currentTurn": { "questionId": 104, "kind": "FOLLOW_UP", "text": "원인을 어떻게 확인하셨나요?", "probeId": "U2-C2", "answerText": "STT 원문" },
  "previousTurns": [
    { "questionId": 101, "kind": "MAIN", "text": "...", "probeId": null, "answerText": "..." }
  ],
  "followUpCount": 1,
  "sttRetryCount": 0,
  "askedProbeIds": ["U2-C2"]
}
```
- `previousTurns`는 **같은 메인 질문 스레드만**. 다른 메인 질문의 답변을 섞지 않는다(요청 검증: 모든 턴이 같은 스레드 — Spring이 보장, Python은 `mainQuestion.questionId`와 첫 턴 ID 일치만 확인).
- `followUpCount`: 이 스레드에서 이미 나간 꼬리질문 수(현재 턴이 꼬리질문이면 그것 포함). STT 재요청은 세지 않는다.

응답
```json
{
  "requestId": "uuid",
  "precheck": "VALID",
  "observations": [
    { "criterionId": "U2-C1", "observed": true, "evidence": "p95가 3초까지 늘어서", "evidenceFlag": null },
    { "criterionId": "U2-C3", "observed": false, "evidence": "", "evidenceFlag": null }
  ],
  "missingCriteriaIds": ["U2-C3"],
  "recommendedAction": "FOLLOW_UP",
  "followUp": { "type": "PROBE", "probeId": "U2-C3", "targetCriterionId": "U2-C3", "text": "해결된 것을 어떻게 확인하셨나요?" },
  "llm": { "...": "..." }
}
```
- `followUp`은 `recommendedAction == FOLLOW_UP`일 때만 있다. 실전 모드면 Spring이 바로 출제, 연습 모드면 "꼬리질문 / 다음 질문" 선택지로 보여 준다.
- 사전 검사에 걸리면 LLM을 부르지 않고 `observations: []`, `llm: null`.

### 4-2. 처리
1. 현재 턴 답변을 `normalize_terms` → `precheck(kind=currentTurn.kind)`.
2. VALID면 LLM 호출(`LLMTask.TURN_CHECK`, `PROMPT_ID="exp_turn_check"`):
   - 입력: persona(judging=False, "점수를 매기지 않는다, 애매하면 관찰 안 됨으로") + input_rules + 목표 준거 문장(목표 준거만) + 스레드 대화(`<answer>` 태그) 
   - 스키마 `exp_turn_check`:
     ```
     { "off_topic_reasoning": str, "off_topic": bool,
       "no_experience": bool, "hypothetical_only": bool,
       "criteria": { "<목표 준거 ID>": { "evidence": str, "observed": bool } } }
     ```
   - "스레드 전체에서 지금까지 드러났는가"를 묻는다(현재 답변만이 아님).
3. `observed=true`인데 `evidence`가 비었거나 스레드 답변 원문에 없으면 `observed=false`, `evidenceFlag` 기록(턴 점검은 보수적으로 → 한 번 더 물어볼 기회).
4. LLM이 `off_topic=true`면 `precheck=OFF_TOPIC`, `no_experience=true`면 `NO_EXPERIENCE`.
5. 꼬리질문 정책(4-3)으로 행동 결정.

### 4-3. 꼬리질문 정책 (`probe_policy.py`, 순수 함수)

```python
def decide(precheck, check: TurnCheck | None, follow_up_count, stt_retry_count,
           asked_probe_ids, target_criteria_ids, cfg: ProbeConfig) -> Decision
```
위에서부터 처음 맞는 줄을 적용한다.

| # | 조건 | 결과 |
|---|---|---|
| 1 | STT_NOISE, `stt_retry_count < 1` | RETRY_STT |
| 2 | STT_NOISE, 재요청 이미 함 | NEXT_MAIN |
| 3 | EVASIVE / OFF_TOPIC / NO_EXPERIENCE | NEXT_MAIN |
| 4 | `follow_up_count >= max_per_main`(2) | NEXT_MAIN |
| 5 | `hypothetical_only` and `HYPOTHETICAL` 미사용 | FOLLOW_UP(PROBE, probeId=`HYPOTHETICAL`) |
| 6 | 미관찰 목표 준거 중 아직 안 물은 것이 있음 | 우선순위가 가장 높은 준거의 템플릿으로 FOLLOW_UP |
| 7 | 그 외 | NEXT_MAIN |

- 우선순위: `_probe_rules.selection`의 단위 순서 U2 → U1 → U4 → U3 → U5, 같은 단위 안에서는 JSON의 준거 순서. (목표 단위가 1~2개이므로 단위 순서는 두 단위 사이의 우선만 정한다 → 99 C27)
- `max_per_main = 2`는 `_probe_rules.selection`의 "메인당 최대 2개"에서 읽는다. 프로토타입 `max_probes` 기본값 3은 쓰지 않는다.
- 이미 관찰된 준거는 다시 묻지 않는다. 같은 probeId를 두 번 쓰지 않는다.
- 꼬리질문의 꼬리질문이어도 횟수는 최초 메인 질문 기준으로 센다(Spring의 `main_question_id`가 루트 메인을 가리킴).

### 4-4. 꼬리질문 템플릿 — 설정 누락 (기준 소유자 승인 필요)
`experience.json`에는 `_probe_rules`의 원칙만 있고 **실제 질문 문장이 없다.** OPM 원칙대로 질문은 미리 정해 둬야 하므로 LLM으로 즉석 생성하지 않는다. `experience.json`에 `_probe_templates` 키를 추가하고, 확정 전에는 `_draft` 아래 둔다. 코드는 `_probe_templates`의 확정 항목만 읽는다. 확정 템플릿이 하나도 없으면 4-3의 6번은 항상 건너뛴다(=꼬리질문 없이 진행). 아래는 검토용 초안이다.

```json
"_probe_templates": {
  "_note": "준거별 중립 사실 확인 질문. 답을 암시하지 않는다(_probe_rules.neutral). 확정되면 _draft에서 위로 옮긴다",
  "_draft": {
    "U1-C1": "그 기술을 선택한 이유를 당시 상황과 함께 말씀해 주시겠어요?",
    "U1-C2": "그 선택을 하기 전에 함께 검토한 다른 방법이 있었나요?",
    "U1-C3": "그 기술을 쓰면서 아쉬웠던 점은 무엇이었나요?",
    "U1-C4": "이 경험이 지원하신 직무의 업무와 어떻게 이어진다고 보시나요?",
    "U2-C1": "문제가 있다는 것을 처음에 어떻게 알게 되셨나요?",
    "U2-C2": "원인을 어떻게 확인하셨나요?",
    "U2-C3": "해결된 것을 어떻게 확인하셨나요?",
    "U2-C4": "같은 문제가 다시 생기지 않도록 한 일이 있었나요?",
    "U2-C5": "개발하면서 미리 대비해 둔 위험 요소가 있었나요?",
    "U3-C1": "요청 하나가 들어오면 시스템 안에서 어떤 순서로 처리되나요?",
    "U3-C2": "핵심 데이터 구조나 API를 그렇게 설계한 이유는 무엇인가요?",
    "U3-C3": "외부 시스템 호출이 실패하면 어떻게 처리되도록 만드셨나요?",
    "U4-C1": "그 작업에서 본인이 직접 맡은 부분은 어디까지였나요?",
    "U4-C2": "누가 시키지 않았는데 직접 제안하거나 시작한 일이 있었나요?",
    "U4-C3": "팀원들과는 작업을 어떻게 나누고 검토하셨나요?",
    "U5-C1": "결과를 숫자나 확인할 수 있는 근거로 말씀해 주실 수 있나요?",
    "U5-C2": "다시 한다면 무엇을 다르게 하시겠어요?",
    "HYPOTHETICAL": "말씀하신 방법을 실제로 적용해 보신 적이 있다면, 그때 상황을 구체적으로 말씀해 주시겠어요?"
  }
}
```

## 5. 최종 판정 — `POST /internal/v1/experience/thread-evaluations`

메인 질문 1개 스레드씩 호출한다. Spring은 `answer_evaluations.status`를 메인 질문 행 기준으로 PENDING → RUNNING → DONE/FAILED로 관리하고, 실패한 스레드만 다시 호출한다.

### 5-1. 요청
```json
{
  "requestId": "uuid",
  "companyType": "PRIVATE",
  "hasJobDescription": true,
  "thread": {
    "mainQuestionId": 101,
    "text": "...", "intent": "...",
    "rubricMeta": { "targetUnitIds": ["U2"], "targetCriteriaIds": ["U2-C1","U2-C2","U2-C3"] },
    "competency": { "name": "대용량 트래픽 처리", "description": "..." },
    "turns": [
      { "questionId": 101, "kind": "MAIN", "text": "...", "answerText": "...", "precheck": "VALID", "probeId": null },
      { "questionId": 104, "kind": "FOLLOW_UP", "text": "...", "answerText": "...", "precheck": "VALID", "probeId": "U2-C2" }
    ]
  }
}
```

### 5-2. 처리
1. 메인 턴의 `precheck`가 EVASIVE면 LLM 없이 0점 결과 반환(`zeroReason=EVASIVE`). 피드백은 템플릿: `_feedback_rules[3]` 형식 "이 질문은 {intent}을(를) 보여 줄 기회였습니다. …" + 질문 의도. (`josa()` 사용)
2. STT_NOISE로 끝난 턴(재답변도 실패)은 대화에서 빼고, 메인 턴이 그렇게 빠지면 `NOT_ASSESSABLE`.
3. LLM 호출(`LLMTask.THREAD_EVALUATION`, `PROMPT_ID="exp_thread_evaluation"`). 프롬프트 순서:
   1. `persona(judging=True)` + "경험면접은 과거 실제 행동을 본다" 맥락
   2. `input_rules(["answer"])` + "서류에 우수한 경험이 적혀 있어도 이 대화의 답변만 근거로 판정" 규칙(서류는 프롬프트에 넣지 않는다)
   3. `observed_scale()` — 5개 수준. `none`과 `not_observed` 구분 문장 필수
   4. 확정 앵커(현재 비어 있어 생략됨)
   5. 목표 능력단위별 `UNIT_CRITERIA_BLOCK` + `LEVEL_GUIDE_BLOCK` (준거 순서는 `shuffled_unit(seed=질문ID 기반)`)
   6. 전달력 `BASIC_COMPETENCY_BLOCK`
   7. 대화(`<answer>` 태그)
   8. 판정 절차: ① 메인 답변이 동문서답인지(off_topic) ② 준거별 evidence → reasoning → basis → observed, `INDEPENDENCE_RULE`, 팀 성과만이면 partial 상한, 계획·가정은 basis=HYPOTHETICAL ③ 전달력 하위능력 ④ 블라인드 감지 ⑤ 피드백(`FEEDBACK_COMMON_RULES` + `_feedback_rules`)
4. 스키마 `exp_thread_evaluation` (목표 단위에 따라 생성):
   ```
   { "off_topic_reasoning": str, "off_topic": bool,
     "criteria": { "<목표 단위의 모든 준거 ID>": { "evidence": str, "reasoning": str,
                    "basis": enum(ACTUAL, HYPOTHETICAL), "observed": enum(full, mostly, partial, none, not_observed) } },
     "delivery": { "head_first": {evidence, reasoning, level: enum(상, 중, 하, none, not_observed)},
                   "structure": {...}, "terminology": {...} },
     "blind_violations": [str],
     "feedback": { "summary": str, "strengths": [str], "improvements": [str], "question_intent": str,
                   "better_answer_direction": str, "study_keywords": [str], "not_verified": [str] } }
   ```
   - 목표 준거만이 아니라 **목표 단위의 모든 준거**를 판정한다. 대화에 나오지 않은 준거는 `not_observed`.
   - 전달력 하위능력 이름(두괄식 응답·구조화·용어 정확성)은 영문 키로 바꿔 스키마에 넣고 코드에서 원래 이름으로 되돌린다(속성 이름에 한글을 쓰지 않아 두 제공자 호환성 위험을 줄임).
5. 후처리(01 10-2): 근거 검증·한 단계 하향 → 가정형 상한(mostly) → `hasJobDescription=false`면 `U1-C4`를 `not_observed`로 강제 → `off_topic=true`면 0점 규칙.
6. 점수(01 10-3): 질문 점수.

### 5-3. 응답
```json
{
  "requestId": "uuid",
  "mainQuestionId": 101,
  "status": "DONE",
  "criteria": [
    { "criterionId": "U2-C1", "unitId": "U2", "observed": "mostly", "originalObserved": "full",
      "basis": "ACTUAL", "evidence": "...", "evidenceFlag": "not_in_source", "reasoning": "..." }
  ],
  "delivery": [ { "name": "두괄식 응답", "level": "중", "originalLevel": "중", "evidence": "...", "evidenceFlag": null } ],
  "scores": {
    "units": [ { "unitId": "U2", "ratio": 0.6, "level": "보통", "points": 75.0, "measuredCriteria": 3, "totalCriteria": 5 } ],
    "jobScore": 75.0, "basicScore": 70.0, "totalScore": 74.25, "partial": false, "zeroReason": null
  },
  "feedback": { "summary": "...", "strengths": [], "improvements": [], "questionIntent": "...",
                "betterAnswerDirection": "...", "studyKeywords": [], "notVerified": [] },
  "blindViolations": [],
  "llm": { "...": "..." }
}
```
Spring 저장(메인 질문 행의 `answer_evaluations`): `accuracy_score = round(totalScore)`, `overall_comment = summary`, `interviewer_tip = questionIntent`, `study_keywords`, `criteria_judgments = {criteria, delivery, scores}`, `feedback_detail = 나머지 feedback`, `llm_model`, `prompt_version`, `rubric_version`. 꼬리질문 행에는 평가 행을 만들지 않는다(→ 99 Q-S6).

피드백 문장에 점수 숫자·등급 표현이 들어가면 안 된다. 코드 검사: `feedback` 전체에서 `\d+\s*점`, 등급 단어(탁월·우수·보통·미흡·기준미달)를 찾으면 1회 재생성, 그래도 있으면 해당 문장 삭제 후 `warnings`에 기록.

## 6. 경험 적합도 — `POST /internal/v1/experience/experience-fits` (P1)

규칙: `experience.json _experience_fit_rules`. 등록 경험이 있을 때만 호출. 점수에 넣지 않는다.

요청: `{requestId, companyType, thread(5-1과 같음), experiences: [{experienceId, title, activityType, organizationName, myPosition, details}]}`

처리
1. LLM(`LLMTask.EXPERIENCE_FIT`) 스키마:
   ```
   { "used_experience_reasoning": str, "used_experience_id": enum([경험 ID들] + ["NONE"]),
     "used_answer_quote": str,
     "fit_level": enum(GOOD, FAIR, POOR),
     "recommended_experience_id": enum([경험 ID들] + ["NONE"]),
     "recommended_experience_quote": str,
     "fit_comment": str, "mismatch_comment": str }
   ```
   판정 근거는 **실제 답변**과 **등록 경험 원문**이다. 서류(자소서)는 넣지 않는다.
2. 코드 검증 (`_experience_fit_rules.code_check` 확장)
   - ID가 요청 목록에 없으면 NONE.
   - `used_answer_quote`가 답변 원문에 없으면 `used_experience_id = NONE`(답변과 등록 경험을 확실히 연결 못 하면 미확인).
   - `recommended_experience_quote`가 **그 추천 경험의 텍스트**에 없으면 추천 취소.
   - 추천 = 사용 경험이면 추천 취소(ERD CHECK와 같음).
   - 피드백 문장 검사는 5-3과 같음. "거짓"·"허위" 같은 단정 표현 금지 검사.
3. 응답 → Spring이 `answer_experience_fits`에 저장(`used_experience_id`, `recommended_experience_id`는 NONE이면 NULL).

구현(#140, 2026-12-03, `services/experience/experience_fit.py`)
- 응답: `{requestId, mainQuestionId, usedExperienceId, fitLevel, recommendedExperienceId, fitComment, mismatchComment, warnings, llm}`. 예시는 `docs/api-examples/experience-fits/ok.json`.
- 사용 경험을 확인하지 못하면 `fitLevel`도 null이고 `mismatchComment`는 빈 문자열이다(비교할 경험이 없다).
- 추천을 코드가 취소하면 `fitComment`도 비운다. 코멘트가 취소된 경험을 권할 수 있기 때문이다. 경고는 `USED_QUOTE_NOT_FOUND`, `RECOMMENDED_QUOTE_NOT_FOUND`, `RECOMMENDED_IS_USED`.
- 코멘트에서 점수·등급 표현과 "거짓·허위·속였·지어낸·부풀린"이 든 문장을 지운다. 재생성은 하지 않는다.
- 사기업만 판정한다(`_experience_fit_rules`가 사기업 기준에만 있다). 공기업은 400.
- Spring은 스레드 판정이 `DONE`인 메인 질문만 부르고, 실패해도 다시 시도하지 않는다.

## 7. 경험면접 테스트 목록
- 역량 추출: JD에 없는 인용 → dropped, 빈 텍스트 → 422, 핵심가치 없는 공고 → `coreValues: []`
- 질문 생성(가짜 LLM): 후보 7개 중 2개 인용 불일치 → 5개 반환 / 3개 탈락 → 부족분만 재생성 / 2회 후에도 부족 → 422
- JD 문서를 `source_document_id`로 쓴 후보 → 스키마 enum에서 막힘(스키마 생성 테스트)
- 다른 서류에만 있는 인용 → QUOTE_NOT_FOUND
- 같은 경험 3번째 질문 탈락, U2 최소 1개 보장, 역량 고르게 배분
- JD 없을 때 U1-C4가 목표에서 제거됨
- 턴 점검: 사전 검사 EVASIVE면 LLM 호출 0회, STT_NOISE 1회 RETRY_STT 후 NEXT_MAIN, 꼬리질문 2개 뒤 NEXT_MAIN, 이미 관찰된 준거 재질문 없음, 원문에 없는 evidence는 미관찰 처리, 확정 템플릿 없으면 FOLLOW_UP 안 나감
- 턴 점검 응답에 점수 필드가 없음(스키마 테스트)
- 최종 판정: 메인 EVASIVE → LLM 0회, 0점 / off_topic → 0점 / 모든 준거 not_observed → NOT_ASSESSABLE / HYPOTHETICAL full → mostly / 근거 없는 full → mostly / 다른 메인 질문 답변이 대화에 섞이지 않음
- 피드백에 "85점", "우수" 포함 시 재생성 경로
- 경험 적합도(P1): 요청에 없는 경험 ID → NULL, 추천 근거 인용이 다른 경험에만 있음 → 추천 취소, 추천=사용 → 취소
