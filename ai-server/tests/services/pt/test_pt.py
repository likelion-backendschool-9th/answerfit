"""PT 질문 생성과 최종 판정에서 다른 유형과 다른 점을 확인한다."""

from typing import Any

import httpx2
from fastapi.testclient import TestClient

from app.clients.llm.base import LLMResult
from app.core.providers import LLMProvider
from app.domain.schema_builder import assert_strict
from app.enums import CompanyType, InterviewType
from app.main import create_app
from app.prompts.pt import DELIVERY_KEYS, question_schema
from app.rubrics.loader import load_bundles
from app.services.llm_runner import LLMRunner
from app.services.pt.question_generator import PtQuestionGenerator
from app.services.pt.thread_evaluator import SUMMARY_ONLY_NOTE, PtThreadEvaluator
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, TASK_MODELS, FakeLLMClient, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
BUNDLE = load_bundles()[InterviewType.PT, CompanyType.PRIVATE]
UNITS = BUNDLE.task.job_competencies
ALL_CRITERIA = [criterion for unit in UNITS for criterion in unit.criterion_ids]
ARTICLE = {"title": "클라우드 <비용> 급증", "summary": "기업들이 비용 최적화에 나섰다", "press": "IT뉴스"}
PRESENTATION = "캐시를 먼저 도입해 비용을 줄이겠습니다"
MEMO = "예약 인스턴스와 비교"
FEEDBACK = {
    "summary": "제안이 구체적입니다.",
    "strengths": [],
    "improvements": [],
    "question_intent": "적용 제안",
    "better_answer_direction": "지표를 말해 보세요.",
    "study_keywords": [],
    "not_verified": [],
}


def make_llm(*batches: dict[str, Any]) -> FakeLLMClient:
    return FakeLLMClient(LLMResult(data, "actual-model", 11, 7, 120) for data in batches)


def client(llm: FakeLLMClient) -> TestClient:
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    runner = LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2)
    app.state.pt_question_generator = PtQuestionGenerator(runner, app.state.rubrics)
    app.state.pt_thread_evaluator = PtThreadEvaluator(runner, app.state.rubrics, 90)
    return TestClient(app)


def ask(llm: FakeLLMClient, count: int = 2, company: str = "PRIVATE") -> httpx2.Response:
    body = {
        "requestId": REQUEST_ID,
        "companyType": company,
        "article": ARTICLE,
        "presentation": PRESENTATION,
        "memo": MEMO,
        "questionCount": count,
    }
    return client(llm).post("/internal/v1/pt/question-sets", json=body, headers={"X-Internal-Token": INTERNAL_TOKEN})


def question(text: str, unit: str = "U2") -> dict[str, str]:
    return {"target_unit_id": unit, "intent": "의도", "text": text}


def test_question_schema_is_strict() -> None:
    assert_strict(question_schema(UNITS))


def test_questions_drop_blank_long_and_duplicate_then_cut_to_count() -> None:
    llm = make_llm(
        {
            "questions": [
                question(" "),
                question("가" * 501),
                question("왜 캐시인가요?"),
                question("왜 캐시인가요?"),
                question("지표는요?", "U3"),
                question("세 번째"),
            ]
        }
    )
    response = ask(llm)
    assert response.status_code == 200, response.text
    body = response.json()
    assert [(q["text"], q["targetUnitId"]) for q in body["questions"]] == [
        ("왜 캐시인가요?", "U2"),
        ("지표는요?", "U3"),
    ]
    assert body["presentationMeta"] == {"targetUnitIds": ["U1", "U2", "U3", "U4"], "targetCriteriaIds": ALL_CRITERIA}
    system, user = llm.prompts[0]
    assert "정확히 2개" in system
    assert "클라우드 &lt;비용&gt; 급증 (IT뉴스)" in user
    assert MEMO in user and PRESENTATION in user


def test_no_usable_question_fails() -> None:
    response = ask(make_llm({"questions": [question(" ")]}))
    assert (response.status_code, response.json()["code"]) == (422, "QUESTION_GENERATION_FAILED")


def judged(observed: str, evidence: str, basis: str = "ACTUAL") -> dict[str, str]:
    return {"evidence": evidence, "reasoning": "이유", "basis": basis, "observed": observed}


