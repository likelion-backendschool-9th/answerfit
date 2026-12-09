# 01. 공통 모듈

모든 면접 유형이 쓰는 모듈이다. 유형 문서(10·20·30)는 이 문서와 다른 점만 적는다. 프로토타입 `common_prompts.py`를 **복사하지 말고 아래 위치로 나눠 이식**한다. 이식하면서 고칠 점은 각 절의 "이식 시 변경"에 있다.

## 1. 디렉터리 구조

```
app/
├── main.py
├── core/
│   ├── settings.py          # pydantic-settings: 키, 음성 목록, 타임아웃, 동시성, 내부 토큰
│   ├── providers.py         # ★ LLM·임베딩 제공자 선택 enum 파일 (개발자가 여기서 바꿈)
│   ├── errors.py            # ErrorCode, AppError, 예외 핸들러
│   ├── security.py          # X-Internal-Token 검증 dependency
│   └── logging.py
├── enums.py                 # InterviewType, CompanyType, QuestionKind, PrecheckResult, NextAction, FollowUpType, ObservedLevel, AnswerBasis
├── api/v1/                  # documents.py, speech.py, embeddings.py, scoring.py, experience.py, cs.py, personality.py
├── schemas/                 # base.py(CamelModel, 공통 모델), documents.py, speech.py, scoring.py, experience.py, cs.py, personality.py
├── rubrics/
│   ├── models.py            # 평가 기준 JSON을 읽은 불변 객체 (Rubric, Unit, Criterion, ScoringConfig, BasicCompetency …)
│   ├── loader.py            # JSON 로딩 + 검증
│   ├── registry.py          # (InterviewType, CompanyType) → RubricBundle
│   └── data/
│       ├── private/         # common.json, experience.json, cs.json, personality.json, pt.json (받은 사기업 v4 그대로)
│       └── public/          # 비움. 공기업 파일을 받으면 추가
├── domain/                  # 순수 로직, 표준 라이브러리만
│   ├── precheck.py          # classify_short_answer 이식
│   ├── text.py              # compact, 문장부호 제거, STT 용어 정규화
│   ├── evidence.py          # evidence_found, apply_evidence_check
│   ├── scoring.py           # ScoreConfig 이식 + 질문·섹션 점수
│   └── schema_builder.py    # strict_object, criteria_object, named_levels_object, assert_strict
├── prompts/
│   ├── blocks.py            # persona, input_rules, observed_scale, 준거·수준·앵커·전달력 블록, 공통 규칙 문장
│   ├── documents.py
│   ├── experience.py
│   ├── cs.py
│   └── personality.py
├── services/
│   ├── llm_runner.py        # 렌더 → 스키마 검사 → 호출 → 파싱 → 메타 수집 (모든 LLM 호출의 단일 통로)
│   ├── documents/competency_extractor.py
│   ├── speech/{stt_service.py, tts_service.py}
│   ├── embedding_service.py
│   ├── scoring_service.py   # /section-scores
│   ├── experience/{question_generator.py, question_validator.py, turn_checker.py, probe_policy.py, thread_evaluator.py, experience_fit.py}
│   ├── cs/{turn_evaluator.py, followup_policy.py, keyword_scoring.py, similarity.py, thread_feedback.py}
│   └── personality/{question_planner.py, turn_checker.py, probe_policy.py, thread_evaluator.py}
└── clients/
    ├── llm/{base.py, openai_client.py, anthropic_client.py, factory.py}
    ├── embedding_client.py
    ├── edge_speech.py
    ├── groq_stt.py
    └── audio_fetcher.py     # presigned URL 다운로드 (크기·형식 제한)
tests/  (app 구조를 따름) + tests/fakes.py + tests/fixtures/
```

`probe_policy.py`, `followup_policy.py`는 `services/` 아래 있지만 **순수 함수만** 둔다(LLM·IO 없음). 유형별 정책이라 `domain/`이 아니라 유형 폴더에 둔다.

## 2. 공통 enum (`app/enums.py`)

값 문자열은 Spring·DB와 같게 둔다.

```python
class InterviewType(StrEnum): EXPERIENCE, CS, PERSONALITY, PT
class CompanyType(StrEnum): PRIVATE, PUBLIC
class QuestionKind(StrEnum): MAIN, FOLLOW_UP
class PrecheckResult(StrEnum): VALID, EVASIVE, NO_EXPERIENCE, STT_NOISE, OFF_TOPIC
class NextAction(StrEnum): FOLLOW_UP, NEXT_MAIN, RETRY_STT
class FollowUpType(StrEnum): PROBE, SITUATIONAL, DEEPEN, SUPPLEMENT   # PROBE: 경험·인성 중립 질문 / SITUATIONAL: 인성 가정형 / DEEPEN·SUPPLEMENT: CS
class ObservedLevel(StrEnum): FULL="full", MOSTLY="mostly", PARTIAL="partial", NONE="none", NOT_OBSERVED="not_observed"
class AnswerBasis(StrEnum): ACTUAL, HYPOTHETICAL
```

