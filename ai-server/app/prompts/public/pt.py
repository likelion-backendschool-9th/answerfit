"""공기업 PT(발표) 면접 프롬프트. 원본은 기준 소유자의 pt_prompts.py v4, 데이터는 pt_tasks.json이다.

흐름: 발표 판정(PT_PRESENTATION_EVALUATOR) → 후속 질문 생성(PT_QUESTION_GENERATOR) → 답변마다 판정(PT_QA_EVALUATOR).
프롬프트 문장은 원본 그대로다. 근거 대조·점수 계산·준거 합치기는 app/services/pt/public.py가 한다.
"""

from __future__ import annotations

from app.domain.schema_builder import (
    BOOL,
    STR,
    STR_ARRAY,
    StrictSchema,
    criteria_object,
    enum,
    named_levels_object,
    strict_schema,
)
from app.prompts.public.common import (
    ANCHOR_BLOCK,
    BASIC_COMPETENCY_BLOCK,
    BLIND_DETECTION_RULE,
    BLIND_SCORING_RULE,
    DATA_DIR,
    EVIDENCE_RULE,
    FEEDBACK_COMMON_RULES,
    INDEPENDENCE_RULE,
    NOT_APPLICABLE,
    OBSERVED_LEVELS,
    OUTPUT_RULE,
    QUESTION_COMMON_RULES,
    REASONING_RULE,
    UNIT_CRITERIA_BLOCK,
    anchor_examples,
    env,
    input_rules,
    load_json,
    observed_scale,
    persona,
    shuffled_unit,
)

TASKS_PATH = DATA_DIR / "pt_tasks.json"
SUB_LEVELS = ["상", "중", "하", "none", NOT_APPLICABLE]


def load_tasks(path=TASKS_PATH) -> dict:
    return load_json(path)


def get_task(data: dict, task_id: str) -> dict:
    return next(t for t in data["tasks"] if t["id"] == task_id)


def criterion_texts(task: dict) -> dict:
    """{평가준거 ID: 문장} (과제의 모든 능력단위, 데이터 순서)"""
    return {c["id"]: c["text"] for jc in task["job_competencies"] for el in jc["elements"] for c in el["criteria"]}


# ===========================================================================
# 프롬프트 블록 (PT 전용)
# ===========================================================================

_INPUT_RULES = input_rules(
    tags=["presentation_transcript", "candidate_memo", "candidate_documents", "candidate_answer"],
    speech_subject="발표와 답변",
    stt_examples='"하둡"→"하 둡", "페일오버"→"페일 오버", "캡슐화"→"캡슐 와"',
)

_OBSERVED_SCALE = observed_scale(
    {
        "full": "평가준거가 요구하는 행동을 **구체적인 방법 + 근거(이유) + 결과 또는 검증 방법**까지 설명함",
        "mostly": "구체적인 방법은 설명했지만 근거나 검증 중 하나가 빠짐",
        "partial": "관련 내용을 언급했지만 방법이 피상적이거나 용어 나열에 그침",
        "none": "관련 내용이 드러나지 않음",
    }
)

_TASK_BLOCK = """\
# 발표 과제 ({{ task.track }})
## 과제명
{{ task.title }}

## 지시문
{{ task.instruction }}

## 배경자료
{{ task.background }}
"""

_JOB_COMPETENCY_BLOCK = "# 직무수행능력 평가 기준\n{% for jc in units %}\n" + UNIT_CRITERIA_BLOCK + "{% endfor %}\n"

_CANDIDATE_DOCS_BLOCK = """\
{% if task.uses_candidate_documents %}
# 지원자 제출 서류 (자기소개서·포트폴리오 등)
<candidate_documents>
{{ candidate_documents if candidate_documents else "(제출 서류 없음)" }}
</candidate_documents>
{% endif %}
"""

_MEMO_TRANSCRIPT_BLOCK = """\
# 지원자 준비 메모
<candidate_memo>
{{ memo if memo else "(메모 없음)" }}
</candidate_memo>

# 발표 전사문
<presentation_transcript>
{{ transcript }}
</presentation_transcript>
"""

ARTIFACT_LABEL = {"code": "코드", "diagram": "서버·클라이언트 도식(텍스트 다이어그램)"}

# ===========================================================================
# 1. 발표 평가관
# ===========================================================================

