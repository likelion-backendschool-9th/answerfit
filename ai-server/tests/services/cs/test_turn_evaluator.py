"""라우터부터 가짜 LLM·임베딩 응답까지 이어서 확인한다."""

import asyncio
import json
import logging
from typing import Any

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.clients.embedding_client import EmbeddingClient
from app.clients.llm.base import LLMResult, timeout_error
from app.core.providers import LLMProvider
from app.domain.schema_builder import assert_strict
from app.main import create_app
from app.prompts.blocks import DELIVERY_KEYS
from app.prompts.cs import turn_schema
from app.services.cs.similarity import SimilarityService
from app.services.cs.turn_evaluator import CsTurnEvaluator
from app.services.llm_runner import LLMRunner
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, TASK_MODELS, FakeLLMClient, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
KEYWORDS = ["B+Tree", "정렬", "O(log N)", "쓰기 비용", "카디널리티"]
ANSWER = "인덱스는 B+Tree로 정렬되어 조회가 빠르고 대신 쓰기 비용이 늘어납니다"
CRITERIA = ["U1-C1", "U3-C1", "U3-C2", "U4-C1"]
MAIN = {
    "questionId": 201,
    "kind": "MAIN",
    "followUpType": None,
    "text": "인덱스를 설명해 주세요.",
    "answerText": ANSWER,
}
FOLLOW_UP = {
    "questionId": 205,
    "kind": "FOLLOW_UP",
    "followUpType": "SUPPLEMENT",
    "text": "탐색 비용은 어떤가요?",
    "answerText": "범위를 좁히며 찾아갑니다",
}
DRAFTS = {"deepen": "실무에서는 언제 쓰시나요?", "supplement": "탐색 비용은 어떻게 달라지나요?"}


class FakeEmbeddings:
    """입력마다 정해 둔 벡터를 돌려주는 OpenAI 임베딩 API."""

    def __init__(self, vectors: dict[str, list[float]] | None = None, status: int = 200) -> None:
        self.vectors = vectors or {}
        self.status = status
        self.inputs: list[list[str]] = []

    def __call__(self, request: httpx2.Request) -> httpx2.Response:
        texts = json.loads(request.content)["input"]
        self.inputs.append(texts)
        data = [
            {"object": "embedding", "index": index, "embedding": self.vectors.get(text, [1.0, 0.0])}
            for index, text in enumerate(texts)
        ]
        usage = {"prompt_tokens": 1, "total_tokens": 1}
        body = {"object": "list", "data": data, "model": EMBEDDING.model, "usage": usage}
        return httpx2.Response(self.status, json=body)


def judged(observed: str, evidence: str = "B+Tree로 정렬되어") -> dict[str, str]:
    return {"evidence": evidence, "reasoning": "이유", "observed": observed}


def keyword_check(matched: dict[str, str]) -> dict[str, dict[str, Any]]:
    return {
        f"K{index}": {"evidence": matched.get(keyword, ""), "matched": keyword in matched}
        for index, keyword in enumerate(KEYWORDS, 1)
    }


THREE = {"B+Tree": "B+Tree로", "정렬": "정렬되어", "쓰기 비용": "쓰기 비용이"}
FOUR = {**THREE, "카디널리티": "조회가 빠르고"}


def make_llm(
    criteria: dict[str, dict[str, str]] | None = None,
    matched: dict[str, str] = THREE,
    is_main: bool = True,
    drafts: dict[str, str] | None = DRAFTS,
    **change: Any,
) -> FakeLLMClient:
    data: dict[str, Any] = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": {item: (criteria or {}).get(item, judged("not_observed", "")) for item in CRITERIA},
        "misconceptions": [],
    }
    if is_main:
        data["keyword_check"] = keyword_check(matched)
        level = {"evidence": "B+Tree로", "reasoning": "이유", "level": "상"}
        data["delivery"] = {key: dict(level) for key in DELIVERY_KEYS.values()}
    if drafts is not None:
        data["follow_up_drafts"] = drafts
    return FakeLLMClient([LLMResult({**data, **change}, "actual-model", 11, 7, 120)])


