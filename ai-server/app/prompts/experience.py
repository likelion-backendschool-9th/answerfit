"""경험 면접 프롬프트와 스키마."""

from collections.abc import Iterable, Mapping, Sequence

from app.domain.schema_builder import (
    BOOL,
    STR,
    STR_ARRAY,
    StrictSchema,
    enum,
    strict_object,
    strict_schema,
)
from app.domain.text import escape_data
from app.enums import ClaimType, FitLevel, QuestionKind
from app.prompts.base import RenderedPrompt
from app.prompts.blocks import (
    EVIDENCE_RULE,
    REASONING_RULE,
    UNIT_CRITERIA_BLOCK,
    conversation_block,
    env,
    input_rules,
    persona,
    question_common_rules,
)
from app.prompts.data import ESCAPE_RULE, OUTPUT_RULE, data_block, data_rules, document_block
from app.prompts.threads import render_thread_evaluation
from app.rubrics.models import RubricBundle, Task, Unit
from app.rubrics.rules import QUESTION_RULE_KEYS

QUESTION_PROMPT_ID = "exp_question_generation"
QUESTION_PROMPT_VERSION = "v1"
TURN_CHECK_PROMPT_ID = "exp_turn_check"
TURN_CHECK_PROMPT_VERSION = "v1"
THREAD_EVALUATION_PROMPT_ID = "exp_thread_evaluation"
THREAD_EVALUATION_PROMPT_VERSION = "v1"
NO_COMPETENCY = "NONE"
EXPERIENCE_FIT_PROMPT_ID = "exp_experience_fit"
EXPERIENCE_FIT_PROMPT_VERSION = "v1"
NO_EXPERIENCE = "NONE"
_QUESTION_TAGS = ("document", "experience", "competency", "selected_question", "rejected_question")


def question_prompt(
    bundle: RubricBundle,
    *,
    documents: Sequence[tuple[int, str, str]],
    competencies: Sequence[tuple[int, str]],
    experiences: Sequence[tuple[int, str]],
    selected: Sequence[str],
    rejected: Sequence[tuple[str, str]],
    candidate_count: int,
    required_unit: str | None,
) -> RenderedPrompt:
    """documents는 (ID, 종류, 원문), rejected는 (질문, 탈락 사유)다. required_unit은 아직 못 고른 필수 주 단위다."""
    rules = bundle.type_rubric.rules["_question_rules"]
    question_rules = "".join(f"- {rules[key]}\n" for key in QUESTION_RULE_KEYS)
    units = "".join(env.from_string(UNIT_CRITERIA_BLOCK).render(jc=unit) for unit in bundle.task.job_competencies)
    purpose = "지원자의 서류를 바탕으로 경험 면접의 메인 질문 후보를 만듭니다."
    system = f"""\
{persona(bundle.profile, purpose, judging=False)}
{data_rules(_QUESTION_TAGS)}
# 지원 직무 맥락
{bundle.task.instruction}
{bundle.task.background}

# 능력단위와 평가준거
{units}# 질문 규칙
{question_rules}{question_common_rules(bundle.profile)}
# 필드 작성 규칙
- reasoning: 능력단위·경험·직무역량을 어떻게 배분할지 200자 이내.
- text: 소리 내어 읽는 질문이므로 두 문장 이내, 100자 내외.
- target_unit_ids: 확인할 능력단위 1~2개. 첫 번째가 주 단위.
- target_criteria_ids: 목표 능력단위마다 확인할 준거 1개 이상. 다른 능력단위의 준거는 쓰지 마십시오.
- competency_id: 질문과 이어지는 직무역량의 id. 없으면 "{NO_COMPETENCY}".
- source_document_id: 인용한 자기소개서나 포트폴리오의 id.
- source_quote: 질문의 근거(evidence)가 된 그 서류의 문장을 **글자 그대로** 인용. 고쳐 쓰지 마십시오.
  긴 서류는 일부만 실었고 빠진 곳을 `…` 줄로 표시했습니다. `…`를 넘어 인용하지 마십시오.
- experience_ref: 같은 경험이면 항상 같은 짧은 이름.
- claim_type: 기술적 성과 주장이면 TECHNICAL, 협업·태도 주장이면 COLLABORATION.
- tech_keywords: 질문이 다루는 기술 이름. 없으면 빈 배열.

{OUTPUT_RULE}"""
    blocks = [
        *(data_block("competency", text, id=competency_id) for competency_id, text in competencies),
        *(document_block(*document) for document in documents),
        *(data_block("experience", text, id=experience_id) for experience_id, text in experiences),
        *(data_block("selected_question", text) for text in selected),
        *(data_block("rejected_question", text, reason=reason) for text, reason in rejected),
    ]
    request = f"질문 후보를 {candidate_count}개 만드십시오."
    if selected or rejected:
        request += (
            " <selected_question>은 이미 고른 질문이고 <rejected_question>은 탈락한 질문입니다."
            " 이미 고른 질문과 주제·경험·기술 키워드가 겹치지 않게 하고, 탈락 사유를 되풀이하지 마십시오."
        )
    if required_unit:
        request += f" 하나 이상은 주 단위가 {required_unit}여야 합니다."
    user = "\n".join([*blocks, request])
    return RenderedPrompt(QUESTION_PROMPT_ID, QUESTION_PROMPT_VERSION, system, user, bundle.version)


