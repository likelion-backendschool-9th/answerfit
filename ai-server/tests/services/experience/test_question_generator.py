"""라우터부터 가짜 LLM 응답까지 이어서 확인한다."""

import asyncio
import logging
from typing import Any

import httpx2
import pytest
from fastapi.testclient import TestClient

from app.clients.llm.base import LLMResult, timeout_error
from app.core.errors import AppError, ErrorCode
from app.core.providers import LLMProvider
from app.domain.schema_builder import assert_strict
from app.enums import CompanyType, InterviewType
from app.main import create_app
from app.prompts.experience import question_schema
from app.rubrics.loader import load_bundles
from app.services.experience.document_excerpts import DocumentExcerpter
from app.services.experience.question_generator import QuestionGenerator
from app.services.experience.question_validator import QuestionLimits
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

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
LIMITS = QuestionLimits(15000, 150, 10, 0.6, 2, 2, 2)
QUOTE = "주문 조회 API 응답 시간을 3초에서 0.4초로 줄였습니다"
COVER_LETTER = {"documentId": 11, "docType": "COVER_LETTER", "title": "자소서", "text": f"저는 {QUOTE}."}
PORTFOLIO = {"documentId": 13, "docType": "PORTFOLIO", "title": "포폴", "text": "포트폴리오에만 있는 긴 문장입니다"}
JD = {"documentId": 12, "docType": "JOB_DESCRIPTION", "title": "공고", "text": "대용량 트래픽 경험자를 찾습니다"}
SKILL = {"competencyId": 31, "name": "대용량 트래픽", "description": "설명", "evidence": None}
TEXTS = [
    "느려진 원인을 어떻게 찾으셨나요?",
    "배포 자동화를 시작한 계기를 들려주세요.",
    "동료와 의견이 달랐던 순간을 설명해 주세요.",
    "테스트 범위를 정한 기준이 궁금합니다.",
    "장애 알림을 설계한 과정을 말씀해 주십시오.",
    "문서화에서 맡은 역할은 무엇이었습니까?",
    "외부 결제 연동 실패를 막은 방법을 알려 주세요.",
    "인덱스 순서를 바꾼 판단 근거가 있었나요?",
]


def item(index: int, unit: str = "U1", **change: Any) -> dict[str, Any]:
    return {
        "text": TEXTS[index],
        "target_unit_ids": [unit],
        "target_criteria_ids": [f"{unit}-C1"],
        "competency_id": "NONE",
        "source_document_id": "11",
        "source_quote": QUOTE,
        "experience_ref": f"경험{index}",
        "claim_type": "TECHNICAL",
        "tech_keywords": [],
        "intent": "의도",
        "hint": "힌트",
        **change,
    }


def make_llm(*batches: list[dict[str, Any]]) -> FakeLLMClient:
    return FakeLLMClient(
        LLMResult({"reasoning": "", "candidates": batch}, "actual-model", 11, 7, 120) for batch in batches
    )


def post(
    llm: FakeLLMClient,
    token: str = INTERNAL_TOKEN,
    timeout_s: float = 60,
    embedder: FakeEmbedder | None = None,
    excerpt_timeout_s: float = 5,
    **change: Any,
) -> httpx2.Response:
    embedder = embedder or FakeEmbedder()
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    runner = LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2)
    app.state.question_generator = QuestionGenerator(
        runner,
        app.state.rubrics,
        LIMITS,
        timeout_s,
        DocumentExcerpter(embedder, LIMITS.document_max_chars, excerpt_timeout_s),
    )
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PRIVATE",
        "questionCount": 5,
        "documents": [COVER_LETTER, PORTFOLIO, JD],
        "competencies": [SKILL],
        "experiences": [],
        **change,
    }
    headers = {"X-Internal-Token": token}
    return TestClient(app).post("/internal/v1/experience/question-sets", json=body, headers=headers)


def texts(response: httpx2.Response) -> list[str]:
    assert response.status_code == 200, response.text
    return [question["text"] for question in response.json()["questions"]]


BAD_QUOTE = {"source_quote": "서류에 없는 문장을 인용했습니다"}


