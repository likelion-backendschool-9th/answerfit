"""공기업 경험면접: 직무 판단, 서류 질문의 NCS 목표, 답변 점검(원본 next_action), 최종 판정·점수."""

from typing import Any

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.clients.llm.base import LLMResult
from app.core.providers import LLMProvider
from app.main import create_app
from app.prompts.public import experience as prompts
from app.rubrics.public_experience import DEFAULT_TRACK, load_public_experience
from app.services.experience.document_excerpts import DocumentExcerpter
from app.services.experience.public import PublicThreadEvaluator, PublicTurnChecker
from app.services.experience.question_generator import QuestionGenerator
from app.services.llm_runner import LLMRunner
from tests.fakes import (
    EMBEDDING,
    INTERNAL_TOKEN,
    PROVIDER_MODELS,
    TASK_MODELS,
    FakeEmbedder,
    FakeLLMClient,
    make_settings,
)
from tests.services.experience.test_question_generator import COVER_LETTER, LIMITS, QUOTE, TEXTS

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
DATA = load_public_experience()
UNIT = "ITD-J05"
CRITERIA = prompts.criterion_ids(DATA.unit(UNIT))
ANSWER = "주문 서버의 배치 작업을 제가 직접 나눠서 구현했고 실패 건은 재처리 큐로 보냈습니다"
MAIN = {"questionId": 101, "kind": "MAIN", "text": "메인 질문입니다", "answerText": ANSWER}
JD_DEV = {
    "documentId": 12,
    "docType": "JOB_DESCRIPTION",
    "title": "공고",
    "text": "화면 구현과 인터페이스 구현, 요구사항 분석",
}
JD_OPS = {
    "documentId": 12,
    "docType": "JOB_DESCRIPTION",
    "title": "공고",
    "text": "빅데이터 플랫폼 모니터링과 기술지원 요청",
}


def runner(*data: dict[str, Any]) -> tuple[LLMRunner, FakeLLMClient]:
    llm = FakeLLMClient(LLMResult(item, "actual-model", 11, 7, 120) for item in data)
    return LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2), llm


def client(llm_runner: LLMRunner) -> TestClient:
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    app.state.question_generator = QuestionGenerator(
        llm_runner,
        app.state.rubrics,
        LIMITS,
        60,
        DocumentExcerpter(FakeEmbedder(), LIMITS.document_max_chars, 5),
    )
    app.state.public_turn_checker = PublicTurnChecker(llm_runner, app.state.rubrics, 1)
    app.state.public_thread_evaluator = PublicThreadEvaluator(llm_runner, app.state.rubrics, 60)
    return TestClient(app)


def post(llm_runner: LLMRunner, path: str, body: dict[str, Any]) -> httpx2.Response:
    body = {"requestId": REQUEST_ID, "companyType": "PUBLIC", **body}
    return client(llm_runner).post(
        f"/internal/v1/experience/{path}", json=body, headers={"X-Internal-Token": INTERNAL_TOKEN}
    )


@pytest.mark.parametrize(
    ("texts", "track"), [([JD_DEV["text"]], "ITD"), ([JD_OPS["text"]], "ITO"), ([""], DEFAULT_TRACK)]
)
def test_detects_track_from_documents(texts: list[str], track: str) -> None:
    assert DATA.detect_track(texts) == track


# --- 질문 생성: 사기업 생성기 + 직무의 NCS 능력단위 ---


def candidate(index: int, units: list[str], criteria: list[str]) -> dict[str, Any]:
    return {
        "text": TEXTS[index],
        "target_unit_ids": units,
        "target_criteria_ids": criteria,
        "competency_id": "NONE",
        "source_document_id": "11",
        "source_quote": QUOTE,
        "experience_ref": f"경험{index}",
        "claim_type": "TECHNICAL",
        "tech_keywords": [],
        "intent": "의도",
        "hint": "힌트",
    }


def test_question_set_targets_one_ncs_unit_of_detected_track() -> None:
    batch = [candidate(i, [UNIT, "ITD-J01"], [CRITERIA[0], "ITD-J01-C1"]) for i in range(3)]
    llm_runner, llm = runner({"reasoning": "", "candidates": batch})
    body = {"questionCount": 3, "documents": [COVER_LETTER, JD_DEV], "competencies": [], "experiences": []}
    response = post(llm_runner, "question-sets", body)
    assert response.status_code == 200, response.text
    questions = response.json()["questions"]
    assert [(q["targetUnitIds"], q["targetCriteriaIds"]) for q in questions] == [([UNIT], [CRITERIA[0]])] * 3
    system, _ = llm.prompts[0]
    # 스키마와 프롬프트에 고른 직무의 능력단위만 있어 다른 직무 능력단위는 고를 수 없다.
    assert "ITD-J05" in system and "ITO-J01" not in system
    assert "ITO-J01" not in str(llm.schemas[0])