- `ObservedLevel`의 미측정 값은 **`not_observed` 하나로 통일**한다. 사기업 v4 JSON 네 개와 `_prompt_rules`가 모두 이 이름을 쓴다. 프로토타입의 `not_measured`, `not_applicable`은 이식하지 않는다(PT 보류). → 99 C3
- `none` = 물어봤고 기회가 있었는데 드러나지 않음(0점), `not_observed` = 기회가 없었음(계산 제외). 두 값을 같은 분기에서 처리하지 않는다.

## 3. LLM 제공자 선택 (`app/core/providers.py`)

개발자가 이 파일 하나만 고쳐 작업별로 OpenAI·Claude를 바꾼다. API 키는 이 파일에 쓰지 않고 settings(환경 변수 또는 비밀 저장소)에서 읽는다.

```python
class LLMProvider(StrEnum):
    OPENAI = "openai"
    ANTHROPIC = "anthropic"

class EmbeddingProvider(StrEnum):
    OPENAI = "openai"          # Anthropic은 자체 임베딩 API가 없으므로 임베딩은 별도 enum

class LLMTask(StrEnum):
    COMPETENCY_EXTRACTION = "competency_extraction"
    EXP_QUESTION_GENERATION = "exp_question_generation"
    TURN_CHECK = "turn_check"                  # 경험·인성 턴 점검
    CS_TURN_EVALUATION = "cs_turn_evaluation"  # CS는 턴 판정이 곧 채점
    THREAD_EVALUATION = "thread_evaluation"    # 경험·인성 최종 판정
    CS_FEEDBACK = "cs_feedback"
    EXPERIENCE_FIT = "experience_fit"

@dataclass(frozen=True)
class ModelSpec:
    provider: LLMProvider
    model: str
    temperature: float | None   # None이면 파라미터를 보내지 않는다 (temperature를 받지 않는 모델 대비)
    max_output_tokens: int
    timeout_s: float

TASK_MODELS: dict[LLMTask, ModelSpec] = {
    # TODO: 모델 미정(기획서 5장). 팀이 정한 모델 ID를 넣는다. 비어 있으면 시작 시 RUBRIC/CONFIG 오류로 중단.
    LLMTask.TURN_CHECK: ModelSpec(LLMProvider.OPENAI, "<SET_ME>", 0, 1200, 8),
    LLMTask.THREAD_EVALUATION: ModelSpec(LLMProvider.ANTHROPIC, "<SET_ME>", 0, 3000, 60),
    ...
}
EMBEDDING = (EmbeddingProvider.OPENAI, "<SET_ME>")
```

- 온도: 지금 모델은 받지 않아 `effort`로 대신한다(2026-12-01 결정). `common.json _prompt_rules`의 온도 문장은 기준 소유자 확인 필요.
- 시작 시 검증: 모든 `LLMTask`에 `ModelSpec`이 있는지, 쓰는 제공자의 키가 settings에 있는지, `<SET_ME>`가 남아 있지 않은지. 하나라도 어기면 서버가 뜨지 않는다.
- 임베딩 모델을 바꾸면 Spring이 전체 임베딩을 다시 만들어야 한다(기획서 4장). 응답에 항상 `model`을 실어 Spring이 저장된 벡터의 모델과 비교하게 한다.

### 3-1. 클라이언트 (`app/clients/llm/`)

```python
class LLMClient(Protocol):
    async def generate_json(self, *, spec: ModelSpec, system: str, user: str,
                            schema: StrictSchema) -> LLMResult: ...

@dataclass(frozen=True)
class LLMResult:
    data: dict            # 스키마에 맞는 JSON
    model: str            # 실제 응답 모델 ID
    input_tokens: int
    output_tokens: int
    latency_ms: int
```

| | OpenAI | Anthropic |
|---|---|---|
| 구조화 출력 | Responses/Chat API의 `json_schema` + `strict: true` | Messages API `output_config.format` = `{"type": "json_schema", "schema": ...}` (응답은 첫 text 블록의 JSON) |
| 스키마 | `strict_schema()` 그대로 | `strict_schema()["schema"]`를 넘김 |
| 시스템 프롬프트 | system 메시지 | `system` 파라미터 |

- 두 제공자의 JSON Schema 지원 범위가 다르므로 **스키마는 공통 부분집합만 쓴다**: object/array/string/boolean/enum, `additionalProperties: false`, 모든 속성 required. `minLength`, `pattern`, `anyOf`, `$ref`, nullable은 쓰지 않는다. "값 없음"은 빈 문자열이나 빈 배열로 표현하고 코드가 해석한다.
- 구현 첫날 두 제공자 모두에 대표 스키마(가장 큰 스레드 판정 스키마)로 live 스모크 테스트를 한 번 돌린다. 공식 문서의 JSON Schema 제한 목록을 확인하고 `assert_strict()`에 반영한다.
- 제공자 예외(타임아웃, 429, 5xx, 거절·잘림)는 클라이언트 안에서 `AppError(LLM_TIMEOUT | LLM_UPSTREAM_ERROR | LLM_SCHEMA_VIOLATION)`로 바꾼다. 출력이 잘리거나(max tokens) JSON 파싱에 실패하면 `LLM_SCHEMA_VIOLATION`.