def test_seven_candidates_with_two_bad_quotes_return_five(caplog: pytest.LogCaptureFixture) -> None:
    caplog.set_level(logging.DEBUG)
    batch = [
        item(0, "U2", competency_id="31"),
        item(1, **BAD_QUOTE),
        item(2),
        item(3, source_document_id="13"),
        item(4),
        item(5),
        item(6),
    ]
    llm = make_llm(batch)
    response = post(llm)
    assert texts(response) == [TEXTS[index] for index in (0, 2, 4, 5, 6)]
    body = response.json()
    assert body["requestId"] == REQUEST_ID
    assert body["questions"][0] == {
        "order": 1,
        "text": TEXTS[0],
        "targetUnitIds": ["U2"],
        "targetCriteriaIds": ["U2-C1"],
        "competencyId": 31,
        "sourceDocumentId": 11,
        "sourceQuote": QUOTE,
        "experienceRef": "경험0",
        "claimType": "TECHNICAL",
        "intent": "의도",
        "hint": "힌트",
    }
    assert body["questions"][1]["competencyId"] is None
    assert [question["order"] for question in body["questions"]] == [1, 2, 3, 4, 5]
    assert (body["attempts"], body["warnings"]) == (1, [])
    assert body["llm"]["promptId"] == "exp_question_generation"
    assert body["llm"]["rubricVersion"]
    assert "질문 후보를 7개" in llm.prompts[0][1]
    app_logs = "\n".join(record.getMessage() for record in caplog.records if record.name.startswith("app."))
    assert "QUOTE_NOT_FOUND" in app_logs
    assert QUOTE not in app_logs and TEXTS[0] not in app_logs


def test_regenerates_only_missing_questions() -> None:
    first = [item(0, "U2"), item(1), item(2), item(3), *(item(index, **BAD_QUOTE) for index in (4, 5, 6))]
    llm = make_llm(first, [item(7)])
    response = post(llm)
    assert texts(response) == [TEXTS[index] for index in (0, 1, 2, 3, 7)]
    body = response.json()
    assert body["attempts"] == 2
    assert (body["llm"]["inputTokens"], body["llm"]["outputTokens"], body["llm"]["latencyMs"]) == (22, 14, 240)
    user = llm.prompts[1][1]
    assert "질문 후보를 1개" in user
    assert user.count("<selected_question>\n") == 4
    assert user.count('<rejected_question reason="QUOTE_NOT_FOUND">') == 3


def test_regenerates_when_u2_is_missing() -> None:
    llm = make_llm([item(index) for index in range(7)], [item(7, "U2")])
    response = post(llm)
    assert texts(response) == [TEXTS[index] for index in (0, 1, 2, 3, 7)]
    assert "주 단위가 U2" in llm.prompts[1][1]


def test_no_u2_after_retries_is_422() -> None:
    llm = make_llm([item(index) for index in range(7)], [item(7)], [item(7)])
    response = post(llm)
    assert (response.status_code, response.json()["code"]) == (422, "QUESTION_GENERATION_FAILED")
    assert "U2 질문 없음" in response.json()["message"]


def test_still_short_after_two_regenerations_is_422() -> None:
    bad = [item(0, **BAD_QUOTE)]
    llm = make_llm(bad, bad, bad)
    response = post(llm)
    assert (response.status_code, response.json()["code"]) == (422, "QUESTION_GENERATION_FAILED")
    assert "QUOTE_NOT_FOUND 3" in response.json()["message"]
    assert QUOTE not in response.text
    assert llm.calls == 3


def test_selection_conflict_is_reported_to_regeneration() -> None:
    same: dict[str, Any] = {"tech_keywords": ["Redis"]}
    llm = make_llm([item(0, "U2", **same), item(1, **same), item(2)], [item(3)])
    assert texts(post(llm, questionCount=3)) == [TEXTS[index] for index in (0, 2, 3)]
    assert 'reason="KEYWORD_OVERLAP"' in llm.prompts[1][1]


def test_llm_error_is_passed_through() -> None:
    response = post(FakeLLMClient([timeout_error()]))
    assert (response.status_code, response.json()["code"]) == (504, "LLM_TIMEOUT")


