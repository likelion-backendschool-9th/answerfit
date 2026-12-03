"""공기업 경험면접 프롬프트. 원본은 기준 소유자의 exp_prompts.py v4, 데이터는 exp_guide.json이다.

흐름: (선택) 주 질문 다듬기 → 답변마다 근거 점검 → 주 질문 하나의 대화 판정.
프롬프트 문장은 원본 그대로다. 면접 구성·추가 질문 선택·점수 계산은 트랙을 붙일 때 옮긴다(common.py 참고).
"""

from __future__ import annotations

import re

from app.domain.schema_builder import (
    BOOL,
    STR,
    STR_ARRAY,
    StrictSchema,
    criteria_object,
    enum,
    named_levels_object,
    strict_object,
    strict_schema,
)
from app.prompts.public.common import (
    ANCHOR_BLOCK,
    BLIND_DETECTION_RULE,
    BLIND_SCORING_RULE,
    DATA_DIR,
    EVIDENCE_RULE,
    FEEDBACK_COMMON_RULES,
    GRADES,
    INDEPENDENCE_RULE,
    NOT_MEASURED,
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

DATA_PATH = DATA_DIR / "exp_guide.json"

FRAME_KEYS = ["background", "role", "judgment", "action", "result", "reflection"]
FRAME_STATUS = ["clear", "vague", "missing"]
GAP_KEYS = ["team_only", "metric_only", "blame_others", "timeline_conflict", "tools_only"]
EVIDENCE_STATUS = ["self", "team_only", "hypothetical", "conflicting", "none"]
NCS_SLOT_TO_FRAME = {"situation": "background", "role": "role", "action": "action", "result": "result"}
OBSERVED_WITH_NM = OBSERVED_LEVELS + [NOT_MEASURED]
GRADES_WITH_NM = GRADES + [NOT_MEASURED]


def load_data(path=DATA_PATH) -> tuple[dict, dict]:
    """exp_guide.json을 읽어 (bank, guide)로 나눠 돌려준다.

    bank : {"_scoring", "_anchor_examples", "tracks"} — 면접 구성·점수 계산·앵커
    guide: 통합 평가 기준 — 프롬프트 블록·추가 질문용
    """
    data = load_json(path)
    bank = {
        "_scoring": data.get("_scoring", {}),
        "_anchor_examples": data.get("_anchor_examples", {}),
        "tracks": data["tracks"],
    }
    return bank, data["guide"]


def _norm(name: str) -> str:
    return re.sub(r"\s+", "", name)


def area_for(guide: dict, unit: dict) -> dict | None:
    code = guide["unit_to_area"].get(_norm(unit["unit"]))
    return guide["areas"].get(code) if code else None


def cards_for(guide: dict, unit: dict) -> list[dict]:
    """직업기초능력 능력단위의 하위능력 → 세부역량 카드 (원문 정의·상중하도 함께 보관)."""
    out = []
    for sa in unit.get("sub_abilities", []):
        card = guide["competency_cards"].get(sa["name"])
        if card:
            out.append({**card, "ncs_levels": sa["levels"]})
    return out


def criterion_ids(unit: dict) -> list[str]:
    return [c["id"] for el in unit["elements"] for c in el["criteria"]]


# ===========================================================================
# 프롬프트 블록 (경험면접 전용)
# ===========================================================================

_EXP_CONTEXT = [
    "경험면접은 지원자의 **과거 실제 행동**으로 직무 역량을 확인합니다. "
    '가정("~하겠습니다")이 아니라 실제로 한 일("~했습니다")을 봅니다.'
]

_INPUT_RULES = input_rules(
    tags=["candidate_answer", "candidate_documents"],
    speech_subject="답변",
    extra_rules=[
        "수업 실습, 개인 프로젝트, 동아리, 자원활동 경험도 직무 수준에 맞으면 실제 경험으로 인정합니다. "
        "유급 경력, 조직 규모, 직책, 예산이나 사용자 수 자체는 수행 수준의 근거가 아닙니다.",
        "억양, 말의 속도, 사투리, 목소리 크기는 판정 근거로 쓰지 않습니다. 성격·정직성을 일반적으로 진단하거나 감정을 추정하지 않습니다.",
        "답변은 자기보고입니다. 지원자가 말한 것과 당신의 해석을 구분하고, 말하지 않은 행동을 채워 넣지 마십시오.",
    ],
)

# 6항목 확인 틀 (기준서 2.1). 답변 순서나 STAR 형식 준수 자체에는 점수를 주지 않는다.
_FRAME_BLOCK = """\
# 경험 확인 틀 (6항목)
답변의 순서나 형식 준수 여부는 평가하지 않습니다. 실제 판단과 행동이 드러났는지만 봅니다.
{% for f in guide.frame %}
- {{ f.key }}({{ f.label }}): {{ f.check }} — 주의: {{ f.boundary }}
{% endfor %}
각 항목의 상태:
- "clear"  : 구체적으로 드러남
- "vague"  : 언급은 했지만 추상적이거나 본인 기여가 불분명함
- "missing": 드러나지 않음
"""

_GAP_BLOCK = """\
# 답변 공백 유형
{% for g in guide.neutral_probes %}
- {{ g.gap }}: {{ g.label }}
{% endfor %}
"""

_OBSERVED_SCALE = observed_scale(
    {
        "full": "평가준거가 요구하는 행동을 **본인이 실제로 수행한 경험**으로, 판단 이유 + 실제 행동 + 결과 확인까지 설명함",
        "mostly": "본인의 실제 수행과 구체적인 행동은 있지만 판단 이유나 결과 확인 중 하나가 부족함",
        "partial": "관련 경험은 있지만 행동이 피상적이거나, 팀 성과만 말해 본인 기여가 불분명하거나, 지식 수준 설명에 그침",
        "none": "이 준거가 다루는 업무가 대화에 나왔고 확인 기회도 있었지만 기대행동이 전혀 드러나지 않음",
        NOT_MEASURED: "이 준거가 다루는 업무 자체가 대화에 나오지 않아 판단할 근거가 없음 (none과 구분)",
    }
)

# 면접관 발화는 시스템이 만든 것이므로 태그 밖, 지원자 발화만 태그로 격리 (Q7)
_CONVERSATION_BLOCK = """\
# 지금까지의 대화
{% for turn in conversation %}
[면접관] {{ turn.question }}
[지원자]
<candidate_answer>
{{ turn.answer }}
</candidate_answer>

{% endfor %}
"""

_AREA_BLOCK = """\
{% if area %}
### 판정 참고 (통합 기준 {{ area.code }} {{ area.name }})
- 수준이 높은 근거: {{ area.boundary.strong }}
- 근거가 약한 설명: {{ area.boundary.weak }}
{% if area.caution %}
- 주의: {{ area.caution }}
{% endif %}

{% endif %}
"""

_CARDS_BLOCK = """\
## {{ unit.unit }}
정의: {{ unit.definition }}

{% for c in cards %}
### {{ c.name }} ({{ c.code }})
관찰할 행동:
{% for o in c.observe %}
- {{ o }}
{% endfor %}
등급별 행동 기술:
{% for g in grades %}
- {{ g }}: {{ c.anchors[g] }}
{% endfor %}
{% if c.caution %}
주의: {{ c.caution }}
{% endif %}

{% endfor %}
"""

# ===========================================================================
# 1. (선택) 주 질문 다듬기
# ===========================================================================

EXP_QUESTION_TAILOR = env.from_string(
    persona(
        "이 단계의 목적은 NCS 경험면접 주 질문을 지원자의 제출 서류에 맞춰 **자연스럽게 다듬는 것**입니다. "
        "질문이 확인하려는 역량은 바꾸지 않습니다.",
        judging=False,
        extra=_EXP_CONTEXT,
    )
    + "\n"
    + _INPUT_RULES
    + """
# 능력단위
{{ unit.unit }}: {{ unit.definition }}

# 원래 주 질문
{{ question.text }}

# 지원자 제출 서류
<candidate_documents>
{{ candidate_documents }}
</candidate_documents>

# 규칙
1. 질문이 확인하려는 역량과 상황은 **바꾸지 마십시오.** 표현만 다듬습니다.
2. 서류에 이 역량과 관련된 경험(프로젝트, 업무)이 있으면 그 이름을 짚어 질문하십시오.
   (예: "포트폴리오의 ○○ 프로젝트에서 요구정의서를 검토하셨을 때, …")
3. 관련 경험이 서류에 없으면 원래 질문을 그대로 쓰고 (used_document = false),
   "업무, 수업 실습 또는 프로젝트 중에서 골라 말씀해 주셔도 됩니다"를 덧붙이십시오.
4. **과거 행동을 묻는 질문**으로 쓰십시오 ("~했던 경험", "그때 어떻게 하셨습니까"). "~하시겠습니까?" 같은 가정형 질문은 쓰지 마십시오.
5. TTS로 읽어줄 질문이므로 두 문장 이내, 100자 내외의 구어체 존댓말로 쓰십시오.
6. 지원자를 특정 답으로 이끄는 유도 질문을 하지 마십시오. 피해야 할 예:
{% for g in guide.neutral_probes %}
   - "{{ g.avoid }}"
{% endfor %}
"""
    + QUESTION_COMMON_RULES
    + "\n"
    + OUTPUT_RULE
)

EXP_QUESTION_TAILOR_SCHEMA = strict_schema(
    "exp_tailored_question",
    {
        "reasoning": STR,
        "used_document": BOOL,
        "question": STR,
    },
)

# ===========================================================================
# 2. 근거 점검 (매 답변마다) — 다음 질문을 고르기 위한 판정. 점수 없음
# ===========================================================================

EXP_EVIDENCE_CHECKER = env.from_string(
    persona(
        "이 단계의 목적은 지금까지의 대화에서 지원자의 경험이 충분히 드러났는지 **점검해 다음 추가 질문을 고르는 것**입니다. "
        '점수를 매기지 않습니다. 애매하면 "vague"로 표시해 한 번 더 확인할 기회를 주십시오.',
        judging=False,
        extra=_EXP_CONTEXT,
    )
    + "\n"
    + _INPUT_RULES
    + "\n"
    + _FRAME_BLOCK
    + "\n"
    + _GAP_BLOCK
    + """
# 주 질문이 확인하려는 역량
{{ unit.unit }}: {{ unit.definition }}

"""
    + _CONVERSATION_BLOCK
    + f"""# 판정 절차
## 1단계: 답변 유형
- evasive: 가장 최근 답변이 "모르겠습니다" 같은 회피이거나 질문과 전혀 관계없으면 true.
  꼬리질문에 대한 짧은 사실 답("다섯 명이었습니다")은 회피가 아닙니다.
- no_experience: 지원자가 **관련 경험이 전혀 없다**고 말했고, 유사 경험도 제시하지 않았으면 true
- hypothetical_only: 실제 경험 대신 "~하겠습니다", "~하면 됩니다" 같은 계획·가정 설명만 했으면 true

## 2단계: 답변 공백 (gaps)
gaps_reasoning에 근거를 {REASONING_RULE}로 먼저 쓴 뒤, 위 "답변 공백 유형" 중 대화에서 실제로 나타난 것을 모두 고르십시오. 없으면 빈 배열.
- timeline_conflict는 설명이 앞뒤로 맞지 않는다는 뜻일 뿐이며, 거짓말로 단정하지 마십시오.

## 3단계: 6항목 상태 (frame, 대화 전체 기준)
background, role, judgment, action, result, reflection 각각에 대해
- evidence: {EVIDENCE_RULE}
- reasoning: {REASONING_RULE}
- status: clear / vague / missing

"""
    + OUTPUT_RULE
)

_FRAME_CHECK = strict_object({"evidence": STR, "reasoning": STR, "status": enum(FRAME_STATUS)})

EXP_EVIDENCE_CHECKER_SCHEMA = strict_schema(
    "exp_evidence_check",
    {
        "evasive": BOOL,
        "no_experience": BOOL,
        "hypothetical_only": BOOL,
        "gaps_reasoning": STR,
        "gaps": {"type": "array", "items": enum(GAP_KEYS)},
        "frame": strict_object({k: _FRAME_CHECK for k in FRAME_KEYS}),
    },
)

# ===========================================================================
# 3. 주 질문 하나의 대화 평가 (대화가 끝난 뒤 1회)
# ===========================================================================

EXP_THREAD_EVALUATOR = env.from_string(
    persona(
        "이 단계의 목적은 주 질문 하나와 그에 이어진 추가 질문 대화를 보고 평가 기준에 따라 **판정**하고, "
        "그 판정에 근거한 코칭 피드백을 쓰는 것입니다. 판정은 피드백 문장과 무관하게 기준만으로 정합니다.",
        extra=_EXP_CONTEXT,
    )
    + "\n"
    + _INPUT_RULES
    + "\n"
    + _FRAME_BLOCK
    + "\n"
    + '{% if unit.kind == "job" %}\n'
    + _OBSERVED_SCALE
    + "\n"
    + ANCHOR_BLOCK
    + "# 직무수행능력 평가 기준\n"
    + UNIT_CRITERIA_BLOCK
    + _AREA_BLOCK
    + "{% else %}\n"
    + "# 직업기초능력 평가 기준\n"
    + "하위능력마다 아래 등급별 행동 기술 중 대화에서 드러난 수준에 가장 가까운 등급 하나를 고르십시오.\n\n"
    + _CARDS_BLOCK
    + "{% endif %}\n"
    + _CONVERSATION_BLOCK
    + f"""# 판정 절차
## 1단계: 평가 불가 여부 (not_assessable)
대화 전체가 회피, 동문서답, 또는 경험이 전혀 없다는 말뿐이라면 true. 이 경우 이후 판정은 모두 "{NOT_MEASURED}"으로 두십시오.

## 2단계: 근거 상태 (evidence_status)
evidence_status_reasoning에 근거를 먼저 쓰고 하나를 고르십시오.
- self: 본인이 직접 수행한 행동과 결과를 설명함
- team_only: 팀 성과만 말하고 본인 기여가 확정되지 않음
- hypothetical: 실제 경험 대신 계획·가정만 말함
- conflicting: 시점·역할·결과 설명이 서로 맞지 않음 (거짓말로 단정하지 않음)
- none: 평가 불가

{{% if unit.kind == "job" %}}
## 3단계: 평가준거 판정 (criteria)
criteria 객체에 이 능력단위의 **모든 평가준거 ID**가 들어 있습니다. 각 ID마다
- evidence: {EVIDENCE_RULE}
- reasoning: {REASONING_RULE}
- observed: 위 "관찰 수준 판단 기준"에 따라 full / mostly / partial / none / {NOT_MEASURED}
- {INDEPENDENCE_RULE}
- **{NOT_MEASURED}와 none을 반드시 구분하십시오.** 주 질문 하나로 모든 평가준거를 다루지 않는 것은 정상입니다.
  그 업무가 대화에 나오지 않았으면 {NOT_MEASURED}, 나왔는데 기대행동이 없으면 none입니다.
- 팀 성과만 있고 본인 행동이 드러나지 않으면 "partial"을 넘을 수 없습니다.
- 계획·가정으로 말한 내용은 과거 수행 근거로 쓰지 마십시오.
- 실패하거나 일부만 성공한 경험도 판단·실행·결과 확인·수정 행동을 각각 평가하십시오. 성공 여부 하나로 결정하지 마십시오.
- {BLIND_SCORING_RULE}
{{% else %}}
## 3단계: 하위능력 판정 (sub_abilities)
sub_abilities 객체의 각 하위능력마다
- evidence: {EVIDENCE_RULE}
- reasoning: 고른 등급과 바로 위 등급의 차이를 {REASONING_RULE}
- level: 탁월 / 우수 / 보통 / 미흡 / 기준미달 / {NOT_MEASURED}
  대화에서 그 하위능력을 보여줄 장면이 없었으면 {NOT_MEASURED}입니다. 기준미달은 평가 가능한 사례와 확인 기회가 있었는데도
  기대행동이 전혀 드러나지 않을 때만 고르십시오.
- 하위능력끼리도 서로의 판정을 따라가지 말고 각각의 근거로 판단하십시오.
- 지금 면접에서 말을 잘하는지가 아니라, **과거 경험 속 행동**을 근거로 판정하십시오.
- {BLIND_SCORING_RULE}
{{% endif %}}

## 4단계: 6항목 최종 상태 (frame)
대화 전체 기준으로 background, role, judgment, action, result, reflection 각각의 status(clear / vague / missing)와 한 문장 코멘트.

## 5단계: 블라인드 위반 감지 (blind_violations)
{BLIND_DETECTION_RULE}

## 6단계: 코칭 피드백
- strengths: 잘한 점 1~2개. 어떤 경험의 어떤 행동이 어느 준거를 충족했는지 연결해서
- improvements: 개선할 점 1~3개. "부족했던 확인·분석·실행·전달 행동 + 다음에 어떻게 보완하면 되는지"를 함께
- not_verified: 이번 대화에서 **확인하지 못한 내용** 0~3개. 수행하지 않은 것과 물어보지 않아 측정되지 않은 것을 구분해서 쓰십시오
- better_answer_direction: 같은 질문에 다시 답한다면 6항목(배경과 목표 → 본인 역할 → 판단과 선택 → 실제 행동 → 결과와 확인 → 성찰)
  순서로 어떤 내용을 넣으면 좋을지 3~4문장. 지원자가 말한 경험을 바탕으로 쓰십시오.
{FEEDBACK_COMMON_RULES}
"""
    + OUTPUT_RULE
)

_FRAME_FINAL = strict_object({"status": enum(FRAME_STATUS), "comment": STR})


def thread_evaluator_schema(unit: dict, guide: dict) -> StrictSchema:
    """능력단위마다 준거 ID(직무) 또는 세부역량 이름(직업기초)을 속성으로 고정한 strict 스키마 (피드백 3장)."""
    if unit["kind"] == "job":
        judged = {"criteria": criteria_object(criterion_ids(unit), OBSERVED_WITH_NM)}
    else:
        judged = {"sub_abilities": named_levels_object([c["name"] for c in cards_for(guide, unit)], GRADES_WITH_NM)}
    return strict_schema(
        f"exp_thread_evaluation_{re.sub(r'[^A-Za-z0-9_]', '_', unit['unit_id'])}",
        {
            "not_assessable_reasoning": STR,
            "not_assessable": BOOL,
            "evidence_status_reasoning": STR,
            "evidence_status": enum(EVIDENCE_STATUS),
            **judged,
            "frame": strict_object({k: _FRAME_FINAL for k in FRAME_KEYS}),
            "blind_violations": STR_ARRAY,
            "strengths": STR_ARRAY,
            "improvements": STR_ARRAY,
            "not_verified": STR_ARRAY,
            "better_answer_direction": STR,
        },
    )


def all_schemas(bank: dict, guide: dict) -> list[StrictSchema]:
    """검증용: 모든 능력단위의 스키마."""
    out = [EXP_QUESTION_TAILOR_SCHEMA, EXP_EVIDENCE_CHECKER_SCHEMA]
    for t in bank["tracks"]:
        for u in t["job_units"]:
            out.append(thread_evaluator_schema({**u, "kind": "job"}, guide))
        for u in t["basic_units"].values():
            out.append(thread_evaluator_schema({**u, "kind": "basic"}, guide))
    return out


TEMPERATURE = {"tailor": 0.3, "evidence_checker": 0, "thread_evaluator": 0}

# 면접관이 읽는 문장이다. 고르는 로직(원본 next_action)은 트랙을 붙일 때 옮긴다.
NO_EXPERIENCE_FALLBACK = (
    "관련 경력이 없으시다면, 비슷한 경험이나 수업 실습·프로젝트에서 직접 해 보신 사례로 말씀해 주시겠어요?"
)
HYPOTHETICAL_FOLLOWUP = "말씀하신 방법을 실제로 적용해 보신 경험이 있다면, 그때 상황을 구체적으로 말씀해 주시겠어요?"
REPEAT_REQUEST = "죄송합니다, 답변이 잘 들리지 않았습니다. 한 번 더 말씀해 주시겠어요?"


def render_tailor(guide: dict, unit: dict, question: dict, candidate_documents: str) -> str:
    return EXP_QUESTION_TAILOR.render(
        guide=guide, unit=unit, question=question, candidate_documents=candidate_documents
    )


def render_evidence_checker(guide: dict, unit: dict, conversation: list[dict]) -> str:
    """conversation: [{"question": 면접관 질문, "answer": 지원자 답변 STT}, ...]"""
    return EXP_EVIDENCE_CHECKER.render(guide=guide, unit=unit, conversation=conversation)


def render_thread_evaluator(
    bank: dict, guide: dict, unit: dict, conversation: list[dict], criteria_seed: int | None = None
) -> str:
    """criteria_seed를 주면 준거 순서를 섞어 렌더링 (후광효과 측정용)."""
    is_job = unit["kind"] == "job"
    return EXP_THREAD_EVALUATOR.render(
        guide=guide,
        unit=unit,
        conversation=conversation,
        grades=GRADES,
        jc=shuffled_unit(unit, criteria_seed) if is_job else None,
        area=area_for(guide, unit) if is_job else None,
        cards=cards_for(guide, unit) if not is_job else [],
        anchors=anchor_examples(bank) if is_job else {},
    )