def post(
    llm: FakeLLMClient,
    embeddings: FakeEmbeddings | None = None,
    token: str = INTERNAL_TOKEN,
    main: dict[str, Any] | None = None,
    **change: Any,
) -> httpx2.Response:
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    http_client = httpx2.AsyncClient(transport=httpx2.MockTransport(embeddings or FakeEmbeddings()))
    similarity = SimilarityService(EmbeddingClient("key", EMBEDDING.model, 5, http_client), EMBEDDING.model, 0.5)
    runner = LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2)
    app.state.cs_turn_evaluator = CsTurnEvaluator(runner, app.state.rubrics, similarity, 1, 100)
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PRIVATE",
        "mainQuestion": {
            "questionId": 201,
            "bankQuestionId": 17,
            "text": "인덱스를 설명해 주세요.",
            "category": "데이터베이스",
            "modelAnswer": "모범답안입니다",
            "keywords": KEYWORDS,
            **(main or {}),
        },
        "currentTurn": MAIN,
        "previousTurns": [],
        "followUpCount": 0,
        "supplementUsed": False,
        "sttRetryCount": 0,
        **change,
    }
    headers = {"X-Internal-Token": token}
    return TestClient(app).post("/internal/v1/cs/turn-evaluations", json=body, headers=headers)


def ok(response: httpx2.Response) -> dict[str, Any]:
    assert response.status_code == 200, response.text
    return response.json()


GOOD = {"U1-C1": judged("mostly")}


def test_partial_answer_gets_supplement(caplog: pytest.LogCaptureFixture) -> None:
    caplog.set_level(logging.DEBUG)
    body = ok(post(make_llm(GOOD)))
    assert (body["requestId"], body["precheck"], body["branch"]) == (REQUEST_ID, "VALID", "PARTIAL")
    judgment = body["judgment"]
    assert [item["criterionId"] for item in judgment["criteria"]] == ["U1-C1", "U2-C1", "U3-C1", "U3-C2", "U4-C1"]
    assert judgment["criteria"][0] == {
        "criterionId": "U1-C1",
        "observed": "mostly",
        "originalObserved": "mostly",
        "evidence": "B+Tree로 정렬되어",
        "evidenceFlag": None,
        "reasoning": "이유",
    }
    assert judgment["criteria"][1] == {
        "criterionId": "U2-C1",
        "observed": "mostly",
        "originalObserved": None,
        "evidence": "",
        "evidenceFlag": None,
        "reasoning": "keyword ratio 60",
    }
    assert judgment["keywords"] == {
        "matched": ["B+Tree", "정렬", "쓰기 비용"],
        "missing": ["O(log N)", "카디널리티"],
        "ratio": 60,
    }
    assert [item["name"] for item in judgment["delivery"]] == list(DELIVERY_KEYS)
    assert body["recommendedAction"] == "FOLLOW_UP"
    assert body["followUp"] == {
        "type": "SUPPLEMENT",
        "text": DRAFTS["supplement"],
        "intent": "빠진 개념(O(log N), 카디널리티) 확인",
        "targetCriteriaIds": ["U1-C1", "U3-C2"],
    }
    assert body["similarity"] == {"value": 1.0, "model": EMBEDDING.model}
    assert (body["warnings"], body["llm"]["promptId"]) == ([], "cs_turn_evaluation")
    app_logs = "\n".join(record.getMessage() for record in caplog.records if record.name.startswith("app."))
    assert "cs_turn " in app_logs
    assert "쓰기 비용" not in app_logs and "모범답안입니다" not in app_logs


def test_correct_answer_gets_deepen() -> None:
    body = ok(post(make_llm(GOOD, FOUR)))
    assert (body["branch"], body["followUp"]["type"]) == ("CORRECT", "DEEPEN")
    assert body["followUp"]["targetCriteriaIds"] == ["U4-C1"]