### 3-2. 실행 통로 (`services/llm_runner.py`)

모든 LLM 호출은 이 함수 하나를 거친다.

```python
async def run(task: LLMTask, prompt: RenderedPrompt, schema: StrictSchema, *, request_id: str) -> RunResult
```
1. `assert_strict(schema)`
2. `TASK_MODELS[task]`로 클라이언트 선택(`factory.py`)
3. 전역 세마포어 안에서 호출(턴이 아닌 호출은 절반까지만). 응답이 스키마와 다르면 `LLM_SCHEMA_VIOLATION`. 재시도: 연결 오류·429·5xx·`LLM_SCHEMA_VIOLATION`일 때만 1회. `TURN_CHECK`, `CS_TURN_EVALUATION`은 타임아웃이면 재시도하지 않고, 대기와 재시도를 합쳐 `timeout_s` 안에 끝냄
4. 반환: `data` + `LlmMeta{provider, model, promptId, promptVersion, promptHash, rubricVersion, inputTokens, outputTokens, latencyMs}`
5. 로그에는 메타만 남긴다.

`RenderedPrompt`는 `{prompt_id, prompt_version, system, user}`. `prompt_hash`는 렌더링된 system+user의 sha256 앞 16자(프로토타입 `prompt_hash()` 이식).

## 4. 평가 기준 로딩 (`app/rubrics/`)

### 4-1. 레지스트리
```python
class RubricRegistry:
    def get(self, interview_type: InterviewType, company_type: CompanyType) -> RubricBundle
```
- `RubricBundle = {common: CommonRubric, type_rubric: TypeRubric, task: Task, scoring: ScoreConfig, profile: PromptProfile, version: str}`
- 시작 시 `data/private/*.json`, `data/public/*.json`을 모두 읽어 검증한다. 파일이 없는 조합은 등록하지 않는다.
- 등록되지 않은 조합을 요청하면 `AppError(TRACK_NOT_SUPPORTED)` (HTTP 422). **PUBLIC은 지금 전부 이 오류다.**
- `task`는 유형 JSON의 `tasks`에서 `track == company_type`인 항목. 없거나 둘 이상이면 시작 시 오류.
- 공통 JSON(`common.json`)은 트랙별로 따로 둔다. 사기업 common을 공기업에 쓰지 않는다.

### 4-2. 프롬프트 프로필 (트랙별 문장 교체 지점)
프로토타입 `persona()`가 "공공기관 지원자"를 하드코딩한 문제를 고친다(→ 99 C7). 트랙마다 바뀌는 문장은 `PromptProfile`로 모은다.

```python
@dataclass(frozen=True)
class PromptProfile:
    service_context: str     # "IT 기업 백엔드 신입 지원자를 위한 AI 모의면접 연습 서비스"
    interviewer_tone: str    # "IT 기업 현업 면접관의 정중한 존댓말"
    blind_items: tuple[str, ...]   # common.json _fairness에서 읽음
```
- 값의 출처: `common.json`에 `_prompt_profile` 키를 추가해 읽는다(기준 소유자 승인 필요, 아래 초안). 키가 없으면 시작 시 오류.
- 사기업 초안:
  ```json
  "_prompt_profile": {
    "service_context": "IT 기업 백엔드 신입 지원자를 위한 AI 모의면접 연습 서비스",
    "interviewer_tone": "IT 기업 현업 면접관의 정중한 존댓말",
    "blind_items": ["신체 조건", "출신 지역", "혼인 여부", "재산", "가족의 학력·직업·재산", "학교", "학점", "나이", "성별", "종교", "건강"]
  }
  ```
  `blind_items`는 `_fairness[0]` 문장의 항목을 목록으로 옮긴 것이다. 프로토타입 `BLIND_ITEMS`에는 학점·종교·건강이 빠져 있다(→ 99 C8).

### 4-3. 로딩 검증 (시작 시, 하나라도 어기면 서버 중단)
- `_`로 시작하는 최상위 키는 문서용이다. 코드가 읽는 `_` 키는 화이트리스트로만 읽는다: `_version, _scoring, _precheck, _fairness, _prompt_rules, _feedback_rules, _stt_rules, _keyword_rules, _anchor_examples, _level_guide, _question_rules, _probe_rules, _star_probes, _followup_policy, _keyword_scoring, _category_map, _experience_fit_rules, _prompt_profile, _probe_templates`. `_note`, `_sources`, `_draft`, `_*_note`는 읽지 않는다. task 안의 `_notes`는 프롬프트 맥락으로 읽는다.
- 새로 추가하는 비기준 파일 `stt_glossary.json`(7장)은 팀이 관리하며 기준 소유자 승인 대상이 아니다.
- `_anchor_examples`는 `full/mostly/partial/none` 배열만 읽는다. `_draft`는 읽지 않는다. 현재 네 파일 모두 확정 앵커가 비어 있으므로 앵커 블록은 렌더링되지 않는다.
- 능력단위 `weight` 합 = 1(오차 1e-9), 준거 ID 유형 안에서 유일, `unit_id` 유일, `_level_guide`에 모든 unit_id가 있고 네 수준이 모두 있음.
- `basic_competency` 이름이 `common.json basic_competencies`에 있음.
- `_scoring`의 필수 키가 모두 있음(코드 기본값에 기대지 않는다 → 99 C19).
- 버전: 각 JSON `_source`의 "v4"와 날짜를 파싱하지 말고, `_version` 키를 추가해 읽는다(예: `"private-v4-2026-12-01"`). `rubricVersion = common._version + "/" + type._version`.

