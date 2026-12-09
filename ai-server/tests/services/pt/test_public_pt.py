"""공기업 PT: 과제 목록, 발표 판정으로 고른 준거를 묻는 질문, 발표·질의응답을 합친 최종 판정을 확인한다."""

from typing import Any

import httpx2
from fastapi.testclient import TestClient

from app.clients.llm.base import LLMResult
from app.core.providers import LLMProvider
from app.main import create_app
from app.services.llm_runner import LLMRunner
from app.services.pt.public import PublicPtQuestionGenerator, PublicPtThreadEvaluator
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, TASK_MODELS, FakeLLMClient, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
HEADERS = {"X-Internal-Token": INTERNAL_TOKEN}
TASK = "PT-ITO-03"
ARTICLE = {"title": "CDC(Change Data Capture) 기술 검토 및 적용 판단", "summary": "지시문", "press": "정보기술운영"}
PRESENTATION = "CDC는 변경분만 실시간으로 복제해서 원천 시스템 부하를 줄입니다"
ANSWER = "로그 기반 CDC로 트랜잭션 로그를 읽어 지연을 초 단위로 맞추겠습니다"


def make_llm(*batches: dict[str, Any]) -> FakeLLMClient:
    return FakeLLMClient(LLMResult(data, "actual-model", 11, 7, 120) for data in batches)


def client(llm: FakeLLMClient) -> TestClient:
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    runner = LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2)
    app.state.public_pt_question_generator = PublicPtQuestionGenerator(runner, app.state.rubrics)
    app.state.public_pt_thread_evaluator = PublicPtThreadEvaluator(runner, app.state.rubrics, 90)
    return TestClient(app)


def judged(observed: str, evidence: str = "") -> dict[str, str]:
    return {"evidence": evidence, "reasoning": "이유", "observed": observed}


def presentation(off_topic: bool = False) -> dict[str, Any]:
    """U1-C1은 발표에 근거가 있고, U1-C2는 일부, U1-C3은 드러나지 않았다."""
    return {
        "off_topic_reasoning": "주제와 맞음",
        "off_topic": off_topic,
        "criteria": {
            "U1-C1": judged("full", "변경분만 실시간으로 복제"),
            "U1-C2": judged("partial", "원천 시스템 부하"),
            "U1-C3": judged("none"),
        },
        "sub_abilities": {
            "사고력": {"evidence": "", "reasoning": "이유", "level": "상"},
            "문제처리능력": {"evidence": "", "reasoning": "이유", "level": "not_applicable"},
        },
        "blind_violations": [],
        "strengths": ["CDC의 장점을 짚었습니다."],
        "improvements": ["적용 절차를 단계로 나눠 보세요."],
        "structure_comment": "도입과 결론이 분명합니다.",
        "interviewer_tip": "적용 판단 기준을 먼저 말하세요.",
    }


def qa(observed: str, evidence: str) -> dict[str, Any]:
    return {
        "evasive": False,
        "evidence": evidence,
        "reasoning": "이유",
        "observed": observed,
        "feedback": "좋습니다.",
        "better_answer_direction": "지표를 말해 보세요.",
    }


def ask(llm: FakeLLMClient, **overrides: Any) -> httpx2.Response:
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PUBLIC",
        "taskId": TASK,
        "article": ARTICLE,
        "presentation": PRESENTATION,
        "memo": "메모",
        "questionCount": 2,
        "presentationSeconds": 300,
        **overrides,
    }
    return client(llm).post("/internal/v1/pt/question-sets", json=body, headers=HEADERS)


def evaluate(llm: FakeLLMClient, *extra_turns: dict[str, Any]) -> httpx2.Response:
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PUBLIC",
        "taskId": TASK,
        "article": ARTICLE,
        "memo": "메모",
        "presentationSeconds": 300,
        "thread": {
            "mainQuestionId": 10,
            "intent": "PT_PRESENTATION",
            "rubricMeta": {"targetUnitIds": ["U1"], "targetCriteriaIds": ["U1-C1", "U1-C2", "U1-C3"]},
            "turns": [
                {"questionId": 10, "kind": "MAIN", "text": "발표", "answerText": PRESENTATION, "precheck": "VALID"},
                {
                    "questionId": 11,
                    "kind": "FOLLOW_UP",
                    "text": "지연은 어떻게 맞추나요?",
                    "answerText": ANSWER,
                    "precheck": "VALID",
                    "probeId": "U1-C3",
                },
                *extra_turns,
            ],
        },
    }
    return client(llm).post("/internal/v1/pt/thread-evaluations", json=body, headers=HEADERS)


