"""문제은행 모범답안을 만드는 프롬프트와 스키마."""

from collections.abc import Mapping

from app.domain.schema_builder import STR, STR_ARRAY, StrictSchema, strict_schema
from app.prompts.base import RenderedPrompt
from app.prompts.data import OUTPUT_RULE, data_block, data_rules

PROMPT_ID = "question_answer"
PROMPT_VERSION = "v2"
_CS_RULES = """\
이 답안은 다른 지원자의 답변을 채점하는 기준이 되므로 정확해야 합니다.

# 내용 규칙
- 공식 문서와 표준에서 확인할 수 있는 내용만 쓰십시오. 확실하지 않은 수치나 사실을 지어내지 마십시오.
- 질문이 여러 해석을 가지면 백엔드 개발에서 가장 일반적인 해석으로 답하십시오.
- 핵심 답을 먼저 쓰고 원리와 이유, 장단점이나 선택 기준을 이어 쓰십시오.
- keywords는 답변에 반드시 들어가야 할 핵심 용어입니다.
"""
_PERSONALITY_RULES = """\
인성 질문에는 하나의 정답이 없으므로, 지원자가 자기 경험으로 답하도록 방향을 안내합니다.

# 내용 규칙
- 질문이 확인하려는 점과, 상황·본인이 한 행동·결과·배운 점을 어떻게 말하면 좋은지 쓰십시오.
- 지원자의 경험을 지어내거나 예시 경험을 실제처럼 쓰지 마십시오.
- 성격이나 성향의 좋고 나쁨을 단정하지 마십시오.
- keywords는 답변에 담으면 좋은 요소입니다.
"""
_RULES: Mapping[str, str] = {"CS": _CS_RULES, "PERSONALITY": _PERSONALITY_RULES}


def question_answer_prompt(
    major: str,
    content: str,
    hint: str | None,
    *,
    max_answer_chars: int,
    max_keyword_chars: int,
    problem: str | None,
) -> RenderedPrompt:
    """problem은 앞선 출력을 쓸 수 없었던 이유다. 화면이 첫 문단을 요약으로, 나머지를 본문으로 보여 준다."""
    system = f"""\
# 상황과 목적
IT 기업 백엔드 신입 지원자를 위한 면접 문제은행의 모범답안과 키워드를 만듭니다.
{_RULES[major]}
{data_rules(["question", "hint"])}
# 형식 규칙
- answer: 한국어 {max_answer_chars}자 이내. 면접에서 말로 설명할 수 있는 분량.
  - 첫 문단은 핵심을 담은 한두 문장의 요약입니다. 제목이나 목록으로 시작하지 마십시오.
  - 빈 줄을 하나 두고 본문을 쓰십시오. 문단은 빈 줄로 나누고, 나열은 "- "로 시작하는 줄로 쓰십시오.
  - 화면이 Markdown을 그립니다. 본문에는 굵게(**), 목록, 인라인 코드(`), 코드 블록(```), 표를 필요할 때만 쓰십시오.
  - 제목(#), 링크, 이미지, HTML 태그는 쓰지 마십시오.
- keywords: 3~7개, 중요한 순서. 각각 {max_keyword_chars}자 이내의 용어로 쓰고, answer에 나온 것만 쓰십시오.

{OUTPUT_RULE}"""
    blocks = [data_block("question", content)]
    if hint and hint.strip():
        blocks.append(data_block("hint", hint))
    if problem:
        blocks.append(f"앞선 출력은 쓸 수 없었습니다. 이유: {problem}. 이번에는 지키십시오.")
    return RenderedPrompt(PROMPT_ID, PROMPT_VERSION, system, "\n".join(blocks))


def question_answer_schema() -> StrictSchema:
    return strict_schema(PROMPT_ID, {"answer": STR, "keywords": STR_ARRAY})