## 5. 프롬프트 공통 블록 (`app/prompts/blocks.py`)

프로토타입에서 이식할 것과 고칠 점.

| 프로토타입 | 이식 위치 | 이식 시 변경 |
|---|---|---|
| `persona(purpose, judging, extra)` | `blocks.persona(profile, purpose, judging, extra)` | 첫 줄과 말투 줄을 `PromptProfile`에서 채움. "NCS" 문구 제거 |
| `input_rules(tags, speech_subject, ...)` | 그대로 | 태그 목록에 `<answer>, <document>, <experience>` 사용(`common.json _prompt_rules[0]`과 일치). STT 규칙 문장에 `_stt_rules` 반영 |
| `observed_scale()` | 그대로 | 키 순서 검사를 `full, mostly, partial, none, not_observed`로 변경 |
| `UNIT_CRITERIA_BLOCK` | 그대로 | — |
| (없음) | `LEVEL_GUIDE_BLOCK` 신규 | 유형 JSON `_level_guide[unit_id]`의 수준별 행동 기술을 그린다. 프로토타입에는 이 블록이 없다(→ 99 C26) |
| `BASIC_COMPETENCY_BLOCK` | 그대로 | `전달력`만 사용(`발표 전달력`은 PT 전용) |
| `ANCHOR_BLOCK`, `anchor_examples()` | 그대로 | 확정 앵커만 |
| `INDEPENDENCE_RULE`, `EVIDENCE_RULE`, `REASONING_RULE` | 그대로 | `EVIDENCE_RULE`의 "판정을 낮춥니다" 문장은 유지 |
| `BLIND_SCORING_RULE`, `BLIND_DETECTION_RULE` | 함수로 변경 | `profile.blind_items`로 문장 생성. "공공기관 블라인드 채용 가이드라인" 문구는 PUBLIC 프로필에서만 |
| `FEEDBACK_COMMON_RULES` | 그대로 + `_feedback_rules` 렌더링 | 두 출처가 겹치면 JSON 문장을 우선 |
| `QUESTION_COMMON_RULES` | 함수로 변경 | blind_items 반영 |
| `shuffled_unit(unit, seed)` | 그대로 | 운영에서도 사용: `seed = int(sha256(f"{question_id}:{prompt_version}")[:8], 16)` → 같은 질문은 재평가해도 같은 순서 (`_prompt_rules` "준거 순서를 섞어 판정") |
| `josa()`, `prompt_hash()` | `domain/text.py`, `llm_runner` | — |
| `PROMPT_VERSION` 상수 하나 | 프롬프트마다 `PROMPT_ID`, `PROMPT_VERSION` | 프롬프트 문장을 바꾸면 그 프롬프트의 버전만 올린다 |

데이터 태그 규칙: 지원자 발화는 `<answer>`, 서류는 `<document id="...">`, 등록 경험은 `<experience id="...">` 안에만 넣는다. 태그 안의 사용자 글은 `escape_data`로 `<`, `>`, `&`를 바꾸고, LLM이 돌려준 문장은 `unescape_data`로 되돌려 원문과 대조한다. 면접관 질문은 시스템이 만든 것이므로 태그 밖에 둔다(프로토타입 `_CONVERSATION_BLOCK` 방식).

## 6. Structured Outputs 스키마 (`app/domain/schema_builder.py`)

프로토타입 `STR, BOOL, STR_ARRAY, enum, strict_object, strict_schema, criteria_object, named_levels_object, object_to_items, assert_strict`를 그대로 이식한다.

- `criteria_object(ids, levels)`: 준거 ID를 속성 이름으로 고정 → 누락·추가 불가. 항목 순서 `evidence → reasoning → observed`.
- 경험·인성 최종 판정은 준거 항목에 `basis`(ACTUAL/HYPOTHETICAL)를 추가한 변형을 쓴다: `evidence → reasoning → basis → observed`.
- `assert_strict()`에 추가 검사: 금지 키워드(`minLength`, `pattern`, `anyOf`, `$ref`, `format`)가 없음, 객체 깊이 5 이하.
- 테스트: 모든 유형·트랙의 스키마를 만들어 `assert_strict()` 통과 확인(프로토타입 `all_schemas()` 방식).

## 7. 텍스트 정규화와 STT 용어 (`app/domain/text.py`)

