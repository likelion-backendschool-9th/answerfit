"""CS 면접 프롬프트와 스키마."""

from collections.abc import Iterable, Mapping, Sequence

from app.domain.schema_builder import (
    BOOL,
    STR,
    STR_ARRAY,
    StrictSchema,
    criteria_object,
    named_levels_object,
    strict_object,
    strict_schema,
)
from app.domain.text import escape_data
from app.enums import ObservedLevel, QuestionKind
from app.prompts.base import RenderedPrompt
from app.prompts.blocks import (
    ANCHOR_BLOCK,
    BASIC_COMPETENCY_BLOCK,
    DELIVERY_KEYS,
    DELIVERY_LEVELS,
    EVIDENCE_RULE,
    INDEPENDENCE_RULE,
    LEVEL_GUIDE_BLOCK,
    REASONING_RULE,
    UNIT_CRITERIA_BLOCK,
    anchor_examples,
    blind_scoring_rule,
    conversation_block,
    env,
    feedback_common_rules,
    input_rules,
    observed_scale,
    persona,
    question_common_rules,
)
from app.prompts.data import ESCAPE_RULE, OUTPUT_RULE
from app.rubrics.models import RubricBundle, Unit

TURN_PROMPT_ID = "cs_turn_evaluation"
TURN_PROMPT_VERSION = "v1"
FEEDBACK_PROMPT_ID = "cs_thread_feedback"
FEEDBACK_PROMPT_VERSION = "v2"
_OBSERVED_DESCRIPTIONS: dict[str, str] = {
    ObservedLevel.FULL: "준거를 온전히 충족함",
    ObservedLevel.MOSTLY: "준거를 대부분 충족하지만 일부가 빠지거나 덜 구체적임",
    ObservedLevel.PARTIAL: "일부만 충족함",
    ObservedLevel.NONE: "질문이 물었는데 충족하지 못했거나 틀림",
    ObservedLevel.NOT_OBSERVED: "질문이 묻지 않아 드러날 기회가 없었음. 물었는데 못 답한 것은 none",
}


def turn_prompt(
    bundle: RubricBundle,
    units: Sequence[Unit],
    *,
    category: str,
    question: str,
    model_answer: str,
    keywords: Mapping[str, str],
    conversation: Sequence[tuple[QuestionKind, str, str]],
    needs_drafts: bool,
) -> RenderedPrompt:
    """units는 LLM이 판정할 능력단위, conversation의 마지막이 현재 턴이다. 키워드와 전달력은 메인 턴에서만 본다."""
    is_main = conversation[-1][0] is QuestionKind.MAIN
    common_rules = bundle.common.rules
    purpose = "CS 면접의 답변 하나를 판정합니다. 모범답안을 기준으로 개념 정확성을 봅니다."
    current_rule = "이전 답변은 맥락으로만 보고, **마지막 답변만** 판정하십시오. 인용도 마지막 답변에서만 하십시오."
    # 첫 문장은 STT 구문 목록 설정이라 판정에 쓰지 않는다.
    rules = input_rules(
        ["answer"],
        "답변",
        common_rules["_stt_rules"][1:],
        "뮤택스 → 뮤텍스",
        [*common_rules["_keyword_rules"], current_rule, ESCAPE_RULE],
    )
    anchors = env.from_string(ANCHOR_BLOCK).render(anchors=anchor_examples(bundle.type_rubric.anchor_examples)).strip()
    unit_blocks = "".join(
        env.from_string(UNIT_CRITERIA_BLOCK + LEVEL_GUIDE_BLOCK).render(
            jc=unit, level_guide=bundle.type_rubric.level_guide
        )
        for unit in units
    )
    sections = [
        persona(bundle.profile, purpose),
        rules,
        observed_scale(_OBSERVED_DESCRIPTIONS),
        *([anchors + "\n"] if anchors else []),
        f"# 능력단위\n{unit_blocks}",
        *([f"# 기본 역량\n{_delivery(bundle)}"] if is_main else []),
        _procedure(bundle, is_main, needs_drafts),
        OUTPUT_RULE,
    ]
    keyword_list = "".join(f"- {key}: {escape_data(keyword)}\n" for key, keyword in keywords.items())
    material = [
        f"# 문제\n카테고리: {escape_data(category)}\n{escape_data(question)}\n",
        f"# 모범답안\n{escape_data(model_answer)}\n",
        f"# 필수 키워드\n{keyword_list}",
        f"# 대화\n{conversation_block(conversation)}",
    ]
    return RenderedPrompt(TURN_PROMPT_ID, TURN_PROMPT_VERSION, "\n".join(sections), "\n".join(material), bundle.version)


