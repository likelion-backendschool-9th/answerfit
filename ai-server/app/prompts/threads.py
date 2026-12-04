"""경험과 인성 면접이 함께 쓰는 최종 판정 프롬프트와 스키마."""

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
    blind_detection_rule,
    blind_scoring_rule,
    conversation_block,
    env,
    feedback_common_rules,
    input_rules,
    observed_scale,
    persona,
)
from app.prompts.data import ESCAPE_RULE, OUTPUT_RULE
from app.rubrics.models import RubricBundle, Unit

_OBSERVED_DESCRIPTIONS: dict[str, str] = {
    ObservedLevel.FULL: "준거의 행동이 구체적인 근거와 함께 온전히 드러남",
    ObservedLevel.MOSTLY: "준거의 행동이 대부분 드러나지만 일부가 빠지거나 덜 구체적임",
    ObservedLevel.PARTIAL: "일부만 드러나거나 일반론에 그침. 팀 성과만 말하고 본인 행동이 없으면 여기까지",
    ObservedLevel.NONE: "질문이 물었거나 말할 기회가 있었는데 드러나지 않음",
    ObservedLevel.NOT_OBSERVED: "대화에서 묻지 않아 드러날 기회가 없었음. 물었는데 못 답한 것은 none",
}


def render_thread_evaluation(
    bundle: RubricBundle,
    units: Sequence[Unit],
    conversation: Sequence[tuple[QuestionKind, str, str]],
    *,
    prompt_id: str,
    prompt_version: str,
    purpose: str,
    input_rule: str,
    context: str = "",
    basis_rule: str = "실제로 한 일이면 ACTUAL, 계획이나 가정이면 HYPOTHETICAL.",
    feedback_rules: Sequence[str] = (),
    banned_words: str = "점수 숫자나 등급 표현",
    delivery_keys: Mapping[str, str] = DELIVERY_KEYS,
    is_retry: bool,
) -> RenderedPrompt:
    """units는 준거 순서를 섞은 목표 능력단위다. is_retry면 피드백의 금지 표현을 다시 알린다."""
    # 첫 문장은 STT 구문 목록 설정이라 판정에 쓰지 않는다.
    stt_rules = bundle.common.rules["_stt_rules"][1:]
    level_guide = bundle.type_rubric.level_guide
    anchors = env.from_string(ANCHOR_BLOCK).render(anchors=anchor_examples(bundle.type_rubric.anchor_examples)).strip()
    unit_blocks = "".join(
        env.from_string(UNIT_CRITERIA_BLOCK + LEVEL_GUIDE_BLOCK).render(jc=unit, level_guide=level_guide)
        for unit in units
    )
    delivery = env.from_string(BASIC_COMPETENCY_BLOCK).render(
        bc=bundle.basic_competency, bc_name=bundle.task.basic_competency
    )
    delivery_names = ", ".join(f"{key}={name}" for name, key in delivery_keys.items())
    system = f"""\
{persona(bundle.profile, purpose)}
{input_rules(["answer"], "답변", stt_rules, extra_rules=[input_rule, ESCAPE_RULE])}
{context}{observed_scale(_OBSERVED_DESCRIPTIONS)}
{anchors + chr(10) + chr(10) if anchors else ""}# 목표 능력단위
{unit_blocks}
# 기본 역량
{delivery}
# 판정 절차
1. off_topic: 메인 답변이 메인 질문과 무관한 동문서답이면 true. 짧거나 부족한 답은 무관한 것이 아닙니다.
   off_topic_reasoning을 먼저 쓰십시오. {REASONING_RULE}
2. criteria: 준거마다 evidence → reasoning → basis → observed 순서로 쓰십시오. {INDEPENDENCE_RULE}
   - evidence: {EVIDENCE_RULE}
   - reasoning: {REASONING_RULE}
   - basis: {basis_rule}
   - 팀 성과만 말하고 본인 행동이 없으면 partial을 넘기지 마십시오.
3. delivery: {delivery_names}. evidence와 reasoning은 준거와 같은 규칙으로 쓰십시오.
   - level은 상, 중, 하 중에서 고르고, 해당 행동이 전혀 없으면 none, 판단할 만큼 답변이 없으면 not_observed.
4. blind_violations: {blind_detection_rule(bundle.profile)}
   - {blind_scoring_rule(bundle.profile)}
5. feedback: 아래 규칙으로 쓰십시오.

# 피드백 규칙
{feedback_common_rules(bundle.common.rules["_feedback_rules"])}\
{"".join(f"- {rule}{chr(10)}" for rule in feedback_rules)}\
- summary: 전체 총평. strengths: 잘한 점. improvements: 개선할 점. question_intent: 이 질문의 의도.
- better_answer_direction: 다시 답한다면 어떤 방향이 좋은지. study_keywords: 더 공부할 키워드.
- not_verified: 이번 대화에서 확인하지 못한 점. 없으면 빈 배열.

{OUTPUT_RULE}"""
    user = conversation_block(conversation)
    if is_retry:
        user += f"\n\n앞선 출력의 피드백에 {banned_words}이 있었습니다. 이번에는 쓰지 마십시오."
    return RenderedPrompt(prompt_id, prompt_version, system, user, bundle.version)


def thread_evaluation_schema(
    prompt_id: str, units: Iterable[Unit], delivery_keys: Mapping[str, str] = DELIVERY_KEYS
) -> StrictSchema:
    """목표 준거만이 아니라 목표 능력단위의 모든 준거를 판정한다."""
    criterion_ids = [criterion_id for unit in units for criterion_id in unit.criterion_ids]
    return strict_schema(
        prompt_id,
        {
            "off_topic_reasoning": STR,
            "off_topic": BOOL,
            "criteria": criteria_object(criterion_ids, ObservedLevel, with_basis=True),
            "delivery": named_levels_object(delivery_keys.values(), DELIVERY_LEVELS),
            "blind_violations": STR_ARRAY,
            "feedback": strict_object(
                {
                    "summary": STR,
                    "strengths": STR_ARRAY,
                    "improvements": STR_ARRAY,
                    "question_intent": STR,
                    "better_answer_direction": STR,
                    "study_keywords": STR_ARRAY,
                    "not_verified": STR_ARRAY,
                }
            ),
        },
    )