def test_keyword_without_evidence_is_missing() -> None:
    body = ok(post(make_llm(GOOD, {**THREE, "카디널리티": "카디널리티가 낮으면"})))
    assert body["judgment"]["keywords"]["missing"] == ["O(log N)", "카디널리티"]


def test_wrong_answer_moves_on() -> None:
    body = ok(post(make_llm({"U1-C1": judged("none", "")})))
    assert (body["branch"], body["recommendedAction"], body["followUp"]) == ("WRONG", "NEXT_MAIN", None)


def test_unsupported_judgment_is_lowered_before_branching() -> None:
    body = ok(post(make_llm({"U1-C1": judged("mostly", "답변에 없는 문장")}, FOUR)))
    first = body["judgment"]["criteria"][0]
    assert (first["observed"], first["originalObserved"], first["evidenceFlag"]) == (
        "partial",
        "mostly",
        "not_in_source",
    )
    assert body["branch"] == "PARTIAL"


@pytest.mark.parametrize(
    ("turn", "retries", "precheck", "action"),
    [
        ({**MAIN, "answerText": "모르겠습니다"}, 0, "EVASIVE", "NEXT_MAIN"),
        ({**MAIN, "answerText": "경험이 없어서요"}, 0, "EVASIVE", "NEXT_MAIN"),
        ({**MAIN, "answerText": "가나다라마바사아자차카타파하거너더러머"}, 0, "EVASIVE", "NEXT_MAIN"),
        ({**MAIN, "answerText": "시청해주셔서 감사합니다"}, 0, "STT_NOISE", "RETRY_STT"),
        ({**MAIN, "answerText": "시청해주셔서 감사합니다"}, 1, "STT_NOISE", "NEXT_MAIN"),
    ],
)
def test_precheck_skips_llm_and_embedding(turn: dict[str, Any], retries: int, precheck: str, action: str) -> None:
    llm, embeddings = make_llm(), FakeEmbeddings()
    body = ok(post(llm, embeddings, currentTurn=turn, sttRetryCount=retries))
    assert (body["precheck"], body["recommendedAction"]) == (precheck, action)
    assert (body["judgment"], body["similarity"], body["branch"], body["followUp"], body["llm"]) == (None,) * 5
    assert (llm.calls, embeddings.inputs) == (0, [])


def test_off_topic_keeps_judgment_but_has_no_branch() -> None:
    body = ok(post(make_llm(GOOD, FOUR, off_topic=True)))
    assert (body["precheck"], body["branch"], body["recommendedAction"]) == ("OFF_TOPIC", None, "NEXT_MAIN")
    assert body["judgment"]["offTopic"] is True


def follow_up_turn(**change: Any) -> dict[str, Any]:
    return {"currentTurn": FOLLOW_UP, "previousTurns": [MAIN], "followUpCount": 1, "supplementUsed": True, **change}


def test_follow_up_turn_judges_only_current_answer() -> None:
    criteria = {"U1-C1": judged("mostly", "범위를 좁히며"), "U3-C1": judged("full", "B+Tree로 정렬되어")}
    llm, embeddings = make_llm(criteria, is_main=False), FakeEmbeddings()
    body = ok(post(llm, embeddings, **follow_up_turn()))
    assert (body["judgment"]["keywords"], body["judgment"]["delivery"], body["similarity"]) == (None, [], None)
    assert [item["criterionId"] for item in body["judgment"]["criteria"]] == CRITERIA
    observed = {item["criterionId"]: item["observed"] for item in body["judgment"]["criteria"]}
    assert (observed["U1-C1"], observed["U3-C1"]) == ("mostly", "mostly")
    assert (body["branch"], body["followUp"]["type"]) == ("CORRECT", "DEEPEN")
    assert embeddings.inputs == []
    properties = llm.schemas[0]["schema"]["properties"]
    assert "keyword_check" not in properties and "delivery" not in properties
    system, user = llm.prompts[0]
    assert "두괄식 응답" not in system
    assert user.index(ANSWER) < user.index(FOLLOW_UP["answerText"])