def turn_schema(
    criterion_ids: Iterable[str], keyword_ids: Iterable[str], *, is_main: bool, needs_drafts: bool
) -> StrictSchema:
    keyword = strict_object({"evidence": STR, "matched": BOOL})
    properties = {
        "off_topic_reasoning": STR,
        "off_topic": BOOL,
        **({"keyword_check": strict_object({key: keyword for key in keyword_ids})} if is_main else {}),
        "criteria": criteria_object(criterion_ids, ObservedLevel),
        "misconceptions": STR_ARRAY,
    }
    if is_main:
        properties["delivery"] = named_levels_object(DELIVERY_KEYS.values(), DELIVERY_LEVELS)
    if needs_drafts:
        properties["follow_up_drafts"] = strict_object({"deepen": STR, "supplement": STR})
    return strict_schema(TURN_PROMPT_ID, properties)


def feedback_prompt(
    bundle: RubricBundle,
    *,
    category: str,
    question: str,
    model_answer: str,
    matched: Sequence[str],
    missing: Sequence[str],
    late_matched: Sequence[str],
    levels: Sequence[tuple[str, str]],
    evidences: Sequence[tuple[str, str]],
    misconceptions: Sequence[str],
    conversation: Sequence[tuple[QuestionKind, str, str]],
    is_off_topic: bool,
    is_excellent: bool,
    is_retry: bool,
) -> RenderedPrompt:
    """levels와 evidences는 코드가 확정한 준거 판정이다. LLM은 설명만 쓴다."""
    purpose = "CS 면접의 질문 하나에 대한 코멘트를 씁니다. 판정은 이미 끝났고 여기서 바꾸지 않습니다."
    criteria = {
        criterion.id: criterion.text
        for unit in bundle.task.job_competencies
        for element in unit.elements
        for criterion in element.criteria
    }
    situation = []
    if is_off_topic:
        situation.append("메인 답변이 질문과 무관했습니다. 놓친 점을 먼저 쓰십시오.")
    if is_excellent:
        situation.append("부족한 점이 거의 없습니다. 좋았던 점을 짚고 심화 주제를 하나만 제안하십시오.")
    system = f"""\
{persona(bundle.profile, purpose, judging=False)}
{input_rules(["answer"], "답변", bundle.common.rules["_stt_rules"][1:], extra_rules=[ESCAPE_RULE])}
# 작성 규칙
- 확정 판정을 바꾸거나 다시 판정하지 말고 설명만 쓰십시오.
- full, mostly 같은 관찰 수준 이름과 U1-C1 같은 준거 ID를 쓰지 마십시오.
{feedback_common_rules(bundle.common.rules["_feedback_rules"])}\
- summary: 전체 총평. strengths: 잘한 점. improvements: 개선할 점.
- interviewer_tip: 면접관 가이드. 질문 의도와 모범답안의 핵심.
- better_answer_direction: 다시 답한다면 어떤 방향이 좋은지.
- study_keywords: 빠진 키워드와 심화 주제.

{OUTPUT_RULE}"""
    sections = [
        f"# 문제\n카테고리: {escape_data(category)}\n{escape_data(question)}\n",
        f"# 모범답안\n{escape_data(model_answer)}\n",
        f"# 키워드\n메인 답변에서 말함: {_join(matched)}\n빠짐: {_join(missing)}\n"
        f"꼬리 답변에서 뒤늦게 말함: {_join(late_matched)}\n",
        "# 확정 판정\n"
        + "".join(f"- [{criterion_id}] {criteria[criterion_id]}: {level}\n" for criterion_id, level in levels)
        + "".join(f"- [{criterion_id}] 근거: {escape_data(text)}\n" for criterion_id, text in evidences),
        f"# 오개념\n{_join(misconceptions)}\n",
        *(["# 참고\n" + "".join(f"- {line}\n" for line in situation)] if situation else []),
        f"# 대화\n{conversation_block(conversation)}",
    ]
    user = "\n".join(sections)
    if is_retry:
        user += "\n\n앞선 출력에 점수 숫자나 등급 표현이 있었습니다. 이번에는 쓰지 마십시오."
    return RenderedPrompt(FEEDBACK_PROMPT_ID, FEEDBACK_PROMPT_VERSION, system, user, bundle.version)