def test_total_timeout_covers_regeneration() -> None:
    class SlowRegenerationClient(FakeLLMClient):
        async def generate_json(self, **kwargs: Any) -> LLMResult:
            if self.calls:
                await asyncio.sleep(5)
            return await super().generate_json(**kwargs)

    batch = [item(0, **BAD_QUOTE)]
    result = LLMResult({"reasoning": "", "candidates": batch}, "actual-model", 11, 7, 120)
    response = post(SlowRegenerationClient([result]), timeout_s=0.2)
    assert (response.status_code, response.json()["code"]) == (504, "LLM_TIMEOUT")


BATCH = [item(0, "U2"), item(1, target_criteria_ids=["U1-C1", "U1-C4"]), item(2)]


@pytest.mark.parametrize(
    ("change", "kept"),
    [
        ({"documents": [COVER_LETTER], "competencies": []}, False),
        ({"documents": [COVER_LETTER, {**JD, "text": " "}], "competencies": []}, False),
        ({"documents": [COVER_LETTER, JD], "competencies": []}, True),
        ({"documents": [COVER_LETTER], "competencies": [SKILL]}, True),
    ],
)
def test_jd_criterion_needs_job_posting(change: dict[str, Any], kept: bool) -> None:
    body = post(make_llm(BATCH), questionCount=3, **change).json()
    assert ("U1-C4" in body["questions"][1]["targetCriteriaIds"]) is kept


@pytest.mark.parametrize(
    "documents",
    [[JD], [{**COVER_LETTER, "text": ""}, JD], [{**COVER_LETTER, "text": " \n"}, {**PORTFOLIO, "text": ""}]],
)
def test_no_readable_source_is_422_without_llm(documents: list[dict[str, Any]]) -> None:
    llm = make_llm()
    response = post(llm, documents=documents)
    assert (response.status_code, response.json()["code"]) == (422, "DOCUMENT_TEXT_UNAVAILABLE")
    assert llm.calls == 0


@pytest.mark.parametrize(
    "change",
    [
        {"questionCount": 2},
        {"questionCount": 9},
        {"documents": []},
        {"documents": [COVER_LETTER, COVER_LETTER]},
        {"documents": [{**COVER_LETTER, "docType": "RESUME"}]},
        {"competencies": [SKILL, SKILL]},
    ],
)
def test_invalid_request(change: dict[str, Any]) -> None:
    response = post(make_llm(), **change)
    assert (response.status_code, response.json()["code"]) == (400, "INVALID_INPUT")


def test_needs_internal_token() -> None:
    assert post(make_llm(), token="wrong").status_code == 401


def test_document_within_limit_goes_whole() -> None:
    llm, embedder = make_llm(BATCH), FakeEmbedder()
    body = post(
        llm, embedder=embedder, questionCount=3, documents=[COVER_LETTER, {**PORTFOLIO, "text": "힣" * 15000}]
    ).json()
    assert body["warnings"] == []
    assert llm.prompts[0][1].count("힣") == 15000
    assert embedder.calls == []


def test_long_document_keeps_parts_close_to_competency() -> None:
    """한도를 넘으면 직무역량(트래픽)과 가까운 문단만 싣고, 빠진 곳은 …로 표시한다."""
    filler = ["가" * 900] * 30
    paragraphs = [*filler[:15], "트래픽이 몰린 날 캐시를 붙였습니다" + "나" * 800, *filler[15:]]
    llm, embedder = make_llm(BATCH), FakeEmbedder()
    long = {**PORTFOLIO, "text": "\n\n".join(paragraphs)}
    body = post(llm, embedder=embedder, questionCount=3, documents=[COVER_LETTER, long]).json()
    user = llm.prompts[0][1]
    assert body["warnings"] == ["DOCUMENT_EXCERPTED:13"]
    assert "트래픽이 몰린 날 캐시를 붙였습니다" in user
    assert "\n…\n" in user
    assert embedder.calls[0][0].startswith("이름: 대용량 트래픽")


def test_excerpt_falls_back_to_spread_when_embedding_fails() -> None:
    llm = make_llm(BATCH)
    embedder = FakeEmbedder(error=AppError(ErrorCode.EMBEDDING_FAILED, "실패"))
    long = {**PORTFOLIO, "text": "\n\n".join(f"{index}번 문단 " + "가" * 900 for index in range(40))}
    response = post(llm, embedder=embedder, questionCount=3, documents=[COVER_LETTER, long])
    assert response.status_code == 200
    user = llm.prompts[0][1]
    # 16조각이 들어가 0, 2, 5, … 20, … 37번째 문단을 고른다
    assert all(f"\n…\n{index}번 문단 " in user for index in (2, 20, 37))
    assert "\n…\n1번 문단 " not in user