- `compact(text)`, `strip_punct(text)`, `norm_for_match(text)`: 프로토타입 이식.
- `normalize_terms(text, glossary) -> str`: `_stt_rules[1]`("기술 고유명사·약어는 영어 표기로 정규화")을 사전 치환으로 구현한다. 사전은 `app/rubrics/data/private/stt_glossary.json`(예: `{"스프링 부트": "Spring Boot", "제이피에이": "JPA", "뮤택스": "뮤텍스"}`). 사전에 없는 단어는 바꾸지 않는다. **LLM으로 정규화하지 않는다**(지원자가 말하지 않은 내용이 들어갈 위험).
- Spring은 STT **원문**을 `answer_text`에 저장한다. Python은 요청을 받을 때마다 같은 함수로 정규화하고, LLM 입력·근거 대조 모두 정규화본으로 한다. 같은 함수라 결과가 항상 같으므로 정규화본을 따로 저장하지 않아도 된다.

## 8. 답변 사전 검사 (`app/domain/precheck.py`)

프로토타입 `classify_short_answer()`를 이식하고 아래를 바꾼다.

```python
def precheck(answer_raw: str, kind: QuestionKind, cfg: PrecheckConfig, interview_type: InterviewType) -> PrecheckResult
```
| 순서 | 조건 | 결과 |
|---|---|---|
| 1 | 정규화 후 빈 문자열 | EVASIVE |
| 2 | 40자 미만 + STT 환각 문구 포함 (`STT_HALLUCINATIONS` + `_precheck.stt_noise` 설명의 패턴: 같은 단어 반복, "감사합니다"만) | STT_NOISE |
| 3 | 40자 미만 + 경험 없음 패턴(`_NO_EXP`, 이중 부정 제외) | 경험·인성: NO_EXPERIENCE / CS: EVASIVE |
| 4 | 발화 **전체**가 회피 표현(`_EVASIVE` 정규식 또는 `_precheck.evasive_phrases`와 정규화 후 완전 일치) | EVASIVE (단 "없습니다", "못 했습니다"는 경험·인성에서 NO_EXPERIENCE) |
| 5 | `kind == MAIN` and 길이 < `min_chars` | EVASIVE |
| 6 | 그 외 | VALID (LLM 판정으로) |

- `min_chars`는 `common.json _precheck.min_chars`(20)를 읽는다. 코드 상수 `MIN_MAIN_ANSWER_CHARS = 10`은 지운다(→ 99 C4). 유형 JSON에 `_precheck.min_chars`가 있으면 그 값이 우선한다.
- 꼬리질문(FOLLOW_UP)에는 길이 기준을 적용하지 않는다("다섯 명이었습니다"는 정상).
- `evasive_phrases`는 **부분 문자열로 찾지 않는다.** "문제가 없습니다"가 회피로 잡히면 안 된다.
- OFF_TOPIC은 코드가 판정하지 않는다. LLM 턴 점검이 표시한다.

## 9. 근거 검증 (`app/domain/evidence.py`)

```python
def evidence_found(evidence: str, sources: list[str]) -> bool                       # 프로토타입 그대로
def downgrade_one_step(level: str, order: list[str]) -> str                         # full→mostly, mostly→partial, 상→중
def apply_evidence_check(items, sources, cfg, level_key="observed",
                         high_levels=("full","mostly"), order=OBSERVED_ORDER) -> list[str]
```
- `cfg.evidence_policy == "downgrade"`이면 **한 단계만** 낮춘다(`common.json _scoring._evidence_policy_note`). 프로토타입은 full·mostly를 모두 partial로 낮췄다(→ 99 C5). 이 코드를 쓰는 기존 유형이 없으므로 회귀 범위는 새 테스트뿐이다.
- 전달력 하위능력은 `high_levels=("상",)`, 상→중.
- 근거 대조 범위는 **그 판정의 대상 원문만**: 스레드 판정은 그 메인 질문 스레드의 답변들, 질문 인용은 그 질문이 가리킨 서류 하나, 경험 적합도 추천 근거는 그 경험 하나. 다른 문서에 같은 문장이 있어도 인정하지 않는다.
- 이 검사는 "인용이 원문에 있는가"만 본다. 인용이 그 준거를 충족하는 적절한 근거인지는 검사하지 않는다(→ 99 C29). 결과 항목에 `evidenceFlag: "empty" | "not_in_source" | null`과 `originalObserved`를 남겨 사람이 검토할 수 있게 한다.

## 10. 점수 계산 (`app/domain/scoring.py`)

### 10-1. ScoreConfig 이식
프로토타입 `ScoreConfig`를 이식하고 바꾼다.
- 기본값을 두지 않는다. `_scoring`의 모든 키를 필수로 읽는다(누락이면 시작 시 오류).
- `situational_cap`을 읽는다(`full|mostly|partial`). `_REQUIRED_SCORING_KEYS`에 추가(→ 99 C6).
- `value()`, `merge()`, `exact_ratio()`, `level_of()`, `points()`, `basic_average()`, `combine()`, `normalize_weights()`는 그대로.
- `basic_average()`의 제외 값은 `not_observed` 하나.