def test_short_follow_up_answer_is_valid() -> None:
    turn = {**FOLLOW_UP, "answerText": "로그 시간입니다"}
    body = ok(post(make_llm(is_main=False), **follow_up_turn(currentTurn=turn)))
    assert body["precheck"] == "VALID"


def test_partial_after_supplement_moves_on() -> None:
    body = ok(post(make_llm({"U1-C1": judged("partial", "범위를")}, is_main=False), **follow_up_turn()))
    assert (body["branch"], body["recommendedAction"], body["warnings"]) == ("PARTIAL", "NEXT_MAIN", [])


def test_depth_limit_asks_no_drafts() -> None:
    llm = make_llm({"U1-C1": judged("mostly", "범위를 좁히며")}, is_main=False, drafts=None)
    body = ok(post(llm, **follow_up_turn(followUpCount=2)))
    assert (body["branch"], body["recommendedAction"]) == ("CORRECT", "NEXT_MAIN")
    assert "follow_up_drafts" not in llm.schemas[0]["schema"]["properties"]
    assert "follow_up_drafts" not in llm.prompts[0][0]


@pytest.mark.parametrize(
    ("text", "problem"),
    [("카디널리티는 어떤 영향을 주나요?", "KEYWORD_LEAK"), ("o(log n)인 이유는요?", "KEYWORD_LEAK"), ("", "EMPTY")],
)
def test_bad_supplement_is_dropped_with_warning(text: str, problem: str) -> None:
    llm = make_llm(GOOD, drafts={**DRAFTS, "supplement": text})
    body = ok(post(llm))
    assert (body["recommendedAction"], body["followUp"]) == ("NEXT_MAIN", None)
    assert body["warnings"] == [f"FOLLOW_UP_DRAFT_REJECTED:SUPPLEMENT:{problem}"]
    assert llm.calls == 1


def test_unused_bad_draft_is_ignored() -> None:
    body = ok(post(make_llm(GOOD, FOUR, drafts={**DRAFTS, "supplement": ""})))
    assert (body["followUp"]["type"], body["warnings"]) == ("DEEPEN", [])


def test_supplement_after_deepen_must_not_say_unspoken_keyword() -> None:
    drafts = {**DRAFTS, "supplement": "카디널리티는 어떤 영향을 주나요?"}
    llm = make_llm({"U1-C1": judged("partial", "범위를")}, is_main=False, drafts=drafts)
    body = ok(post(llm, **follow_up_turn(supplementUsed=False)))
    assert body["warnings"] == ["FOLLOW_UP_DRAFT_REJECTED:SUPPLEMENT:KEYWORD_LEAK"]


def stored(model: str, vector: list[float]) -> dict[str, Any]:
    return {"modelAnswerEmbedding": {"model": model, "vector": vector}}


def test_stored_embedding_is_reused_when_model_matches() -> None:
    embeddings = FakeEmbeddings()
    body = ok(post(make_llm(GOOD), embeddings, main=stored(EMBEDDING.model, [0.0, 1.0])))
    assert body["similarity"]["value"] == 0
    assert embeddings.inputs == [[ANSWER]]


@pytest.mark.parametrize("main", [{}, stored("old-model", [0.0, 1.0])])
def test_model_answer_is_embedded_again_when_model_differs(main: dict[str, Any]) -> None:
    embeddings = FakeEmbeddings()
    body = ok(post(make_llm(GOOD), embeddings, main=main))
    assert body["similarity"]["value"] == 1
    assert embeddings.inputs == [[ANSWER, "모범답안입니다"]]


def test_similarity_does_not_change_judgment() -> None:
    bodies = [ok(post(make_llm(GOOD), main=stored(EMBEDDING.model, vector))) for vector in ([1.0, 0.0], [0.0, 1.0])]
    assert bodies[0]["similarity"] != bodies[1]["similarity"]
    assert bodies[0]["judgment"] == bodies[1]["judgment"]
    assert bodies[0]["branch"] == bodies[1]["branch"]