PT_PRESENTATION_EVALUATOR = env.from_string(
    persona(
        "이 단계의 목적은 지원자의 PT 발표를 평가준거에 따라 **판정**하고, 그 판정에 근거한 개선 피드백을 쓰는 것입니다. "
        "판정은 피드백 문장과 무관하게 기준만으로 정합니다."
    )
    + "\n"
    + _INPUT_RULES
    + "\n"
    + _OBSERVED_SCALE
    + "\n"
    + ANCHOR_BLOCK
    + _TASK_BLOCK
    + "\n"
    + _JOB_COMPETENCY_BLOCK
    + "\n# 직업기초능력 평가 기준\n"
    + BASIC_COMPETENCY_BLOCK
    + """
# 발표 정보 (시스템 측정값)
- 발표 제한 시간: {{ limit_sec }}초
- 실제 발표 시간: {{ duration_sec }}초
{% if task.requires_artifact != "none" %}
- 이 과제는 {{ artifact_label }} 작성이 필수입니다. 지원자가 작성한 {{ artifact_label }}는 아래 준비 메모에 들어 있습니다.
{% endif %}

"""
    + _CANDIDATE_DOCS_BLOCK
    + _MEMO_TRANSCRIPT_BLOCK
    + f"""
# 판정 절차
아래 순서대로 판단하십시오.

## 1단계: 과제 이탈 여부 (off_topic)
다음 중 하나라도 해당하면 off_topic = true 로 판정하고, 이후 단계의 관찰 수준은 모두 "none"으로 두십시오.
- 발표 내용이 지시문이 요구한 주제와 전혀 관련이 없는 경우
- 발표를 사실상 하지 않은 경우(인사, "준비하지 못했습니다" 등만 있는 경우)

## 2단계: 직무수행능력 평가준거 판정 (criteria)
criteria 객체에 위의 **모든 평가준거 ID**가 들어 있습니다. 각 ID마다
- evidence: {EVIDENCE_RULE}
- reasoning: 왜 그 수준인지 {REASONING_RULE}
- observed: 위 "관찰 수준 판단 기준"에 따라 full / mostly / partial / none
- {INDEPENDENCE_RULE}
- 발표는 실제 업무 수행이 아니므로, "~할 수 있다"를 **어떻게 수행할지 구체적으로 설명했는지**를 기준으로 판단하십시오.
- 배경자료를 그대로 읽거나 나열만 한 것은 "partial"을 넘을 수 없습니다. 업무 상황에 적용·해석했을 때 그 이상이 가능합니다.
- {BLIND_SCORING_RULE}
{{% if task.requires_artifact != "none" %}}
- 이 과제는 {{{{ artifact_label }}}} 작성이 필수입니다. 구현·설계를 요구하는 평가준거는 메모의 {{{{ artifact_label }}}}와 발표 설명을 함께 보고 판정하십시오.
  메모에 {{{{ artifact_label }}}}가 없으면, 그런 평가준거는 말로 설명한 수준과 관계없이 "partial"을 넘을 수 없습니다.
- 코드가 있다면 문법 오류, 경계 조건(예: 빈 스택에서 pop) 처리 누락 같은 기술적 결함도 판정 근거에 포함하십시오.
{{% endif %}}

## 3단계: 직업기초능력 하위능력 판정 (sub_abilities)
sub_abilities 객체의 각 하위능력마다
- evidence: {EVIDENCE_RULE}
- reasoning: {REASONING_RULE}
- level: 위 기준의 "상" / "중" / "하" 중 발표에서 드러난 수준. 전혀 드러나지 않으면 "none".
  발표라는 형식상 관찰할 수 없는 하위능력(예: 상대 발언을 듣는 경청능력)은 "{NOT_APPLICABLE}".
- 하위능력끼리도 서로의 판정을 따라가지 말고 각각의 근거로 판단하십시오.

## 4단계: 블라인드 위반 감지 (blind_violations)
{BLIND_DETECTION_RULE}

## 5단계: 코칭 피드백
- strengths: 잘한 점 1~3개. 어떤 평가준거와 연결되는지 함께 쓰십시오.
- improvements: 개선할 점 1~3개. 각 항목은 "무엇이 부족했는지 + 어떻게 보완하면 되는지"를 함께 쓰십시오.
- structure_comment: 발표 구성(도입-본론-결론, 논리 흐름, 시간 배분)에 대한 한두 문장
- interviewer_tip: 실제 공공기관 PT 면접에서 이 과제를 받았을 때 도움이 될 실전 팁 한 가지
{FEEDBACK_COMMON_RULES}
"""
    + OUTPUT_RULE
)


def presentation_schema(task: dict, data: dict) -> StrictSchema:
    """과제마다 준거 ID·하위능력 이름을 고정한 strict 스키마 (피드백 3장)."""
    bc = data["basic_competencies"][task["basic_competency"]]
    return strict_schema(
        f"pt_presentation_evaluation_{task['id'].replace('-', '_')}",
        {
            "off_topic_reasoning": STR,
            "off_topic": BOOL,
            "criteria": criteria_object(list(criterion_texts(task)), OBSERVED_LEVELS),
            "sub_abilities": named_levels_object([sa["name"] for sa in bc["sub_abilities"]], SUB_LEVELS),
            "blind_violations": STR_ARRAY,
            "strengths": STR_ARRAY,
            "improvements": STR_ARRAY,
            "structure_comment": STR,
            "interviewer_tip": STR,
        },
    )