### 10-2. 판정 후처리 순서 (스레드 하나)
1. LLM 판정 수신 (준거별 `observed`, `basis`, `evidence`)
2. 근거 검증 → 한 단계 하향 (`apply_evidence_check`)
3. 가정형 상한: `basis == HYPOTHETICAL`이고 `observed`가 상한보다 높으면 상한으로 낮춤 (`situational_cap`, 사기업 mostly). 원래 값은 `originalObserved`에 남김
4. 코드 강제 규칙(유형별, 예: 경험 U1-C4는 JD 없으면 `not_observed`)
5. 같은 스레드 안에서 같은 준거가 여러 번 판정됐으면 `merge_policy`(mean)로 병합 — CS만 해당(턴마다 판정)
6. 점수 계산(10-3)

### 10-3. 질문 점수와 섹션 점수

정의 (스레드 q = 메인 질문 1개 + 꼬리질문들)
- `U(q)`: 그 스레드의 목표 능력단위 집합. 경험·인성은 질문 생성 때 정한 1~2개, CS는 U1~U4 전부.
- 능력단위 점수 `unit_points(q,u)`: u의 준거 중 측정된 것(≠ not_observed)의 값으로 `cfg.points(cfg.exact_ratio(values))`. 측정된 준거가 없으면 없음(None).
- 직무 점수 `job(q)`: 측정된 u들의 `weight`를 `normalize_weights`로 다시 맞춰 가중 평균. 측정된 u가 없으면 None.
- 전달력 점수 `basic(q)`: `cfg.basic_average(하위능력 수준들)`.
- 질문 점수 `total(q)`: `cfg.combine(job, basic)` (85:15, 한쪽 없으면 있는 쪽만 + `partial=true`).
- **0점 규칙**: 메인 답변의 사전 검사가 EVASIVE이거나, 판정 결과 메인 답변이 회피·동문서답(`offTopic=true`)이면 `unit_points(q,u)=0 (u∈U(q))`, `basic(q)=0`, `total(q)=0`, `zeroReason="EVASIVE"|"OFF_TOPIC"`. 꼬리질문 답변만 회피한 경우는 0점 규칙이 아니라 그 꼬리질문이 노린 준거를 `none`으로 둔다.
- 모든 준거가 `not_observed`이고 0점 규칙도 아니면 `total(q)=None`, `status="NOT_ASSESSABLE"`. 점수를 지어내지 않는다.

섹션(면접 유형 하나) 점수 — `/section-scores`
- `section_unit(u)` = u를 목표로 한 스레드들의 `unit_points(q,u)` 평균(None 제외, 0 포함).
- `section_job` = 값이 있는 u들의 `weight`를 다시 맞춘 가중 평균.
- `section_basic` = `basic(q)` 평균(None 제외, 0 포함).
- `section_total` = `combine(section_job, section_basic)`.
- `avgAnswerScore` = `total(q)` 단순 평균(None 제외, 0 포함) → `interview.avg_answer_score`. `section_total` → `interview.total_score`.
- `coverage` = `{measuredUnits: [...], unmeasuredUnits: [...], measuredCriteria: n, totalCriteria: m}`. Spring이 저장한다(분석·검증용). 기존 화면에 표시 영역이 있으면 "측정 범위"로 쓸 수 있으나 화면 변경을 요구하지 않는다.
- 모든 스레드가 None이면 섹션도 None, `status="NOT_ASSESSABLE"`.

왜 프로토타입처럼 "준거를 스레드 너머로 병합"하지 않는가: 회피 0점이 준거 값 `none`으로 바뀌면 등급 하한(기준미달 40점)으로 올라가 0점이 집계에서 사라진다(팀원 계획 12장 요구 위반). 질문 단위 점수를 능력단위별로 평균하면 0점이 그대로 남고, 화면의 질문별 점수와 섹션 점수가 같은 계산에서 나온다. `merge_policy`는 스레드 안의 반복 판정(CS)에만 쓴다. → 99 C20, 기준 소유자 확인 필요

### 10-4. `POST /internal/v1/section-scores`
LLM 없음. 스레드 판정 응답의 `scores`를 Spring이 모아 그대로 보낸다. Python은 가중치를 요청에서 받지 않고 레지스트리의 평가 기준에서 읽는다(기준 버전이 다르면 오류).