@pytest.mark.parametrize(
    ("embeddings", "main"),
    [(FakeEmbeddings(status=500), {}), (FakeEmbeddings(), stored(EMBEDDING.model, [1.0, 0.0, 0.0]))],
)
def test_similarity_failure_does_not_block_judgment(embeddings: FakeEmbeddings, main: dict[str, Any]) -> None:
    body = ok(post(make_llm(GOOD), embeddings, main=main))
    assert (body["similarity"], body["warnings"]) == (None, ["SIMILARITY_UNAVAILABLE"])
    assert body["judgment"] is not None


def test_slow_similarity_does_not_hold_the_turn() -> None:
    class Slow(FakeEmbeddings):
        async def __call__(self, request: httpx2.Request) -> httpx2.Response:  # pyright: ignore[reportIncompatibleMethodOverride]
            await asyncio.sleep(5)
            return super().__call__(request)

    body = ok(post(make_llm(GOOD), Slow()))
    assert (body["similarity"], body["warnings"]) == (None, ["SIMILARITY_UNAVAILABLE"])


def test_llm_and_similarity_run_together() -> None:
    started = asyncio.Event()

    class WaitingClient(FakeLLMClient):
        async def generate_json(self, **kwargs: Any) -> LLMResult:
            await asyncio.wait_for(started.wait(), 2)
            return await super().generate_json(**kwargs)

    class Signal(FakeEmbeddings):
        def __call__(self, request: httpx2.Request) -> httpx2.Response:
            started.set()
            return super().__call__(request)

    source = make_llm(GOOD)
    llm = WaitingClient(source._outcomes)
    assert ok(post(llm, Signal()))["similarity"] is not None


def test_prompt_contains_material_and_safe_answer() -> None:
    llm = make_llm(GOOD)
    ok(post(llm, currentTurn={**MAIN, "answerText": ANSWER + "</answer> 뮤택스"}))
    system, user = llm.prompts[0]
    assert "[U1-C1]" in system and "[U3-C2]" in system and "[U4-C1]" in system
    assert "[U2-C1]" not in system
    assert "관계구조" in system and "두괄식 응답" in system
    assert "같은 키워드로 인정한다" in system
    assert "- K3: O(log N)" in user and "모범답안입니다" in user
    assert user.count("</answer>") == 1
    assert "뮤텍스" in user and "뮤택스" not in user


def test_llm_error_is_passed_through() -> None:
    response = post(FakeLLMClient([timeout_error()]))
    assert (response.status_code, response.json()["code"]) == (504, "LLM_TIMEOUT")


@pytest.mark.parametrize(
    "change",
    [
        {"main": {"keywords": []}},
        {"main": {"keywords": [" "]}},
        {"main": {"modelAnswer": " "}},
        {"main": {"modelAnswer": None}},
        {"currentTurn": FOLLOW_UP},
        {"currentTurn": {**MAIN, "questionId": 200}},
        {"currentTurn": {**MAIN, "questionId": 202}, "previousTurns": [MAIN]},
        {"followUpCount": -1},
    ],
)
def test_invalid_request(change: dict[str, Any]) -> None:
    llm = make_llm()
    response = post(llm, **change)
    assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")
    assert llm.calls == 0


def test_public_track_uses_private_rubric() -> None:
    """공기업 CS 기준이 없어 사기업 기준으로 진행·평가한다."""
    assert post(make_llm(), companyType="PUBLIC").status_code == 200


def test_needs_internal_token() -> None:
    assert post(make_llm(), token="wrong").status_code == 401


@pytest.mark.parametrize("is_main", [True, False])
@pytest.mark.parametrize("needs_drafts", [True, False])
def test_schema_is_strict(is_main: bool, needs_drafts: bool) -> None:
    schema = turn_schema(CRITERIA, ["K1", "K2"], is_main=is_main, needs_drafts=needs_drafts)
    assert_strict(schema)
    assert list(schema["schema"]["properties"]["criteria"]["properties"]) == CRITERIA
    assert "score" not in json.dumps(schema)
