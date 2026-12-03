from pathlib import Path

import pytest

from app.domain.schema_builder import assert_strict
from app.prompts.public import experience, pt

DATA = pt.load_tasks()
SNAPSHOT = Path(__file__).parent / "snapshots" / "public_pt_prompts.md"
# 산출물 분기(none/code/diagram)를 하나씩 덮는다.
SNAPSHOT_TASKS = ("PT-ITO-01", "PT-ITD-02", "PT-ITD-03")


def render_task(task: dict) -> list[str]:
    ids = list(pt.criterion_texts(task))
    levels = ("none", "partial", "full")
    presentation = {"criteria": [{"id": cid, "observed": levels[i % 3]} for i, cid in enumerate(ids)]}
    question = {"target_criterion_id": ids[0], "intent": "의도", "question": "질문?"}
    return [
        pt.render_evaluator(DATA, task, "발표 전사", 280, memo="메모", candidate_documents="서류"),
        pt.render_question_generator(DATA, task, "발표 전사", presentation, 3, memo="메모"),
        pt.render_qa_evaluator(DATA, task, question, "답변"),
    ]


def render_snapshot() -> str:
    return "\n\n".join(p for tid in SNAPSHOT_TASKS for p in render_task(pt.get_task(DATA, tid)))


# 기준 소유자의 원본과 글자 단위로 같음을 확인한 뒤 찍은 스냅숏이다. 문장이 바뀌면 PROMPT_VERSION도 올린다.
def test_pt_prompts_match_snapshot() -> None:
    assert render_snapshot() == SNAPSHOT.read_text(encoding="utf-8")


@pytest.mark.parametrize("task", DATA["tasks"], ids=lambda t: t["id"])
def test_every_pt_task_renders(task: dict) -> None:
    assert all(prompt.strip() for prompt in render_task(task))


def test_schemas_are_strict() -> None:
    for schema in [*pt.all_schemas(DATA), *experience.all_schemas(*experience.load_data())]:
        assert_strict(schema)


def test_every_experience_unit_renders() -> None:
    bank, guide = experience.load_data()
    conversation = [{"question": "질문", "answer": "답변"}]
    for track in bank["tracks"]:
        units = [{**u, "kind": "job"} for u in track["job_units"]]
        units += [{**u, "kind": "basic"} for u in track["basic_units"].values()]
        for unit in units:
            assert experience.render_tailor(guide, unit, unit["questions"][0], "서류")
            assert experience.render_evidence_checker(guide, unit, conversation)
            assert experience.render_thread_evaluator(bank, guide, unit, conversation)
            if unit["kind"] == "job":
                assert experience.area_for(guide, unit), unit["unit"]
            else:
                assert len(experience.cards_for(guide, unit)) == len(unit["sub_abilities"]), unit["unit"]
