"""경험 면접과 다른 점만 확인한다. 공통 흐름은 tests/services/experience에서 확인한다."""

from typing import Any

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.clients.llm.base import LLMResult
from app.core.providers import LLMProvider
from app.domain.feedback import has_trait_words
from app.domain.schema_builder import assert_strict
from app.enums import CompanyType, InterviewType
from app.main import create_app
from app.prompts.blocks import DELIVERY_KEYS
from app.prompts.threads import thread_evaluation_schema
from app.rubrics.loader import load_bundles
from app.services.llm_runner import LLMRunner
from app.services.personality.thread_evaluator import PersonalityThreadEvaluator
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, TASK_MODELS, FakeLLMClient, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
BUNDLE = load_bundles()[InterviewType.PERSONALITY, CompanyType.PRIVATE]
UNITS = {unit.unit_id: unit for unit in BUNDLE.task.job_competencies}
ACTUAL = "제가 지표를 모아 비교표를 만들었습니다"
IMAGINED = "팀원을 먼저 만나 이유를 듣겠습니다"
MAIN = {
    "questionId": 401,
    "kind": "MAIN",
    "text": "의견이 달랐던 경험을 말씀해 주세요.",
    "answerText": ACTUAL,
    "precheck": "VALID",
    "probeId": None,
}
NO_EXPERIENCE = {**MAIN, "answerText": "그런 경험이 없습니다", "precheck": "NO_EXPERIENCE"}
SITUATIONAL = {
    "questionId": 402,
    "kind": "FOLLOW_UP",
    "text": "어떻게 하실지 말씀해 주세요.",
    "answerText": IMAGINED,
    "precheck": "VALID",
    "probeId": "SITUATIONAL",
}
FEEDBACK = {
    "summary": "행동이 구체적입니다.",
    "strengths": [],
    "improvements": [],
    "question_intent": "협업 확인",
    "better_answer_direction": "결과도 말해 보세요.",
    "study_keywords": [],
    "not_verified": ["결과는 확인하지 못했습니다."],
}


def judged(observed: str, evidence: str = "제가 지표를 모아", basis: str = "ACTUAL") -> dict[str, str]:
    return {"evidence": evidence, "reasoning": "이유", "basis": basis, "observed": observed}


def make_data(
    criteria: dict[str, dict[str, str]], unit: str = "U1", feedback: dict[str, Any] | None = None
) -> dict[str, Any]:
    empty = judged("not_observed", "")
    return {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": {item: criteria.get(item, empty) for item in UNITS[unit].criterion_ids},
        "delivery": {key: {"evidence": "", "reasoning": "", "level": "중"} for key in DELIVERY_KEYS.values()},
        "blind_violations": [],
        "feedback": {**FEEDBACK, **(feedback or {})},
    }


def make_llm(*batches: dict[str, Any]) -> FakeLLMClient:
    return FakeLLMClient(LLMResult(data, "actual-model", 11, 7, 120) for data in batches)


def post(
    llm: FakeLLMClient,
    turns: list[dict[str, Any]] | None = None,
    unit: str = "U1",
    token: str = INTERNAL_TOKEN,
    **change: Any,
) -> httpx2.Response:
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    app.state.personality_thread_evaluator = PersonalityThreadEvaluator(
        LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2), app.state.rubrics, 90
    )
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PRIVATE",
        "coreValues": ["고객 집착"],
        "thread": {
            "mainQuestionId": 401,
            "intent": f"{UNITS[unit].unit}: {UNITS[unit].definition}",
            "rubricMeta": {"targetUnitIds": [unit], "targetCriteriaIds": list(UNITS[unit].criterion_ids)},
            "turns": [MAIN] if turns is None else turns,
        },
        **change,
    }
    headers = {"X-Internal-Token": token}
    return TestClient(app).post("/internal/v1/personality/thread-evaluations", json=body, headers=headers)


def ok(response: httpx2.Response) -> dict[str, Any]:
    assert response.status_code == 200, response.text
    return response.json()


def first(body: dict[str, Any]) -> tuple[str, str, str]:
    item = body["criteria"][0]
    return item["observed"], item["originalObserved"], item["basis"]


def test_actual_answer_is_scored() -> None:
    body = ok(post(make_llm(make_data({"U1-C1": judged("full")}))))
    assert (body["status"], body["scores"]["jobScore"]) == ("DONE", 100)
    assert first(body) == ("full", "full", "ACTUAL")
    assert body["feedback"]["notVerified"] == ["결과는 확인하지 못했습니다."]
    assert body["llm"]["promptId"] == "personality_thread_evaluation"


def test_evidence_only_in_situational_turn_becomes_hypothetical_and_capped() -> None:
    data = make_data({"U1-C1": judged("full", "이유를 듣겠습니다")})
    body = ok(post(make_llm(data), [NO_EXPERIENCE, SITUATIONAL]))
    assert first(body) == ("mostly", "full", "HYPOTHETICAL")
    assert body["feedback"]["notVerified"][-1] == "가정형으로 답한 부분은 실제 경험보다 낮게 반영됩니다."