# --- 답변 점검 ---


def frame(**status: str) -> dict[str, Any]:
    return {key: {"evidence": "", "reasoning": "", "status": status.get(key, "clear")} for key in prompts.FRAME_KEYS}


def check(**change: Any) -> dict[str, Any]:
    return {
        "evasive": False,
        "no_experience": False,
        "hypothetical_only": False,
        "gaps_reasoning": "",
        "gaps": [],
        "frame": frame(),
        **change,
    }


def turn_check(llm_runner: LLMRunner, **change: Any) -> dict[str, Any]:
    body = {
        "mainQuestion": {"questionId": 101, "rubricMeta": {"targetUnitIds": [UNIT], "targetCriteriaIds": CRITERIA[:2]}},
        "currentTurn": MAIN,
        "followUpCount": 0,
        "sttRetryCount": 0,
        **change,
    }
    response = post(llm_runner, "turn-checks", body)
    assert response.status_code == 200, response.text
    return response.json()


def test_gap_comes_before_missing_frame() -> None:
    llm_runner, llm = runner(check(gaps=["metric_only", "team_only"], frame=frame(action="missing")))
    body = turn_check(llm_runner)
    neutral = {gap["gap"]: gap["question"] for gap in DATA.guide["neutral_probes"]}
    assert body["recommendedAction"] == "FOLLOW_UP"
    assert body["followUp"] == {
        "type": "PROBE",
        "probeId": "GAP-team_only",
        "targetCriterionId": None,
        "text": neutral["team_only"],
    }
    system, user = llm.prompts[0]
    assert system == "" and ANSWER in user


def test_missing_frame_uses_unit_probe_pool_then_common_question() -> None:
    pool = [p for p in DATA.unit(UNIT)["probe_pool"] if p["slot"] == "action"]
    llm_runner, _ = runner(check(frame=frame(action="missing")))
    assert turn_check(llm_runner)["followUp"]["probeId"] == pool[0]["pid"]
    asked = [p["pid"] for p in pool]
    llm_runner, _ = runner(check(frame=frame(action="missing")))
    assert turn_check(llm_runner, askedProbeIds=asked, followUpCount=1)["followUp"]["probeId"] == "COMMON-action"


def test_complete_frame_asks_one_deepen_question() -> None:
    llm_runner, _ = runner(check())
    assert turn_check(llm_runner)["followUp"]["probeId"].startswith("DEEP-T04-")
    llm_runner, _ = runner(check())
    body = turn_check(llm_runner, askedProbeIds=["DEEP-T04-1"], followUpCount=1)
    assert (body["recommendedAction"], body["followUp"]) == ("NEXT_MAIN", None)


def test_hypothetical_answer_gets_one_fallback() -> None:
    llm_runner, _ = runner(check(hypothetical_only=True))
    body = turn_check(llm_runner)
    assert body["followUp"]["probeId"] == "FALLBACK"
    assert body["followUp"]["text"] == prompts.HYPOTHETICAL_FOLLOWUP
    llm_runner, _ = runner(check(hypothetical_only=True))
    assert turn_check(llm_runner, askedProbeIds=["FALLBACK"], followUpCount=1)["recommendedAction"] == "NEXT_MAIN"


@pytest.mark.parametrize(
    ("answer", "change", "action"),
    [
        ("시청해주셔서 감사합니다", {}, "RETRY_STT"),
        ("시청해주셔서 감사합니다", {"sttRetryCount": 1}, "NEXT_MAIN"),
    ],
)
def test_stt_noise_needs_no_llm(answer: str, change: dict[str, Any], action: str) -> None:
    llm_runner, llm = runner()
    body = turn_check(llm_runner, currentTurn={**MAIN, "answerText": answer}, **change)
    assert (body["precheck"], body["recommendedAction"], llm.calls) == ("STT_NOISE", action, 0)


def test_probe_limit_moves_to_next_main() -> None:
    llm_runner, _ = runner(check(frame=frame(action="missing")))
    assert turn_check(llm_runner, followUpCount=DATA.max_probes)["recommendedAction"] == "NEXT_MAIN"


def test_unit_must_be_one_ncs_job_unit() -> None:
    llm_runner, _ = runner()
    body = {
        "mainQuestion": {"questionId": 101, "rubricMeta": {"targetUnitIds": ["U2"], "targetCriteriaIds": ["U2-C1"]}},
        "currentTurn": MAIN,
        "followUpCount": 0,
        "sttRetryCount": 0,
    }
    assert post(llm_runner, "turn-checks", body).json()["code"] == "INVALID_INPUT"


# --- 최종 판정 ---