def evaluate(criteria: dict[str, dict[str, str]], company: str = "PRIVATE") -> tuple[dict[str, Any], FakeLLMClient]:
    empty = judged("not_observed", "")
    data = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": {item: criteria.get(item, empty) for item in ALL_CRITERIA},
        "delivery": {key: {"evidence": "", "reasoning": "", "level": "중"} for key in DELIVERY_KEYS.values()},
        "blind_violations": [],
        "feedback": FEEDBACK,
    }
    llm = make_llm(data)
    body = {
        "requestId": REQUEST_ID,
        "companyType": company,
        "article": ARTICLE,
        "memo": MEMO,
        "thread": {
            "mainQuestionId": 501,
            "intent": "PT_PRESENTATION",
            "rubricMeta": {"targetUnitIds": [unit.unit_id for unit in UNITS], "targetCriteriaIds": ALL_CRITERIA},
            "turns": [
                {
                    "questionId": 501,
                    "kind": "MAIN",
                    "text": "발표해 주세요.",
                    "answerText": PRESENTATION,
                    "precheck": "VALID",
                },
                {
                    "questionId": 502,
                    "kind": "FOLLOW_UP",
                    "text": "왜 캐시인가요?",
                    "answerText": "조회가 많아서입니다",
                    "precheck": "VALID",
                },
            ],
        },
    }
    headers = {"X-Internal-Token": INTERNAL_TOKEN}
    response = client(llm).post("/internal/v1/pt/thread-evaluations", json=body, headers=headers)
    assert response.status_code == 200, response.text
    return response.json(), llm


def test_thread_uses_presentation_delivery_and_memo_evidence_without_hypothetical_cap() -> None:
    body, llm = evaluate(
        {"U1-C1": judged("full", "예약 인스턴스와 비교"), "U2-C1": judged("full", "캐시를 먼저 도입해", "HYPOTHETICAL")}
    )
    by_id = {item["criterionId"]: item for item in body["criteria"]}
    # 메모에만 있는 근거도 인정하고, 제안은 가정형 상한을 받지 않는다.
    assert (by_id["U1-C1"]["observed"], by_id["U1-C1"]["evidenceFlag"]) == ("full", None)
    assert (by_id["U2-C1"]["observed"], by_id["U2-C1"]["basis"]) == ("full", "ACTUAL")
    assert [item["name"] for item in body["delivery"]] == list(DELIVERY_KEYS)
    assert body["feedback"]["notVerified"] == [SUMMARY_ONLY_NOTE]
    assert body["llm"]["promptId"] == "pt_thread_evaluation"
    system, _ = llm.prompts[0]
    assert "<memo>" in system and "발표 전달력" in system


def test_opinion_presentation_is_judged_on_reasoning_not_on_the_side_taken() -> None:
    _, llm = evaluate({})
    system, _ = llm.prompts[0]
    # 견해 발표라 어느 입장을 골랐는지로 점수를 달리하지 않는다는 규칙이 판정 프롬프트에 들어간다.
    assert "자신의 견해를 근거와 함께 발표" in system
    assert "어느 입장(찬성·반대·조건부)을 택했는지로 점수를 달리하지 않는다" in system

    questions = make_llm({"questions": [question("반대 의견은요?")]})
    ask(questions, count=1)
    system, _ = questions.prompts[0]
    assert "특정 입장을 정답처럼 유도하는 질문" in system
    assert "반대 관점(U2-C3)이나 한계(U3-C3)를 묻는 질문을 하나 이상" in system


def test_public_without_task_gets_opinion_questions() -> None:
    """공기업도 기사 견해 발표다. taskId가 없으면 NCS 과제 흐름이 아니라 사기업과 같은 질문 생성을 쓴다."""
    llm = make_llm({"questions": [question("반대 입장은 어떻게 보나요?")]})

    response = ask(llm, count=1, company="PUBLIC")

    assert response.status_code == 200, response.text
    assert [q["text"] for q in response.json()["questions"]] == ["반대 입장은 어떻게 보나요?"]
    # 공기업 과제 흐름은 발표 판정과 질문 생성으로 두 번 부른다. 견해 발표 흐름은 한 번이다.
    assert llm.calls == 1


def test_public_without_task_is_judged_like_private() -> None:
    body, llm = evaluate({"U1-C1": judged("full", "캐시를 먼저 도입해")}, company="PUBLIC")

    assert body["status"] == "DONE"
    assert "/private-pt-" in body["rubricVersion"]
    assert llm.calls == 1