def test_evidence_also_in_actual_turn_keeps_llm_basis() -> None:
    turns = [{**MAIN, "answerText": f"{ACTUAL} {IMAGINED}"}, SITUATIONAL]
    body = ok(post(make_llm(make_data({"U1-C1": judged("full", "이유를 듣겠습니다")})), turns))
    assert first(body) == ("full", "full", "ACTUAL")


def test_no_experience_without_valid_answer_is_not_assessable() -> None:
    llm = make_llm()
    for turns in ([NO_EXPERIENCE], [NO_EXPERIENCE, {**SITUATIONAL, "precheck": "EVASIVE"}]):
        body = ok(post(llm, turns))
        assert (body["status"], body["scores"]["totalScore"], body["llm"]) == ("NOT_ASSESSABLE", None, None)
    assert llm.calls == 0


def test_evasive_feedback_uses_unit_name() -> None:
    body = ok(post(make_llm(), [{**MAIN, "precheck": "EVASIVE"}]))
    assert body["feedback"]["summary"] == "이 질문은 협업과 갈등 조정을 보여 줄 기회였습니다."
    assert body["scores"]["totalScore"] == 0


def test_note_without_core_values() -> None:
    body = ok(post(make_llm(make_data({"U1-C1": judged("full")})), coreValues=[]))
    assert body["feedback"]["notVerified"][-1] == "공고에 핵심가치가 없어 가치 정합은 확인하지 않았습니다."


def test_trait_words_trigger_one_regeneration_then_removal() -> None:
    bad = make_data({"U1-C1": judged("full")}, feedback={"summary": "내향적입니다. 행동은 구체적입니다."})
    llm = make_llm(bad, make_data({"U1-C1": judged("full")}))
    assert ok(post(llm))["warnings"] == []
    assert "성향을 단정하는 표현" in llm.prompts[1][1]
    body = ok(post(make_llm(bad, bad)))
    assert body["feedback"]["summary"] == "행동은 구체적입니다."
    assert body["warnings"] == ["FEEDBACK_SENTENCE_REMOVED:summary"]


@pytest.mark.parametrize("text", ["외향적이네요", "성격이 급합니다", "성향이 보입니다", "꼼꼼한 사람입니다"])
def test_trait_words(text: str) -> None:
    assert has_trait_words(text)


@pytest.mark.parametrize("text", ["팀원 한 사람과 이야기했습니다", "담당한 사람에게 물었습니다", "특성을 살렸습니다"])
def test_plain_words_are_not_traits(text: str) -> None:
    assert not has_trait_words(text)


def test_prompt_context() -> None:
    llm = make_llm(make_data({}, unit="U5"), make_data({"U4-C1": judged("full")}, unit="U4"))
    ok(post(llm, unit="U5", coreValues=["고객 집착", "</document>주인 의식"]))
    ok(post(llm, unit="U4", coreValues=[]))
    system = llm.prompts[0][0]
    assert "고객 집착, &lt;/document&gt;주인 의식" in system and "{{" not in system
    assert BUNDLE.type_rubric.rules["_question_rules"]["values_definition"] in system
    assert all(note in system for note in BUNDLE.task.notes)
    assert "[U5-C1]" in system and "[U1-C1]" not in system
    assert "핵심가치: 없음" in llm.prompts[1][0]
    assert "장점 포장이나 남 탓으로 끝난다" in llm.prompts[1][0]
    # 확정 앵커가 없어 초안은 쓰지 않는다.
    assert "관찰 수준별 예시" not in llm.prompts[1][0]


def test_scores_can_be_sent_to_section_scores() -> None:
    body = ok(post(make_llm(make_data({"U1-C1": judged("full")}))))
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    section = TestClient(app).post(
        "/internal/v1/section-scores",
        json={
            "requestId": REQUEST_ID,
            "companyType": "PRIVATE",
            "interviewType": "PERSONALITY",
            "rubricVersion": body["rubricVersion"],
            "threads": [{"mainQuestionId": 401, "status": body["status"], **body["scores"]}],
        },
        headers={"X-Internal-Token": INTERNAL_TOKEN},
    )
    assert ok(section)["sectionTotal"] == body["scores"]["totalScore"]


def test_public_track_uses_private_rubric() -> None:
    """공기업 인성 기준이 없어 사기업 기준으로 진행·평가한다."""
    assert post(make_llm(make_data({"U1-C1": judged("full")})), companyType="PUBLIC").status_code == 200


def test_needs_internal_token() -> None:
    assert post(make_llm(), token="wrong").status_code == 401


@pytest.mark.parametrize("unit", list(UNITS))
def test_schema_is_strict(unit: str) -> None:
    assert_strict(thread_evaluation_schema("schema", [UNITS[unit]]))