def test_tasks_leave_out_the_task_that_needs_candidate_documents() -> None:
    response = client(make_llm()).post("/internal/v1/pt/tasks", json={"requestId": REQUEST_ID}, headers=HEADERS)

    assert response.status_code == 200
    tasks = response.json()["tasks"]
    assert len(tasks) == 7
    assert "PT-ITD-01" not in {task["taskId"] for task in tasks}
    stack = next(task for task in tasks if task["taskId"] == "PT-ITD-04")
    assert stack["artifact"] == "code"
    assert stack["track"] == "정보기술개발"


def test_public_question_set_needs_a_known_task() -> None:
    assert ask(make_llm(), taskId=None).status_code == 400
    assert ask(make_llm(), taskId="PT-ITD-01").status_code == 400


def test_questions_target_criteria_the_presentation_left_weak() -> None:
    llm = make_llm(
        presentation(),
        {
            "questions": [
                {"target_criterion_id": "U1-C3", "intent": "보완 확인", "question": "지연은 어떻게 맞추나요?"},
                {"target_criterion_id": "GENERAL", "intent": "한계", "question": "CDC의 한계는요?"},
            ]
        },
    )

    response = ask(llm)

    assert response.status_code == 200
    body = response.json()
    assert body["questions"] == [
        {"text": "지연은 어떻게 맞추나요?", "targetUnitId": "U1", "intent": "보완 확인", "targetCriterionId": "U1-C3"},
        {"text": "CDC의 한계는요?", "targetUnitId": "U1", "intent": "한계", "targetCriterionId": None},
    ]
    assert body["presentationMeta"] == {"targetUnitIds": ["U1"], "targetCriteriaIds": ["U1-C1", "U1-C2", "U1-C3"]}
    # 발표 판정과 질문 생성 두 번을 부르고, 질문 생성 프롬프트에 덜 드러난 준거가 순서대로 들어간다.
    assert llm.calls == 2
    targets = llm.prompts[1][1].split("# 확인이 필요한 평가준거")[1].split("# 질문 생성 규칙")[0]
    assert targets.index("[U1-C3]") < targets.index("[U1-C2]")
    assert "[U1-C1]" not in targets
    assert body["llm"]["inputTokens"] == 22


def test_thread_merges_presentation_and_answer_then_adds_basic_competency() -> None:
    llm = make_llm(presentation(), qa("full", "트랜잭션 로그를 읽어"))

    response = evaluate(llm)

    assert response.status_code == 200
    body = response.json()
    criteria = {item["criterionId"]: item for item in body["criteria"]}
    # U1-C3은 발표에서 none이었지만 질의응답에서 full이라 더 높은 쪽과 그 근거를 남긴다.
    assert criteria["U1-C3"]["observed"] == "full"
    assert criteria["U1-C3"]["evidence"] == "트랜잭션 로그를 읽어"
    assert criteria["U1-C1"]["observed"] == "full"
    assert criteria["U1-C2"]["observed"] == "partial"
    # 직무 (10+4+10)/30 = 0.8 → 90점, 직업기초는 볼 수 없는 하위능력을 빼고 상(100) → 90×0.8 + 100×0.2
    assert body["scores"]["jobScore"] == 90.0
    assert body["scores"]["basicScore"] == 100.0
    assert body["scores"]["totalScore"] == 92.0
    assert body["status"] == "DONE"
    assert body["rubricVersion"].startswith("public-pt/")
    assert body["feedback"]["summary"] == "도입과 결론이 분명합니다."
    assert body["feedback"]["betterAnswerDirection"] == "적용 판단 기준을 먼저 말하세요."
    assert llm.calls == 2


def test_answer_without_evidence_in_its_text_is_downgraded_before_merge() -> None:
    llm = make_llm(presentation(), qa("full", "말하지 않은 문장"))

    criteria = {item["criterionId"]: item for item in evaluate(llm).json()["criteria"]}

    # 근거가 답변에 없으면 한 단계 낮춘 mostly가 발표의 none보다 높아 남는다.
    assert criteria["U1-C3"]["observed"] == "mostly"
    assert criteria["U1-C3"]["originalObserved"] == "full"
    assert criteria["U1-C3"]["evidenceFlag"] == "not_in_source"


def test_off_topic_presentation_scores_zero() -> None:
    llm = make_llm(presentation(off_topic=True), qa("full", "트랜잭션 로그를 읽어"))

    body = evaluate(llm).json()

    assert body["scores"]["totalScore"] == 0.0
    assert body["scores"]["zeroReason"] == "OFF_TOPIC"
    assert body["criteria"] == []


def test_answer_to_a_general_question_is_not_judged() -> None:
    general = {"questionId": 12, "kind": "FOLLOW_UP", "text": "한계는요?", "answerText": "비용", "precheck": "VALID"}
    llm = make_llm(presentation(), qa("full", "트랜잭션 로그를 읽어"))

    response = evaluate(llm, general)

    # 확인할 준거가 없는 답은 합칠 곳이 없어 발표와 준거 있는 답 두 번만 부른다.
    assert response.status_code == 200
    assert llm.calls == 2