def question_schema(task: Task, competency_ids: Iterable[int], document_ids: Iterable[int]) -> StrictSchema:
    """document_ids에는 지원자 본인의 경험 서류만 넣는다. 채용공고는 질문의 근거가 될 수 없다."""
    criteria = [item for unit in task.job_competencies for item in unit.criterion_ids]
    candidate = strict_object(
        {
            "text": STR,
            "target_unit_ids": {"type": "array", "items": enum(unit.unit_id for unit in task.job_competencies)},
            "target_criteria_ids": {"type": "array", "items": enum(criteria)},
            "competency_id": enum([*map(str, competency_ids), NO_COMPETENCY]),
            "source_document_id": enum(map(str, document_ids)),
            "source_quote": STR,
            "experience_ref": STR,
            "claim_type": enum(ClaimType),
            "tech_keywords": STR_ARRAY,
            "intent": STR,
            "hint": STR,
        }
    )
    candidates = {"type": "array", "items": candidate}
    return strict_schema("exp_question_candidates", {"reasoning": STR, "candidates": candidates})


def turn_check_prompt(
    bundle: RubricBundle, criteria: Mapping[str, str], conversation: Sequence[tuple[QuestionKind, str, str]]
) -> RenderedPrompt:
    """criteria는 목표 준거의 ID와 문장, conversation은 (질문 종류, 질문, 답변)이고 마지막이 현재 턴이다."""
    purpose = "메인 질문 하나의 대화에서 목표 준거가 지금까지 드러났는지 점검해 꼬리질문을 고르는 데 씁니다."
    extra = ["점수를 매기지 않습니다.", "애매하면 관찰되지 않은 것으로 하십시오. 한 번 더 물어볼 수 있습니다."]
    criteria_list = "".join(f"- [{criterion_id}] {text}\n" for criterion_id, text in criteria.items())
    # 첫 문장은 STT 구문 목록 설정이라 판정에 쓰지 않는다.
    stt_rules = bundle.common.rules["_stt_rules"][1:]
    system = f"""\
{persona(bundle.profile, purpose, judging=False, extra=extra)}
{input_rules(["answer"], "답변", stt_rules, extra_rules=[ESCAPE_RULE])}
# 목표 준거
{criteria_list}
# 필드 작성 규칙
- off_topic_reasoning: 현재 답변이 현재 질문에 대한 답인지. {REASONING_RULE}
- off_topic: 현재 답변이 현재 질문과 무관하면 true. 답이 짧거나 부족한 것은 무관한 것이 아닙니다.
- no_experience: 메인 질문이 묻는 경험 자체가 없다고 말했으면 true. 일부 행동만 하지 않았다고 말한 것은 false.
- hypothetical_only: 대화 전체가 실제로 한 일 없이 "~할 것 같다"는 가정뿐이면 true.
- criteria: 준거마다 현재 답변만이 아니라 **대화 전체의 답변**에서 드러났는지 봅니다.
  - evidence: {EVIDENCE_RULE}
  - observed: 준거에 해당하는 내용이 구체적으로 드러났으면 true.

{OUTPUT_RULE}"""
    user = f"{conversation_block(conversation)}\n\n마지막 질문과 답변이 현재 턴입니다."
    return RenderedPrompt(TURN_CHECK_PROMPT_ID, TURN_CHECK_PROMPT_VERSION, system, user, bundle.version)