# ===========================================================================
# 2. 후속 질문 생성기
# ===========================================================================

PT_QUESTION_GENERATOR = env.from_string(
    persona(
        "이 단계의 목적은 PT 발표가 끝난 뒤 지원자에게 던질 **후속 질문을 만드는 것**입니다. "
        "발표에서 충분히 확인되지 않은 평가준거를 지원자가 실제로 갖추고 있는지 확인하기 위한 질문이며, "
        "질문이 판정을 대신하지 않습니다.",
        judging=False,
    )
    + "\n"
    + _INPUT_RULES
    + "\n"
    + _TASK_BLOCK
    + "\n"
    + _JOB_COMPETENCY_BLOCK
    + _CANDIDATE_DOCS_BLOCK
    + _MEMO_TRANSCRIPT_BLOCK
    + """
# 확인이 필요한 평가준거 (시스템이 발표 평가 결과에서 추출, 우선순위 순)
{% for c in target_criteria %}
- [{{ c.id }}] (발표 관찰 수준: {{ c.observed }}) {{ c.text }}
{% else %}
- (없음: 모든 평가준거가 충분히 관찰됨)
{% endfor %}

# 질문 생성 규칙
1. 질문은 정확히 {{ num_questions }}개 만드십시오.
2. 위 목록의 순서대로 대상 평가준거를 고르십시오. 한 평가준거에는 질문 하나만 배정합니다.
   - 관찰 수준이 "none"인 준거: 지원자가 그 내용을 알고 있는지 **보완 확인**하는 질문
   - 관찰 수준이 "partial" 또는 "mostly"인 준거: 발표에서 언급한 내용의 **방법·근거·검증을 파고드는** 질문
3. 대상 준거가 질문 수보다 적으면, 발표에서 지원자가 주장한 내용의 근거·한계·대안을 묻는 질문으로 채우십시오
   (target_criterion_id = "GENERAL").
4. 가능하면 지원자의 발표 내용에서 출발하십시오. 발표에서 쓴 구체적 표현을 짚고 그다음을 묻는 형태가 좋습니다.
   (예: "발표에서 로그로 장애 징후를 파악하겠다고 하셨는데, 구체적으로 어떤 지표를 보시겠습니까?")
{% if task.requires_artifact == "code" %}
5. 메모에 코드가 있다면, 코드의 특정 부분(경계 조건, 자료구조 선택, 예외 처리 등)을 짚어 묻는 질문을 하나 이상 포함하십시오.
{% elif task.requires_artifact == "diagram" %}
5. 메모에 도식이 있다면, 도식의 특정 구성요소나 연결(통신 방식, 장애 시 동작 등)을 짚어 묻는 질문을 하나 이상 포함하십시오.
{% endif %}
- TTS로 읽어줄 질문이므로 한 문장, 60자 내외의 구어체 존댓말로 쓰십시오.
"""
    + QUESTION_COMMON_RULES
    + "\n"
    + OUTPUT_RULE
)


def question_generator_schema(task: dict) -> StrictSchema:
    """target_criterion_id를 과제의 준거 ID + GENERAL로 제한."""
    return strict_schema(
        "pt_followup_questions",
        {
            "questions": {
                "type": "array",
                "items": {
                    "type": "object",
                    "additionalProperties": False,
                    "required": ["target_criterion_id", "intent", "question"],
                    "properties": {
                        "target_criterion_id": enum(list(criterion_texts(task)) + ["GENERAL"]),
                        "intent": {"type": "string", "description": "이 질문으로 확인하려는 것 (UI 비노출)"},
                        "question": STR,
                    },
                },
            },
        },
    )


# ===========================================================================
# 3. 후속 질문 답변 평가관
# ===========================================================================