요청
```json
{
  "requestId": "uuid",
  "companyType": "PRIVATE",
  "interviewType": "EXPERIENCE",
  "rubricVersion": "private-v4-2026-12-01/...",
  "threads": [
    { "mainQuestionId": 101, "status": "DONE", "zeroReason": null,
      "units": [ { "unitId": "U2", "points": 75.0 } ], "basicScore": 70.0, "totalScore": 74.25 },
    { "mainQuestionId": 102, "status": "DONE", "zeroReason": "EVASIVE",
      "units": [ { "unitId": "U1", "points": 0 } ], "basicScore": 0, "totalScore": 0 },
    { "mainQuestionId": 103, "status": "NOT_ASSESSABLE", "zeroReason": null, "units": [], "basicScore": null, "totalScore": null }
  ]
}
```
응답
```json
{
  "requestId": "uuid",
  "status": "DONE",
  "sectionTotal": 40.02, "sectionJob": 40.91, "sectionBasic": 35.0, "partial": false,
  "avgAnswerScore": 37.13,
  "units": [ { "unitId": "U1", "points": 0, "threadCount": 1 }, { "unitId": "U2", "points": 75.0, "threadCount": 1 } ],
  "coverage": { "measuredUnits": ["U1", "U2"], "unmeasuredUnits": ["U3", "U4", "U5"] }
}
```
- 예시 계산: 경험 가중치 U1 0.25·U2 0.30을 측정된 두 단위로 재정규화 → 직무 = 0×0.4545 + 75×0.5455 = 40.91, 전달력 = (70+0)/2 = 35, 종합 = 0.85×40.91 + 0.15×35 = 40.02, 질문 평균 = (74.25+0)/2 = 37.13.
- `rubricVersion`이 현재 레지스트리 버전과 다르면 `INVALID_INPUT`(기준이 바뀐 뒤 옛 판정을 새 가중치로 섞지 않게). 재계산이 필요하면 스레드 판정부터 다시 한다.
- `status=FAILED`인 스레드가 있으면 Spring이 먼저 재시도한다. Python은 FAILED 스레드를 받으면 `INVALID_INPUT`.

### 10-5. 경계값 테스트 (필수)
- ratio 0.85, 0.8499…(Fraction), 0.70, 0.55, 0.35, 0 → 등급과 연속 점수
- 연속 점수 보간: ratio 0 → 40, 0.35 → 55, 1 → 100
- 하향: full(근거 없음) → mostly, mostly(원문에 없음) → partial, partial → 변화 없음
- 가정형 상한: full+HYPOTHETICAL → mostly
- not_observed만 있는 능력단위 → None, 가중치 재정규화
- 회피 스레드 0점이 섹션 평균에 포함됨
- 직무만 있고 전달력 없음 → partial=true

## 11. 음성 (STT: Groq Whisper, TTS: Edge 소리 내어 읽기)

