"""경험 적합도: 라우터부터 가짜 LLM 응답까지."""

from typing import Any

import httpx2
from fastapi.testclient import TestClient

from app.clients.llm.base import LLMResult
from app.core.providers import LLMProvider
from app.main import create_app
from app.services.experience.experience_fit import ExperienceFitJudge, _known_id
from app.services.llm_runner import LLMRunner
from tests.fakes import EMBEDDING, INTERNAL_TOKEN, PROVIDER_MODELS, TASK_MODELS, FakeLLMClient, make_settings

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
ANSWER = "축제 예매 서비스에서 Redis 캐시를 붙여 응답 시간을 줄였습니다. 저는 백엔드를 맡았습니다."
FESTIVAL = {
    "experienceId": 7,
    "title": "축제 예매 서비스",
    "activityType": "PROJECT",
    "details": [{"keyword": ["Redis"], "content": "예매 오픈 때 캐시를 붙였다", "performance": "응답 3초에서 0.4초"}],
}
SEARCH = {
    "experienceId": 8,
    "title": "캠퍼스 검색 개선",
    "activityType": "PROJECT",
    "details": [{"keyword": ["APM"], "content": "APM 지표로 느린 쿼리를 찾아 인덱스를 바꿨다", "performance": None}],
}


def fit(**change: Any) -> dict[str, Any]:
    return {
        "used_experience_reasoning": "축제 예매 이야기다",
        "used_experience_id": "7",
        "used_answer_quote": "축제 예매 서비스에서 Redis 캐시를 붙여",
        "fit_level": "FAIR",
        "recommended_experience_id": "8",
        "recommended_experience_quote": "APM 지표로 느린 쿼리를 찾아",
        "fit_comment": "병목을 찾는 과정을 묻는 질문에는 검색 개선 경험도 잘 맞을 수 있어요.",
        "mismatch_comment": "",
        **change,
    }


def post(data: dict[str, Any], **change: Any) -> tuple[httpx2.Response, FakeLLMClient]:
    llm = FakeLLMClient([LLMResult(data, "actual-model", 11, 7, 120)])
    app = create_app(make_settings(), PROVIDER_MODELS, EMBEDDING)
    runner = LLMRunner({LLMProvider.OPENAI: llm}, TASK_MODELS, 2)
    app.state.experience_fit_judge = ExperienceFitJudge(runner, app.state.rubrics, 60)
    body = {
        "requestId": REQUEST_ID,
        "companyType": "PRIVATE",
        "thread": {
            "mainQuestionId": 101,
            "intent": "성능 병목을 찾은 과정을 확인",
            "rubricMeta": {"targetUnitIds": ["U2"], "targetCriteriaIds": ["U2-C1"]},
            "turns": [
                {
                    "questionId": 101,
                    "kind": "MAIN",
                    "text": "느려진 원인을 어떻게 찾으셨나요?",
                    "answerText": ANSWER,
                    "precheck": "VALID",
                }
            ],
        },
        "experiences": [FESTIVAL, SEARCH],
        **change,
    }
    response = TestClient(app).post(
        "/internal/v1/experience/experience-fits", json=body, headers={"X-Internal-Token": INTERNAL_TOKEN}
    )
    return response, llm


def test_judges_used_and_recommended_experience_from_answer_and_registered_text() -> None:
    response, llm = post(fit())
    body = response.json()
    assert response.status_code == 200
    assert body["mainQuestionId"] == 101
    assert (body["usedExperienceId"], body["fitLevel"], body["recommendedExperienceId"]) == (7, "FAIR", 8)
    assert body["fitComment"].startswith("병목을 찾는 과정")
    assert body["warnings"] == []
    user = llm.prompts[0][1]
    assert '<experience id="7">' in user and '<experience id="8">' in user
    assert "<document" not in user
    assert ANSWER in user


def test_unknown_experience_id_is_none() -> None:
    """스키마 enum이 먼저 막지만, 요청에 없는 ID가 오면 코드에서도 NONE으로 본다."""
    texts = {7: "축제", 8: "검색"}
    assert [_known_id(value, texts) for value in ("7", "99", "NONE", "x")] == [7, None, None, None]


def test_used_experience_is_unconfirmed_when_quote_is_not_in_answer() -> None:
    body = post(fit(used_answer_quote="검색 서비스의 인덱스를 바꿨습니다", mismatch_comment="기간이 달라요."))[0].json()
    assert (body["usedExperienceId"], body["fitLevel"], body["mismatchComment"]) == (None, None, "")
    assert body["recommendedExperienceId"] == 8
    assert body["warnings"] == ["USED_QUOTE_NOT_FOUND"]


def test_recommendation_is_cancelled_when_quote_is_only_in_another_experience() -> None:
    body = post(fit(recommended_experience_quote="예매 오픈 때 캐시를 붙였다"))[0].json()
    assert (body["recommendedExperienceId"], body["fitComment"]) == (None, "")
    assert body["warnings"] == ["RECOMMENDED_QUOTE_NOT_FOUND"]


def test_recommendation_is_cancelled_when_it_is_the_used_experience() -> None:
    body = post(fit(recommended_experience_id="7", recommended_experience_quote="예매 오픈 때 캐시를 붙였다"))[0].json()
    assert body["recommendedExperienceId"] is None
    assert body["warnings"] == ["RECOMMENDED_IS_USED"]


def test_accusing_and_score_sentences_are_removed() -> None:
    mismatch = "등록한 경험에는 응답이 0.4초라고 적혀 있어요. 답변은 허위로 보여요."
    body = post(fit(mismatch_comment=mismatch, fit_comment="이 답변은 80점이에요. 검색 개선 경험도 잘 맞아요."))[
        0
    ].json()
    assert body["mismatchComment"] == "등록한 경험에는 응답이 0.4초라고 적혀 있어요."
    assert body["fitComment"] == "검색 개선 경험도 잘 맞아요."


def test_public_company_and_missing_experiences_are_rejected() -> None:
    assert post(fit(), companyType="PUBLIC")[0].status_code == 400
    assert post(fit(), experiences=[])[0].status_code == 400