PT_QA_EVALUATOR = env.from_string(
    persona("이 단계의 목적은 PT 발표 후 후속 질문에 대한 지원자의 답변을 **판정**하고 짧게 코칭하는 것입니다.")
    + "\n"
    + _INPUT_RULES
    + "\n"
    + _OBSERVED_SCALE
    + ANCHOR_BLOCK
    + """
# 과제명
{{ task.title }} ({{ task.track }})

# 이 질문이 확인하려는 평가준거
{% if criterion %}
[{{ criterion.id }}] {{ criterion.text }}
{% else %}
(특정 평가준거 없음: 발표 주장의 근거·한계·대안을 확인하는 일반 질문)
{% endif %}

# 질문 의도
{{ intent }}

# 면접관 질문
{{ question }}

# 지원자 답변
<candidate_answer>
{{ answer }}
</candidate_answer>

"""
    + f"""# 판정 절차
## 1단계: 회피·동문서답 (evasive)
"모르겠습니다", "생각해보지 않았습니다" 등 답변 회피이거나, 질문과 전혀 관계없는 답변이면 evasive = true.
후속 질문은 사실 확인용이라 짧은 답이 정상일 수 있습니다. 짧다는 이유만으로 회피로 보지 마십시오.

## 2단계: 평가준거 관찰 (observed)
- evidence: {EVIDENCE_RULE}
- reasoning: {REASONING_RULE}
- observed: 위 "관찰 수준 판단 기준"에 따라 full / mostly / partial / none
- evasive = true 이면 observed = "none".
- {BLIND_SCORING_RULE}

## 3단계: 코칭 피드백
- feedback: 답변에서 좋았던 점과 부족했던 점을 2~3문장으로.
- better_answer_direction: 이 질문에 더 좋은 답변을 하려면 어떤 내용을 어떤 순서로 말하면 좋은지 2~3문장으로 안내.
  모범 답안 전문을 쓰지 말고, 방향과 포함할 요소를 제시하십시오.
{FEEDBACK_COMMON_RULES}
"""
    + OUTPUT_RULE
)

PT_QA_EVALUATOR_SCHEMA = strict_schema(
    "pt_qa_evaluation",
    {
        "evasive": BOOL,
        "evidence": STR,
        "reasoning": STR,
        "observed": enum(OBSERVED_LEVELS),
        "feedback": STR,
        "better_answer_direction": STR,
    },
)

TEMPERATURE = {"evaluator": 0, "question_generator": 0.3, "qa_evaluator": 0}


def all_schemas(data: dict) -> list[StrictSchema]:
    """검증용: 모든 과제의 스키마."""
    out = [PT_QA_EVALUATOR_SCHEMA]
    for t in data["tasks"]:
        out += [presentation_schema(t, data), question_generator_schema(t)]
    return out


def target_criteria_for_questions(task: dict, presentation: dict, observed_value: dict[str, int]) -> list[dict]:
    """후속 질문 대상: full이 아닌 평가준거를 none → partial → mostly 순으로."""
    value = observed_value
    text = criterion_texts(task)
    rows = [
        {"id": c["id"], "observed": c["observed"], "text": text[c["id"]]}
        for c in presentation["criteria"]
        if c["observed"] != "full" and c["id"] in text
    ]
    return sorted(rows, key=lambda r: value[r["observed"]])


def _units(task: dict, criteria_seed: int | None) -> list[dict]:
    return [
        shuffled_unit(jc, None if criteria_seed is None else criteria_seed + i)
        for i, jc in enumerate(task["job_competencies"])
    ]


def render_evaluator(
    data: dict,
    task: dict,
    transcript: str,
    duration_sec: int,
    limit_sec: int = 300,
    memo: str = "",
    candidate_documents: str = "",
    criteria_seed: int | None = None,
) -> str:
    """criteria_seed를 주면 준거 순서를 섞어 렌더링 (후광효과 측정용)."""
    bc_name = task["basic_competency"]
    return PT_PRESENTATION_EVALUATOR.render(
        task=task,
        units=_units(task, criteria_seed),
        bc_name=bc_name,
        bc=data["basic_competencies"][bc_name],
        transcript=transcript,
        duration_sec=duration_sec,
        limit_sec=limit_sec,
        memo=memo,
        candidate_documents=candidate_documents,
        anchors=anchor_examples(data),
        artifact_label=ARTIFACT_LABEL.get(task["requires_artifact"], ""),
    )


def render_question_generator(
    data: dict,
    task: dict,
    transcript: str,
    presentation: dict,
    num_questions: int,
    memo: str = "",
    candidate_documents: str = "",
) -> str:
    return PT_QUESTION_GENERATOR.render(
        task=task,
        units=task["job_competencies"],
        transcript=transcript,
        memo=memo,
        candidate_documents=candidate_documents,
        target_criteria=target_criteria_for_questions(task, presentation, data["_scoring"]["observed_value"]),
        num_questions=num_questions,
    )


def render_qa_evaluator(data: dict, task: dict, q: dict, answer: str) -> str:
    text = criterion_texts(task)
    cid = q["target_criterion_id"]
    criterion = {"id": cid, "text": text[cid]} if cid in text else None
    return PT_QA_EVALUATOR.render(
        task=task,
        criterion=criterion,
        intent=q["intent"],
        question=q["question"],
        answer=answer,
        anchors=anchor_examples(data),
    )
