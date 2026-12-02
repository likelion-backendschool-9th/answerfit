"""서류에서 직무역량·핵심가치를 뽑는 프롬프트와 스키마."""

from collections.abc import Iterable, Sequence

from app.domain.schema_builder import STR, StrictSchema, enum, strict_object, strict_schema
from app.prompts.base import RenderedPrompt
from app.prompts.blocks import persona
from app.prompts.data import OUTPUT_RULE, data_rules, document_block
from app.rubrics.models import RubricBundle

PROMPT_ID = "competency_extraction"
PROMPT_VERSION = "v1"


def competency_prompt(
    bundle: RubricBundle, documents: Sequence[tuple[int, str, str]], max_job_skills: int, max_core_values: int
) -> RenderedPrompt:
    """documents는 (ID, 서류 종류, 원문)이다. 핵심가치 규칙은 인성 평가 기준에서 읽는다."""
    values_rule = bundle.type_rubric.rules["_question_rules"]["values_extract"]
    purpose = "채용 공고에서 면접 준비에 쓸 직무역량과 핵심가치를 뽑습니다."
    system = f"""\
{persona(bundle.profile, purpose, judging=False)}
{data_rules(["document"])}
# 추출 규칙
- job_skills: 공고에 **적힌** 요구 역량만 중요한 순서로 최대 {max_job_skills}개. 적히지 않은 역량을 추측하지 마십시오.
- core_values: 중요한 순서로 최대 {max_core_values}개. {values_rule}
- name: 역량이나 가치의 이름을 30자 이내로 짧게. 같은 뜻의 항목을 중복해 쓰지 마십시오.
- description: 공고 내용을 바탕으로 한 문장.
- source_document_id: 인용한 문서의 id.
- source_quote: 그 문서의 문장을 **글자 그대로** 인용. 고쳐 쓰지 마십시오. 원문에 없는 인용은 코드가 버립니다.
- 해당하는 내용이 없으면 빈 배열.

{OUTPUT_RULE}"""
    user = "\n".join(document_block(*document) for document in documents)
    return RenderedPrompt(PROMPT_ID, PROMPT_VERSION, system, user, bundle.version)


def competency_schema(document_ids: Iterable[int]) -> StrictSchema:
    item = strict_object(
        {
            "name": STR,
            "description": STR,
            "source_document_id": enum(str(document_id) for document_id in document_ids),
            "source_quote": STR,
        }
    )
    items = {"type": "array", "items": item}
    return strict_schema(PROMPT_ID, {"reasoning": STR, "job_skills": items, "core_values": items})