def judged(observed: str, evidence: str = "") -> dict[str, str]:
    return {"evidence": evidence, "reasoning": "이유", "observed": observed}


def evaluation(criteria: dict[str, dict[str, str]], **change: Any) -> dict[str, Any]:
    return {
        "not_assessable_reasoning": "",
        "not_assessable": False,
        "evidence_status_reasoning": "",
        "evidence_status": "self",
        "criteria": {cid: criteria.get(cid, judged("not_measured")) for cid in CRITERIA},
        "frame": {key: {"status": "clear", "comment": ""} for key in prompts.FRAME_KEYS},
        "blind_violations": [],
        "strengths": ["잘한 점"],
        "improvements": ["개선할 점"],
        "not_verified": [],
        "better_answer_direction": "방향",
        **change,
    }


def evaluate(llm_runner: LLMRunner, turns: list[dict[str, Any]] | None = None) -> dict[str, Any]:
    thread = {
        "mainQuestionId": 101,
        "intent": "배치 구현 경험",
        "rubricMeta": {"targetUnitIds": [UNIT], "targetCriteriaIds": CRITERIA[:2]},
        "turns": turns or [{**MAIN, "precheck": "VALID"}],
    }
    response = post(llm_runner, "thread-evaluations", {"thread": thread, "hasJobDescription": True})
    assert response.status_code == 200, response.text
    return response.json()


@pytest.mark.parametrize("thread_evaluation", [False, True], ids=["turn-check", "thread-evaluation"])
def test_public_conversation_keeps_markup_as_text(thread_evaluation: bool) -> None:
    question = "어떤 <batch> & <queue> 설정을 적용했나요?"
    quote = "<batch> & <queue> 설정을 적용했습니다"
    escaped_quote = "&lt;batch&gt; &amp; &lt;queue&gt; 설정을 적용했습니다"
    turn = {**MAIN, "text": question, "answerText": f"{ANSWER}. {quote}"}

    if thread_evaluation:
        llm_runner, llm = runner(evaluation({CRITERIA[0]: judged("full", escaped_quote)}))
        body = evaluate(llm_runner, [{**turn, "precheck": "VALID"}])
        criterion = next(item for item in body["criteria"] if item["criterionId"] == CRITERIA[0])
        assert (criterion["evidence"], criterion["observed"]) == (quote, "full")
    else:
        llm_runner, llm = runner(check())
        assert turn_check(llm_runner, currentTurn=turn)["precheck"] == "VALID"

    _, user = llm.prompts[0]
    assert (
        "[면접관] 어떤 &lt;batch&gt; &amp; &lt;queue&gt; 설정을 적용했나요?\n"
        f"[지원자]\n<candidate_answer>\n{ANSWER}. {escaped_quote}\n</candidate_answer>"
    ) in user


def test_thread_scores_with_public_scale_and_skips_not_measured() -> None:
    quote = "배치 작업을 제가 직접 나눠서 구현했고"
    criteria = {
        CRITERIA[0]: judged("full", quote),
        CRITERIA[1]: judged("full", "답변에 없는 말"),
        CRITERIA[2]: judged("none"),
    }
    llm_runner, _ = runner(evaluation(criteria))
    body = evaluate(llm_runner)
    observed = {item["criterionId"]: (item["observed"], item["originalObserved"]) for item in body["criteria"]}
    assert observed[CRITERIA[0]] == ("full", "full")
    assert observed[CRITERIA[1]] == ("mostly", "full")  # 근거가 답변에 없어 한 단계 낮춤
    assert observed[CRITERIA[3]] == ("not_observed", "not_observed")
    unit = body["scores"]["units"][0]
    # (10 + 7 + 0) / 30 = 56.67% → 보통(50)~우수(70) 사이 연속 점수
    assert (unit["unitId"], unit["measuredCriteria"], unit["totalCriteria"], unit["level"]) == (UNIT, 3, 8, "보통")
    assert body["scores"]["basicScore"] is None and body["scores"]["partial"] is True
    assert body["status"] == "DONE" and body["rubricVersion"].startswith("public-experience/")
    assert body["feedback"]["questionIntent"] == "배치 구현 경험" and body["delivery"] == []


def test_not_assessable_thread_has_no_score() -> None:
    llm_runner, _ = runner(evaluation({}, not_assessable=True))
    body = evaluate(llm_runner)
    assert (body["status"], body["criteria"], body["scores"]["totalScore"]) == ("NOT_ASSESSABLE", [], None)


def test_evasive_main_answer_is_zero_without_llm() -> None:
    llm_runner, llm = runner()
    body = evaluate(llm_runner, [{**MAIN, "precheck": "EVASIVE"}])
    assert (body["scores"]["zeroReason"], body["scores"]["totalScore"], llm.calls) == ("EVASIVE", 0.0, 0)