def turn_check_schema(criterion_ids: Iterable[str]) -> StrictSchema:
    item = strict_object({"evidence": STR, "observed": BOOL})
    return strict_schema(
        TURN_CHECK_PROMPT_ID,
        {
            "off_topic_reasoning": STR,
            "off_topic": BOOL,
            "no_experience": BOOL,
            "hypothetical_only": BOOL,
            "criteria": strict_object({criterion_id: item for criterion_id in criterion_ids}),
        },
    )


def thread_evaluation_prompt(
    bundle: RubricBundle,
    units: Sequence[Unit],
    conversation: Sequence[tuple[QuestionKind, str, str]],
    *,
    is_retry: bool,
) -> RenderedPrompt:
    return render_thread_evaluation(
        bundle,
        units,
        conversation,
        prompt_id=THREAD_EVALUATION_PROMPT_ID,
        prompt_version=THREAD_EVALUATION_PROMPT_VERSION,
        purpose="경험 면접에서 메인 질문 하나의 대화를 최종 판정합니다. 과거에 실제로 한 행동을 봅니다.",
        input_rule="서류에 우수한 경험이 적혀 있더라도 이 대화의 답변만 근거로 판정하십시오.",
        is_retry=is_retry,
    )


def experience_fit_prompt(
    bundle: RubricBundle,
    conversation: Sequence[tuple[QuestionKind, str, str]],
    experiences: Sequence[tuple[int, str]],
    intent: str,
) -> RenderedPrompt:
    """conversation은 (질문 종류, 질문, 답변), experiences는 (경험 ID, 등록 경험 원문)이다. 서류는 넣지 않는다."""
    rules = bundle.type_rubric.rules["_experience_fit_rules"]
    purpose = (
        "경험 면접에서 지원자가 답변에 쓴 경험이 질문에 잘 맞았는지, 등록해 둔 다른 경험이 더 맞았는지 알려 줍니다. "
        "점수에는 넣지 않고 다음 연습에서 경험을 고르는 데 씁니다."
    )
    extra = [
        "판정 근거는 이 대화의 답변과 <experience> 원문뿐입니다. 답변에 없는 내용을 짐작하지 마십시오.",
        "애매하면 사용 경험을 확인하지 못한 것으로 하고, 추천하지 마십시오.",
    ]
    system = f"""\
{persona(bundle.profile, purpose, judging=False, extra=extra)}
{data_rules(("answer", "experience"))}
# 질문 의도
{escape_data(intent)}

# 필드 작성 규칙
- used_experience_reasoning: 답변이 어느 등록 경험을 말했는지. {REASONING_RULE}
- used_experience_id: {rules["used_experience_id"]}. 없으면 "{NO_EXPERIENCE}".
- used_answer_quote: 그 경험임을 보여 주는 답변 문장을 **글자 그대로** 인용. 없으면 빈 문자열.
- fit_level: {rules["fit_level"]}
- recommended_experience_id: {rules["recommended_experience_id"]}. 없으면 "{NO_EXPERIENCE}".
- recommended_experience_quote: 추천한 경험이 더 맞는 근거가 되는 그 <experience>의 문장을 **글자 그대로** 인용.
  추천하지 않으면 빈 문자열.
- fit_comment: {rules["fit_comment"]}
- mismatch_comment: {rules["mismatch_comment"]}
  자소서는 보지 않으므로 등록 경험과 다른 부분만 씁니다.
  "거짓", "허위" 같은 단정 표현은 쓰지 마십시오. 다른 부분이 없으면 빈 문자열.
- 점수·등급을 나타내는 표현은 쓰지 마십시오.

{OUTPUT_RULE}"""
    blocks = [data_block("experience", text, id=experience_id) for experience_id, text in experiences]
    user = "\n".join([*blocks, conversation_block(conversation)])
    return RenderedPrompt(EXPERIENCE_FIT_PROMPT_ID, EXPERIENCE_FIT_PROMPT_VERSION, system, user, bundle.version)


def experience_fit_schema(experience_ids: Iterable[int]) -> StrictSchema:
    ids = [*map(str, experience_ids), NO_EXPERIENCE]
    return strict_schema(
        EXPERIENCE_FIT_PROMPT_ID,
        {
            "used_experience_reasoning": STR,
            "used_experience_id": enum(ids),
            "used_answer_quote": STR,
            "fit_level": enum(FitLevel),
            "recommended_experience_id": enum(ids),
            "recommended_experience_quote": STR,
            "fit_comment": STR,
            "mismatch_comment": STR,
        },
    )