def test_slow_embedding_falls_back_to_spread_within_excerpt_timeout() -> None:
    """임베딩이 늦으면 발췌 상한에서 끊고 고르게 골라 질문을 만든다."""
    llm = make_llm(BATCH)
    embedder = FakeEmbedder(delay_s=5)
    long = {**PORTFOLIO, "text": "\n\n".join(f"{index}번 문단 " + "가" * 900 for index in range(40))}
    response = post(llm, embedder=embedder, excerpt_timeout_s=0.05, questionCount=3, documents=[COVER_LETTER, long])
    assert response.status_code == 200
    assert response.json()["warnings"] == ["DOCUMENT_EXCERPTED:13"]
    assert "\n…\n20번 문단 " in llm.prompts[0][1]


def test_long_documents_share_one_embedding_request() -> None:
    """긴 서류가 둘이어도 검색어는 한 번만 넣고 한 번에 임베딩한다."""
    llm, embedder = make_llm(BATCH), FakeEmbedder()
    filler = "\n\n".join("가" * 900 for _ in range(20))
    cover = {**COVER_LETTER, "text": COVER_LETTER["text"] + "\n\n" + filler}
    long = {**PORTFOLIO, "text": filler}
    body = post(llm, embedder=embedder, questionCount=3, documents=[cover, long]).json()
    assert sorted(body["warnings"]) == sorted(
        [f"DOCUMENT_EXCERPTED:{COVER_LETTER['documentId']}", f"DOCUMENT_EXCERPTED:{PORTFOLIO['documentId']}"]
    )
    assert len(embedder.calls) == 1
    assert sum(text.startswith("이름: 대용량 트래픽") for text in embedder.calls[0]) == 1


def test_prompt_contains_data_and_rules() -> None:
    experience = {
        "experienceId": 7,
        "title": "캡스톤</experience>",
        "activityType": "PROJECT",
        "organizationName": None,
        "myPosition": "백엔드",
        "details": [{"keyword": ["JPA", "Redis"], "content": "내용", "performance": "성과"}],
    }
    llm = make_llm(BATCH)
    post(llm, questionCount=3, experiences=[experience])
    system, user = llm.prompts[0]
    bundle = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE]
    for key in ("claim_routing", "past_behavior_first", "evidence", "diversity", "coverage", "fallback", "forbidden"):
        assert bundle.type_rubric.rules["_question_rules"][key] in system
    assert all(criterion in system for unit in bundle.task.job_competencies for criterion in unit.criterion_ids)
    assert bundle.task.instruction in system
    assert "STT" not in system
    assert '<document id="11" type="COVER_LETTER">' in user
    assert '<competency id="31">' in user
    assert '<experience id="7">' in user and user.count("</experience>") == 1
    assert "키워드: JPA, Redis" in user and "소속" not in user


def test_schema_excludes_job_description_from_sources() -> None:
    task = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE].task
    llm_schema = question_schema(task, [31], [11, 13])
    assert_strict(llm_schema)
    properties = llm_schema["schema"]["properties"]["candidates"]["items"]["properties"]
    assert properties["source_document_id"]["enum"] == ["11", "13"]
    assert properties["competency_id"]["enum"] == ["31", "NONE"]
    assert properties["target_unit_ids"]["items"]["enum"] == ["U1", "U2", "U3", "U4", "U5"]


def test_job_description_as_source_is_a_schema_violation() -> None:
    from_jd = [item(0, "U2", source_document_id="12", source_quote=JD["text"])]
    llm = make_llm(from_jd, from_jd)
    response = post(llm, questionCount=3)
    assert (response.status_code, response.json()["code"]) == (502, "LLM_SCHEMA_VIOLATION")
    schema = llm.schemas[0]["schema"]["properties"]["candidates"]["items"]["properties"]
    assert schema["source_document_id"]["enum"] == ["11", "13"]