### 11-1. STT — `POST /internal/v1/transcriptions`
요청
```json
{
  "requestId": "uuid",
  "audioUrl": "https://s3 presigned GET URL",
  "contentType": "audio/webm",
  "locale": "ko-KR",
  "phraseHints": ["Deadlock", "뮤텍스", "JPA"]
}
```
응답
```json
{ "requestId": "uuid", "text": "STT 원문", "durationSec": 74.2, "phraseHintsApplied": true }
```
- `audio_fetcher`: presigned URL만 받는다(키 없이). 최대 25MB, 허용 형식 화이트리스트, 타임아웃 5초.
- 녹음 형식은 **이미 구현된 프론트엔드가 정한 형식**(MediaRecorder `mimeType`)을 그대로 받는다. 프론트를 바꾸지 않는다. 그 형식을 Azure가 바로 받는지, 구문 목록(phrase list)을 일괄 인식 방식에서 쓸 수 있는지는 **T01 스파이크로 확인**한다(SDK 연속 인식 vs REST 빠른 전사). 안 되면 ffmpeg로 16kHz mono WAV 변환 후 SDK 사용.
- (고침 2026-12-03: 유료 관리 부담으로 STT를 Groq Whisper `POST https://api.groq.com/openai/v1/audio/transcriptions`로 바꿨다.) `verbose_json`으로 받아 무음 확률 `no_speech_prob`이 0.6을 넘는 구간을 버린다. 실제로 재 보니 무음은 길이와 상관없이 0.70에 "감사합니다."를 냈고, 짧은 실제 답("네.", "없습니다.")은 0.12 이하였다. Whisper 원본처럼 `avg_logprob < -1`도 함께 보면 이 환각(-0.31)이 걸러지지 않는다. 무음에서 지어낸 문장이 답으로 평가되지 않게 하려는 것이다. (고침 #165 리뷰: 무음 확률만으로 버리면 작게 말한 실제 답도 빠질 수 있어, 무음 확률이 0.6을 넘으면서 `avg_logprob < -1`이거나 무음에서 자주 지어내는 문장("감사합니다", "시청해 주셔서 감사합니다" 등)일 때만 버린다. 버린 구간 수는 `stt_done` 로그의 `dropped`로 남긴다.) 무료 등급은 파일 25MB, 분당 20회 한도가 있다.
- `phraseHints`는 Spring이 보낸다(Groq에는 `prompt`로 넣고, 224토큰 한도 때문에 앞에서부터 200자까지만. 한국어는 글자보다 토큰이 많을 수 있어 400이 나면 힌트 없이 한 번 더 보낸다): CS면 그 질문의 `question_keywords` + `_category_map` 용어, 경험이면 질문 생성 때 받은 기술 키워드(선택).
- 무음이거나 결과가 빈 문자열이면 오류가 아니라 `text: ""`로 반환한다(사전 검사가 처리).

### 11-2. TTS — `POST /internal/v1/speech-syntheses`
요청 `{requestId, text, voice}` → 응답 `audio/mpeg` 바이너리. `voice`는 settings의 허용 목록(기획서: 1~2종) 중 하나. Spring이 S3에 캐시한다(은행 질문은 재사용). (고침 2026-12-03: 유료 관리 부담으로 Azure 대신 키 없는 `edge-tts`를 쓴다. 같은 신경망 음성이고 공식 API가 아니라 막힐 수 있다. 실패하면 화면이 브라우저 음성으로 읽는다.)

## 12. 임베딩 — `POST /internal/v1/embeddings`
요청 `{requestId, texts: [..최대 100개], purpose: "MODEL_ANSWER" | "QUESTION" | "ANSWER"}` → 응답 `{model, dimension, vectors: [[...]]}`. 저장은 Spring(pgvector). Python은 벡터를 저장하지 않는다.

## 13. 오류 코드 (`app/core/errors.py`)

| ErrorCode | HTTP | 의미 | Spring 대응 |
|---|---|---|---|
| INVALID_INPUT | 400 | 요청 검증 실패(질문 수 범위, 준거 ID 불일치 등) | 버그. 재시도 안 함 |
| UNAUTHORIZED_INTERNAL | 401 | 내부 토큰 불일치 | 설정 확인 |
| TRACK_NOT_SUPPORTED | 422 | 등록되지 않은 (유형, 트랙) | 기존 오류 처리로 안내 |
| DOCUMENT_TEXT_UNAVAILABLE | 422 | 추출 실패·빈 서류로 생성 요청 | "스캔 실패" 안내 |
| QUESTION_GENERATION_FAILED | 422 | 재생성 후에도 검증 통과 질문 수 부족 | 서류 보강 안내 또는 재시도 |
| LLM_TIMEOUT | 504 | LLM 타임아웃 | 턴: NEXT_MAIN / 평가: 작업 재시도 |
| LLM_UPSTREAM_ERROR | 502 | 제공자 오류 | 작업 재시도 |
| LLM_SCHEMA_VIOLATION | 502 | 재시도 후에도 스키마 위반·잘림 | 작업 FAILED |
| LLM_QUOTA_EXCEEDED | 503 | 크레딧·사용 한도 소진. 재시도하지 않고 `/llm-status`에 장애로 남긴다(#125) | 작업 FAILED, 관리자 알림 |
| AUDIO_FETCH_FAILED | 502 | presigned URL 다운로드 실패 | URL 재발급 후 재시도 |
| STT_FAILED / TTS_FAILED / EMBEDDING_FAILED | 502 | 외부 음성·임베딩 오류 | 재시도 |
| STT_REJECTED | 422 | Groq가 STT 요청을 거절함(읽을 수 없는 녹음 등). 키 거절(401·403)은 `SPEECH_NOT_CONFIGURED` | 재시도하지 않음 |
| CONFIG_INVALID | — | 시작 시 설정 오류(서버가 뜨지 않음) | — |

## 14. 보안·운영
- `X-Internal-Token` 검증 + 보안 그룹으로 Spring만 접근. 공개 인터넷에 열지 않는다.
- 프롬프트 인젝션: 데이터 태그 규칙(5장) + 출력은 스키마로 제한 + ID는 코드가 재검증.
- 중복 요청: Python은 같은 요청을 다시 받아도 저장하지 않으므로 해가 없다. 중복 저장 방지와 "취소된 회차 결과 저장 금지"는 Spring이 저장 직전에 회차 상태를 확인해 처리한다.
- 비용: 사전 검사에 걸린 답변은 LLM을 부르지 않는다. 모든 응답의 `llm` 메타로 Spring이 사용량을 집계한다.

## 15. 공통 테스트 목록
- 설정: 사기업 JSON 5개 로딩 성공, 가중치 합 오류·중복 ID·`_scoring` 키 누락 JSON으로 시작 실패, PUBLIC 요청 → 422
- providers: `<SET_ME>` 남으면 시작 실패, 제공자별 키 누락 시 시작 실패
- 스키마: 모든 스키마 `assert_strict` 통과, 금지 키워드 탐지
- LLM 클라이언트: 가짜 응답으로 OpenAI·Anthropic 경로 각각 파싱, 잘림 → `LLM_SCHEMA_VIOLATION`, 1회 재시도 후 성공
- 사전 검사: "다섯 명이었습니다"(FOLLOW_UP) VALID, "문제가 없습니다 그래서…" VALID, "없습니다"(경험) NO_EXPERIENCE, "없습니다"(CS) EVASIVE, "시청해주셔서 감사합니다" STT_NOISE, 19자 MAIN EVASIVE, 이중 부정 VALID
- 근거: 다른 문서에만 있는 인용 거부, ' … ' 이어 붙인 인용, 공백·문장부호 차이 허용
- 점수: 10-4 경계값 전부
- 로그: 테스트 로그 캡처에 답변 원문 문자열이 없음
