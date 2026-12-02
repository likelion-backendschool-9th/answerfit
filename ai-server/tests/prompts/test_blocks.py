from pathlib import Path

import pytest

from app.enums import CompanyType, InterviewType
from app.prompts import blocks
from app.rubrics.loader import load_bundles
from app.rubrics.models import Anchor, AnchorExamples

BUNDLE = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE]
UNIT = BUNDLE.task.job_competencies[1]
NO_ANCHORS = AnchorExamples(full=(), mostly=(), partial=(), none=())
SNAPSHOT = Path(__file__).parent / "snapshots" / "private_experience_blocks.md"


def render(template: str, **values: object) -> str:
    return blocks.env.from_string(template).render(**values)


def render_all() -> str:
    profile = BUNDLE.profile
    scale = {"full": "가", "mostly": "나", "partial": "다", "none": "라", "not_observed": "마"}
    anchors = {"full": (Anchor(answer="예시 답변", note="이유"), Anchor(answer="메모 없는 답변"))}
    parts = [
        blocks.persona(profile, "판정 목적 문장.", extra=["추가 문장."]),
        blocks.persona(profile, "질문 생성 목적 문장.", judging=False),
        blocks.input_rules(["answer", "document"], "답변", BUNDLE.common.rules["_stt_rules"][1:], "뮤택스 → 뮤텍스"),
        blocks.observed_scale(scale),
        render(blocks.UNIT_CRITERIA_BLOCK, jc=UNIT),
        render(blocks.LEVEL_GUIDE_BLOCK, jc=UNIT, level_guide=BUNDLE.type_rubric.level_guide),
        render(blocks.BASIC_COMPETENCY_BLOCK, bc=BUNDLE.basic_competency, bc_name=BUNDLE.task.basic_competency),
        render(blocks.ANCHOR_BLOCK, anchors=anchors),
        blocks.blind_scoring_rule(profile) + "\n",
        blocks.blind_detection_rule(profile) + "\n",
        blocks.feedback_common_rules(BUNDLE.common.rules["_feedback_rules"]),
        blocks.question_common_rules(profile),
    ]
    return "\n".join(parts)


def test_private_blocks_match_snapshot() -> None:
    assert render_all() == SNAPSHOT.read_text(encoding="utf-8")


def test_private_blocks_have_no_public_wording() -> None:
    rendered = render_all()
    for word in ("공공기관", "NCS", "의사소통능력"):
        assert word not in rendered


@pytest.mark.parametrize("rule", [blocks.blind_scoring_rule, blocks.blind_detection_rule, blocks.question_common_rules])
def test_blind_rules_use_every_profile_item(rule) -> None:
    rendered = rule(BUNDLE.profile)
    assert {"학점", "종교", "건강"} <= set(BUNDLE.profile.blind_items)
    assert all(item in rendered for item in BUNDLE.profile.blind_items)


@pytest.mark.parametrize(
    "keys",
    [
        ["mostly", "full", "partial", "none"],
        ["full", "mostly", "partial"],
        ["full", "mostly", "partial", "none", "not_measured"],
        ["full", "mostly", "partial", "none", "not_observed", "extra"],
    ],
)
def test_observed_scale_rejects_wrong_keys(keys: list[str]) -> None:
    with pytest.raises(ValueError):
        blocks.observed_scale(dict.fromkeys(keys, "설명"))


def test_empty_anchors_render_nothing() -> None:
    assert blocks.anchor_examples(BUNDLE.type_rubric.anchor_examples) == {}
    assert render(blocks.ANCHOR_BLOCK, anchors={}).strip() == ""
    anchor = Anchor(answer="답")
    assert blocks.anchor_examples(NO_ANCHORS.model_copy(update={"none": (anchor,)})) == {"none": (anchor,)}


def test_shuffled_unit_is_stable_and_keeps_all_criteria() -> None:
    seed = blocks.shuffle_seed(101, "v1")
    assert seed == blocks.shuffle_seed("101", "v1") != blocks.shuffle_seed(102, "v1")
    shuffled = blocks.shuffled_unit(UNIT, seed)
    assert shuffled == blocks.shuffled_unit(UNIT, seed)
    assert sorted(shuffled.criterion_ids) == sorted(UNIT.criterion_ids)
    assert len({blocks.shuffled_unit(UNIT, value).criterion_ids for value in range(20)}) > 1
    assert blocks.shuffled_unit(UNIT, None) is UNIT