def feedback_schema() -> StrictSchema:
    return strict_schema(
        FEEDBACK_PROMPT_ID,
        {
            "summary": STR,
            "strengths": STR_ARRAY,
            "improvements": STR_ARRAY,
            "interviewer_tip": STR,
            "better_answer_direction": STR,
            "study_keywords": STR_ARRAY,
        },
    )


def _join(items: Sequence[str]) -> str:
    return escape_data(", ".join(items)) or "없음"


def _delivery(bundle: RubricBundle) -> str:
    return env.from_string(BASIC_COMPETENCY_BLOCK).render(
        bc=bundle.basic_competency, bc_name=bundle.task.basic_competency
    )


def _procedure(bundle: RubricBundle, is_main: bool, needs_drafts: bool) -> str:
    policy = bundle.type_rubric.rules["_followup_policy"]
    delivery_keys = ", ".join(f"{key}={name}" for name, key in DELIVERY_KEYS.items())
    lines = [
        "# 판정 절차",
        "- off_topic: 마지막 답변이 질문과 무관한 동문서답이면 true. 틀리거나 부족한 답은 무관한 것이 아닙니다. "
        f"off_topic_reasoning을 먼저 쓰십시오. {REASONING_RULE}",
    ]
    if is_main:
        lines.append(
            "- keyword_check: 필수 키워드마다 해당 개념이 답변에 있는지. "
            "evidence에는 그 개념을 말한 부분을 **글자 그대로** 짧게 인용하고, 없으면 빈 문자열."
        )
    lines += [
        f"- criteria: 준거마다 evidence → reasoning → observed 순서로 쓰십시오. {INDEPENDENCE_RULE}",
        f"  - evidence: {EVIDENCE_RULE}",
        f"  - reasoning: {REASONING_RULE}",
        f"  - {blind_scoring_rule(bundle.profile)}",
        "- misconceptions: 답변에 드러난 오개념. 없으면 빈 배열.",
    ]
    if is_main:
        lines.append(
            f"- delivery: {delivery_keys}. evidence와 reasoning은 준거와 같은 규칙으로 쓰십시오. "
            "해당 행동이 전혀 없으면 none, 판단할 만큼 답변이 없으면 not_observed."
        )
    if needs_drafts:
        lines += [
            "- follow_up_drafts: 어떤 질문을 낼지는 코드가 정하므로 두 초안을 모두 쓰십시오. 한 문장 60자 내외.",
            f"  - deepen: 정답일 때의 심화 질문. {policy['correct']}",
            f"  - supplement: 부분 정답일 때의 보완 질문. {policy['partial']}",
            "  - 빠진 키워드를 직접 말하지 말고, 정답을 암시하지 마십시오.",
            question_common_rules(bundle.profile).rstrip(),
        ]
    return "\n".join(lines) + "\n"
