"""API 예시의 요청과 가짜 외부 응답. 앞 예시의 응답을 다음 요청에 넣어 면접 한 회차처럼 이어 간다."""

from collections.abc import Mapping
from dataclasses import dataclass
from typing import Any

from app.prompts.blocks import DELIVERY_KEYS
from app.prompts.personality import STAR_ELEMENTS
from app.prompts.pt import DELIVERY_KEYS as PT_DELIVERY_KEYS

REQUEST_ID = "0b0f7f0e-6a3c-4f5e-9d0e-0c8a0f5b1a11"
Responses = Mapping[str, Any]

JD_TEXT = "일 1천만 건 이상의 트래픽을 처리하는 백엔드를 만듭니다. 우리는 고객에서 출발합니다."
LETTER_TEXT = (
    "주문 조회 API 응답 시간을 3초에서 0.4초로 줄였습니다. "
    "배포를 자동화해 배포 시간을 30분에서 5분으로 줄였습니다. "
    "코드 리뷰 규칙을 제안해 팀에 정착시켰습니다."
)
EXP_ANSWER = (
    "p95가 3초까지 늘어서 슬로우 쿼리 로그를 확인했습니다. N+1이 원인이어서 fetch join으로 바꿨고 0.4초로 줄었습니다."
)
EXP_FOLLOW_UP_ANSWER = "쿼리 수를 검증하는 테스트를 추가했습니다."
EXP_EXPERIENCE = {
    "experienceId": 7,
    "title": "주문 API 성능 개선",
    "activityType": "PROJECT",
    "organizationName": "캡스톤 팀",
    "myPosition": "백엔드",
    "details": [{"keyword": ["JPA"], "content": "조회 성능 개선", "performance": "3초에서 0.4초"}],
}
CS_ANSWER = "인덱스는 B+Tree로 정렬되어 조회가 빠르고 대신 쓰기 비용이 늘어납니다."
CS_FOLLOW_UP_ANSWER = "값의 종류가 적으면 카디널리티가 낮아서 범위를 많이 못 좁힙니다."
CS_KEYWORDS = ["B+Tree", "정렬", "O(log N)", "쓰기 비용", "카디널리티"]
CS_QUESTION = "인덱스가 조회를 빠르게 하는 원리와 단점을 설명해 주세요."
CS_MODEL_ANSWER = "B+Tree로 정렬해 O(log N)에 찾습니다. 쓰기 비용이 늘고 카디널리티가 낮으면 효과가 작습니다."


@dataclass(frozen=True)
class Case:
    """name은 예시 파일 경로, llm은 LLM이 차례로 돌려줄 JSON이다.

    audio가 있으면 본문으로 녹음 파일을 보내고 request는 주소의 쿼리가 된다.
    """

    name: str
    path: str
    request: dict[str, Any]
    llm: tuple[dict[str, Any], ...] = ()
    status: int = 200
    audio: bytes | None = None


def private(**fields: Any) -> dict[str, Any]:
    return {"requestId": REQUEST_ID, "companyType": "PRIVATE", **fields}


def document_analysis(_: Responses) -> Case:
    return Case(
        "document-analysis/ok",
        "document-analysis",
        {"requestId": REQUEST_ID, "source": "TEXT", "docType": "COVER_LETTER", "text": LETTER_TEXT},
    )


def competency_extraction(_: Responses) -> Case:
    def item(name: str, quote: str) -> dict[str, str]:
        return {"name": name, "description": "공고에 적힌 내용", "source_document_id": "12", "source_quote": quote}

    return Case(
        "competency-extractions/ok",
        "competency-extractions",
        private(
            documents=[{"documentId": 12, "docType": "JOB_DESCRIPTION", "text": JD_TEXT}],
            maxJobSkills=8,
            maxCoreValues=5,
        ),
        (
            {
                "reasoning": "",
                "job_skills": [
                    item("대용량 트래픽 처리", "일 1천만 건 이상의 트래픽을 처리하는 백엔드를 만듭니다"),
                    item("Kubernetes 운영", "Kubernetes 운영 경험"),
                ],
                "core_values": [item("고객 집착", "우리는 고객에서 출발합니다")],
            },
        ),
    )


def transcription(_: Responses) -> Case:
    return Case(
        "transcriptions/ok",
        "transcriptions",
        {
            "requestId": REQUEST_ID,
            "audioUrl": "https://bucket.s3.ap-northeast-2.amazonaws.com/answer.webm?X-Amz-Signature=example",
            "contentType": "video/webm;codecs=vp8,opus",
            "locale": "ko-KR",
            "phraseHints": ["B+Tree", "카디널리티"],
        },
    )


def uploaded_transcription(_: Responses) -> Case:
    """Spring이 저장한 녹화를 본문으로 보낸다. 형식은 Content-Type 헤더로 알린다."""
    return Case(
        "transcriptions/upload", "transcriptions/upload", {"requestId": REQUEST_ID, "locale": "ko-KR"}, audio=b"AUDIO"
    )


def speech_synthesis(_: Responses) -> Case:
    return Case(
        "speech-syntheses/ok",
        "speech-syntheses",
        {"requestId": REQUEST_ID, "text": CS_QUESTION, "voice": "ko-KR-SunHiNeural"},
    )


def embeddings(_: Responses) -> Case:
    return Case(
        "embeddings/ok",
        "embeddings",
        {"requestId": REQUEST_ID, "texts": [CS_MODEL_ANSWER], "purpose": "MODEL_ANSWER"},
    )


def error_logs(_: Responses) -> Case:
    return Case("error-logs/ok", "error-logs", {"requestId": REQUEST_ID, "bootId": "", "after": 0})


def llm_status(_: Responses) -> Case:
    return Case("llm-status/ok", "llm-status", {"requestId": REQUEST_ID, "activeProvider": "openai"})


def question_answer(_: Responses) -> Case:
    request = {
        "generationId": "5f0c7b52-8a1e-4a52-9a0c-2f5f7c3a1b11",
        "questionId": 17,
        "inputRevision": 3,
        "major": "CS",
        "categoryId": 5,
        "content": CS_QUESTION,
        "hint": None,
    }
    llm = {"answer": f"{CS_MODEL_ANSWER}\n\n- 쓰기가 많은 테이블에서는 신중히 추가합니다.", "keywords": CS_KEYWORDS}
    return Case("question-answers/ok", "question-answers", request, (llm,))


def question_set(responses: Responses) -> Case:
    skill = responses["competency-extractions/ok"]["jobSkills"][0]

    def candidate(text: str, unit: str, quote: str, ref: str, **change: Any) -> dict[str, Any]:
        return {
            "text": text,
            "target_unit_ids": [unit],
            "target_criteria_ids": [f"{unit}-C1", f"{unit}-C2"],
            "competency_id": "NONE",
            "source_document_id": "11",
            "source_quote": quote,
            "experience_ref": ref,
            "claim_type": "TECHNICAL",
            "tech_keywords": [],
            "intent": "문제를 관찰 가능한 현상으로 정의하고 원인을 검증했는지 확인",
            "hint": "문제를 알아챈 지표, 원인을 확인한 방법, 효과를 순서대로 말해 보세요.",
            **change,
        }

    return Case(
        "experience-question-sets/ok",
        "experience/question-sets",
        private(
            questionCount=3,
            documents=[
                {"documentId": 11, "docType": "COVER_LETTER", "text": LETTER_TEXT},
                {"documentId": 12, "docType": "JOB_DESCRIPTION", "text": JD_TEXT},
            ],
            competencies=[
                {
                    "competencyId": 31,
                    "name": skill["name"],
                    "description": skill["description"],
                    "evidence": skill["sourceQuote"],
                }
            ],
            experiences=[EXP_EXPERIENCE],
        ),
        (
            {
                "reasoning": "",
                "candidates": [
                    candidate(
                        "주문 조회가 느려진 원인을 어떻게 찾으셨나요?",
                        "U2",
                        "주문 조회 API 응답 시간을 3초에서 0.4초로 줄였습니다",
                        "주문 API",
                        target_criteria_ids=["U2-C1", "U2-C2", "U2-C3", "U2-C4"],
                        competency_id="31",
                        tech_keywords=["JPA"],
                    ),
                    candidate(
                        "배포 자동화 도구를 고를 때 무엇을 비교하셨나요?",
                        "U1",
                        "배포를 자동화해 배포 시간을 30분에서 5분으로 줄였습니다",
                        "배포 자동화",
                    ),
                    candidate(
                        "코드 리뷰 규칙을 제안했던 상황을 말씀해 주세요.",
                        "U4",
                        "코드 리뷰 규칙을 제안해 팀에 정착시켰습니다",
                        "코드 리뷰",
                        claim_type="COLLABORATION",
                    ),
                ],
            },
        ),
    )


def _rubric_meta(responses: Responses) -> dict[str, Any]:
    question = responses["experience-question-sets/ok"]["questions"][0]
    return {"targetUnitIds": question["targetUnitIds"], "targetCriteriaIds": question["targetCriteriaIds"]}


def _exp_main_turn(responses: Responses, answer: str = EXP_ANSWER) -> dict[str, Any]:
    text = responses["experience-question-sets/ok"]["questions"][0]["text"]
    return {"questionId": 101, "kind": "MAIN", "text": text, "answerText": answer}


def _exp_turn(
    name: str, responses: Responses, turn: dict[str, Any], llm: tuple[dict[str, Any], ...], **change: Any
) -> Case:
    request = private(
        mainQuestion={"questionId": 101, "rubricMeta": _rubric_meta(responses)},
        currentTurn=turn,
        previousTurns=[],
        followUpCount=0,
        sttRetryCount=0,
        askedProbeIds=[],
    )
    return Case(f"experience-turn-checks/{name}", "experience/turn-checks", {**request, **change}, llm)


def _exp_check(responses: Responses, observed: Mapping[str, str]) -> dict[str, Any]:
    return {
        "off_topic_reasoning": "",
        "off_topic": False,
        "no_experience": False,
        "hypothetical_only": False,
        "criteria": {
            item: {"evidence": observed.get(item, ""), "observed": item in observed}
            for item in _rubric_meta(responses)["targetCriteriaIds"]
        },
    }


EXP_OBSERVED = {
    "U2-C1": "p95가 3초까지 늘어서",
    "U2-C2": "슬로우 쿼리 로그를 확인했습니다",
    "U2-C3": "0.4초로 줄었습니다",
}


def exp_turn_follow_up(responses: Responses) -> Case:
    llm = _exp_check(responses, EXP_OBSERVED)
    return _exp_turn("follow-up", responses, _exp_main_turn(responses), (llm,))


def _exp_follow_up_turn(responses: Responses) -> dict[str, Any]:
    text = responses["experience-turn-checks/follow-up"]["followUp"]["text"]
    return {"questionId": 104, "kind": "FOLLOW_UP", "text": text, "answerText": EXP_FOLLOW_UP_ANSWER}


def exp_turn_next_main(responses: Responses) -> Case:
    probe_id = responses["experience-turn-checks/follow-up"]["followUp"]["probeId"]
    llm = _exp_check(responses, {**EXP_OBSERVED, probe_id: "쿼리 수를 검증하는 테스트를 추가했습니다"})
    return _exp_turn(
        "next-main",
        responses,
        _exp_follow_up_turn(responses),
        (llm,),
        previousTurns=[_exp_main_turn(responses)],
        followUpCount=1,
        askedProbeIds=[probe_id],
    )


def exp_turn_evasive(responses: Responses) -> Case:
    return _exp_turn("evasive", responses, _exp_main_turn(responses, "잘 모르겠습니다"), ())


def exp_turn_retry_stt(responses: Responses) -> Case:
    return _exp_turn("retry-stt", responses, _exp_main_turn(responses, "시청해주셔서 감사합니다"), ())


def _exp_thread(name: str, responses: Responses, turns: list[dict[str, Any]], llm: tuple[dict[str, Any], ...]) -> Case:
    question = responses["experience-question-sets/ok"]["questions"][0]
    thread = {
        "mainQuestionId": 101,
        "intent": question["intent"],
        "rubricMeta": _rubric_meta(responses),
        "turns": turns,
    }
    return Case(
        f"experience-thread-evaluations/{name}",
        "experience/thread-evaluations",
        private(hasJobDescription=True, thread=thread),
        llm,
    )


def _delivery() -> dict[str, dict[str, str]]:
    return {key: {"evidence": "", "reasoning": "순서대로 설명함", "level": "중"} for key in DELIVERY_KEYS.values()}


def exp_thread(responses: Responses) -> Case:
    check = responses["experience-turn-checks/follow-up"]
    turns = [
        {**_exp_main_turn(responses), "precheck": check["precheck"], "probeId": None},
        {
            **_exp_follow_up_turn(responses),
            "precheck": responses["experience-turn-checks/next-main"]["precheck"],
            "probeId": check["followUp"]["probeId"],
        },
    ]

    def judged(observed: str, evidence: str) -> dict[str, str]:
        return {"evidence": evidence, "reasoning": "답변에 드러남", "basis": "ACTUAL", "observed": observed}

    llm = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": {
            "U2-C1": judged("full", "p95가 3초까지 늘어서"),
            "U2-C2": judged("full", "로그를 모두 분석했습니다"),
            "U2-C3": judged("mostly", "0.4초로 줄었습니다"),
            "U2-C4": judged("mostly", "쿼리 수를 검증하는 테스트를 추가했습니다"),
            "U2-C5": judged("not_observed", ""),
        },
        "delivery": _delivery(),
        "blind_violations": [],
        "feedback": {
            "summary": "원인을 지표와 로그로 확인한 과정이 드러났습니다.",
            "strengths": ["문제를 응답 시간으로 정의했습니다."],
            "improvements": ["원인을 좁힌 순서를 더 자세히 말해 보세요."],
            "question_intent": "원인을 검증하는 과정을 확인하는 질문입니다.",
            "better_answer_direction": "현상, 가설, 검증, 효과 순서로 말해 보세요.",
            "study_keywords": ["실행 계획"],
            "not_verified": ["사전 대비는 이번 대화에서 확인하지 못했습니다."],
        },
    }
    return _exp_thread("ok", responses, turns, (llm,))


def exp_thread_evasive(responses: Responses) -> Case:
    precheck = responses["experience-turn-checks/evasive"]["precheck"]
    turn = {**_exp_main_turn(responses, "잘 모르겠습니다"), "precheck": precheck, "probeId": None}
    return _exp_thread("evasive", responses, [turn], ())


def exp_thread_not_assessable(responses: Responses) -> Case:
    precheck = responses["experience-turn-checks/retry-stt"]["precheck"]
    turn = {**_exp_main_turn(responses, "시청해주셔서 감사합니다"), "precheck": precheck, "probeId": None}
    return _exp_thread("not-assessable", responses, [turn], ())


def exp_fit(responses: Responses) -> Case:
    """경험 적합도. 등록 경험 7은 답변에서 확인하고, 8을 더 맞는 경험으로 추천한다."""
    thread = exp_thread(responses).request["thread"]
    registered = [
        EXP_EXPERIENCE,
        {
            "experienceId": 8,
            "title": "사내 장애 대응 스터디",
            "activityType": "STUDY",
            "organizationName": None,
            "myPosition": "발표",
            "details": [
                {"keyword": ["APM"], "content": "APM 지표로 병목 구간을 찾는 절차를 정리했다", "performance": None}
            ],
        },
    ]
    llm = {
        "used_experience_reasoning": "주문 조회 성능을 개선한 이야기다",
        "used_experience_id": "7",
        "used_answer_quote": "슬로우 쿼리 로그를 확인했습니다",
        "fit_level": "GOOD",
        "recommended_experience_id": "8",
        "recommended_experience_quote": "APM 지표로 병목 구간을 찾는 절차를 정리했다",
        "fit_comment": "이 질문에는 주문 API 경험이 잘 맞아요. "
        "병목을 찾는 절차를 더 보여 주고 싶다면 장애 대응 스터디 경험도 쓸 수 있어요. 다만 직접 고친 결과는 약해져요.",
        "mismatch_comment": "",
    }
    return Case(
        "experience-fits/ok", "experience/experience-fits", private(thread=thread, experiences=registered), (llm,)
    )


CS_MAIN_TURN = {"questionId": 201, "kind": "MAIN", "text": CS_QUESTION, "answerText": CS_ANSWER}


def _cs_turn(
    name: str, responses: Responses, turn: dict[str, Any], llm: tuple[dict[str, Any], ...], **change: Any
) -> Case:
    stored = responses["embeddings/ok"]
    request = private(
        mainQuestion={
            "questionId": 201,
            "text": CS_QUESTION,
            "category": "데이터베이스",
            "modelAnswer": CS_MODEL_ANSWER,
            "keywords": CS_KEYWORDS,
            "modelAnswerEmbedding": {"model": stored["model"], "vector": stored["vectors"][0]},
        },
        currentTurn=turn,
        previousTurns=[],
        followUpCount=0,
        supplementUsed=False,
        sttRetryCount=0,
    )
    return Case(f"cs-turn-evaluations/{name}", "cs/turn-evaluations", {**request, **change}, llm)


def _cs_judged(observed: str, evidence: str = "") -> dict[str, str]:
    return {"evidence": evidence, "reasoning": "답변과 모범답안을 비교함", "observed": observed}


def cs_turn_supplement(responses: Responses) -> Case:
    matched = {"B+Tree": "B+Tree로", "정렬": "정렬되어", "쓰기 비용": "쓰기 비용이"}
    quote = "B+Tree로 정렬되어 조회가 빠르고"
    llm = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "keyword_check": {
            f"K{index}": {"evidence": matched.get(keyword, ""), "matched": keyword in matched}
            for index, keyword in enumerate(CS_KEYWORDS, 1)
        },
        "criteria": {
            "U1-C1": _cs_judged("mostly", quote),
            "U3-C1": _cs_judged("mostly", quote),
            "U3-C2": _cs_judged("partial", quote),
            "U4-C1": _cs_judged("not_observed"),
        },
        "misconceptions": [],
        "delivery": _delivery(),
        "follow_up_drafts": {
            "deepen": "실무에서 인덱스를 추가할지 어떻게 판단하시나요?",
            "supplement": "값의 종류가 적은 컬럼에서는 효과가 어떻게 달라지나요?",
        },
    }
    return _cs_turn("supplement", responses, CS_MAIN_TURN, (llm,))


def _cs_follow_up_turn(responses: Responses) -> dict[str, Any]:
    text = responses["cs-turn-evaluations/supplement"]["followUp"]["text"]
    return {"questionId": 205, "kind": "FOLLOW_UP", "text": text, "answerText": CS_FOLLOW_UP_ANSWER}


def cs_turn_follow_up_answer(responses: Responses) -> Case:
    quote = "카디널리티가 낮아서 범위를 많이 못 좁힙니다"
    llm = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": {
            "U1-C1": _cs_judged("partial", quote),
            "U3-C1": _cs_judged("not_observed"),
            "U3-C2": _cs_judged("mostly", quote),
            "U4-C1": _cs_judged("not_observed"),
        },
        "misconceptions": [],
        "follow_up_drafts": {"deepen": "실무에서는 어떻게 판단하시나요?", "supplement": "탐색 비용은 어떤가요?"},
    }
    return _cs_turn(
        "follow-up-answer",
        responses,
        _cs_follow_up_turn(responses),
        (llm,),
        previousTurns=[CS_MAIN_TURN],
        followUpCount=1,
        supplementUsed=True,
    )


def cs_turn_evasive(responses: Responses) -> Case:
    return _cs_turn("evasive", responses, {**CS_MAIN_TURN, "answerText": "잘 모르겠습니다"}, ())


def _cs_thread(name: str, turns: list[dict[str, Any]], llm: tuple[dict[str, Any], ...]) -> Case:
    thread = {
        "mainQuestionId": 201,
        "text": CS_QUESTION,
        "category": "데이터베이스",
        "modelAnswer": CS_MODEL_ANSWER,
        "keywords": CS_KEYWORDS,
        "turns": turns,
    }
    return Case(f"cs-thread-feedbacks/{name}", "cs/thread-feedbacks", private(thread=thread), llm)


def cs_thread(responses: Responses) -> Case:
    main, follow_up = (responses[f"cs-turn-evaluations/{name}"] for name in ("supplement", "follow-up-answer"))
    turns = [
        {
            **CS_MAIN_TURN,
            "followUpType": None,
            "precheck": main["precheck"],
            "judgment": main["judgment"],
            "similarity": main["similarity"]["value"],
        },
        {
            **_cs_follow_up_turn(responses),
            "followUpType": main["followUp"]["type"],
            "precheck": follow_up["precheck"],
            "judgment": follow_up["judgment"],
            "similarity": None,
        },
    ]
    llm = {
        "summary": "자료구조와 장단점을 함께 설명했습니다.",
        "strengths": ["정렬 구조와 조회 속도를 연결했습니다."],
        "improvements": ["탐색 비용이 왜 작은지 설명해 보세요."],
        "interviewer_tip": "면접관 가이드: 원리와 대가를 함께 이해하는지 확인합니다.",
        "better_answer_direction": "정의, 원리, 대가 순서로 말해 보세요.",
        "study_keywords": ["O(log N)", "카디널리티"],
    }
    return _cs_thread("ok", turns, (llm,))


def cs_thread_evasive(responses: Responses) -> Case:
    turn = {
        **CS_MAIN_TURN,
        "answerText": "잘 모르겠습니다",
        "followUpType": None,
        "precheck": responses["cs-turn-evaluations/evasive"]["precheck"],
        "judgment": None,
        "similarity": None,
    }
    return _cs_thread("evasive", [turn], ())


PERSONALITY_VALUES = [{"coreValueId": 41, "name": "고객 집착"}]


def personality_question_set(_: Responses) -> Case:
    bank = [
        {"bankQuestionId": 301 + index, "unitId": unit, "text": text, "hint": "상황, 행동, 결과 순서로 말해 보세요."}
        for index, (unit, text) in enumerate(
            [
                ("U1", "팀원과 의견이 달랐던 경험을 말씀해 주세요."),
                ("U2", "스스로 문제를 찾아 해결한 경험을 말씀해 주세요."),
                ("U3", "새로운 기술을 익혀 적용한 경험을 말씀해 주세요."),
            ]
        )
    ]
    request = private(questionCount=3, bankCandidates=bank, coreValues=PERSONALITY_VALUES, excludedBankQuestionIds=[])
    return Case("personality-question-sets/ok", "personality/question-sets", request)


def _personality_meta(responses: Responses) -> dict[str, Any]:
    question = responses["personality-question-sets/ok"]["questions"][0]
    return {"targetUnitIds": question["targetUnitIds"], "targetCriteriaIds": question["targetCriteriaIds"]}


def _personality_main_turn(responses: Responses, answer: str) -> dict[str, Any]:
    text = responses["personality-question-sets/ok"]["questions"][0]["text"]
    return {"questionId": 401, "kind": "MAIN", "text": text, "answerText": answer}


def _personality_turn(
    name: str, responses: Responses, turn: dict[str, Any], llm: tuple[dict[str, Any], ...], **change: Any
) -> Case:
    request = private(
        mainQuestion={"questionId": 401, "rubricMeta": _personality_meta(responses)},
        currentTurn=turn,
        previousTurns=[],
        followUpCount=0,
        sttRetryCount=0,
        askedProbeIds=[],
        situationalMode=False,
    )
    return Case(f"personality-turn-checks/{name}", "personality/turn-checks", {**request, **change}, llm)


def _star(present: Mapping[str, str]) -> dict[str, Any]:
    return {
        "off_topic_reasoning": "",
        "off_topic": False,
        "no_experience": False,
        "star": {item: {"evidence": present.get(item, ""), "present": item in present} for item in STAR_ELEMENTS},
    }


PERSONALITY_ANSWER = "배포 방식으로 의견이 갈렸을 때 제가 지표를 모아 비교표를 만들었습니다."
NO_EXPERIENCE_ANSWER = "그런 경험이 없습니다"
SITUATIONAL_ANSWER = "상대가 걱정하는 점을 먼저 듣고 기준을 정해 비교하겠습니다."


def personality_turn_star(responses: Responses) -> Case:
    llm = _star({"S_T": "배포 방식으로 의견이 갈렸을 때", "A": "제가 지표를 모아 비교표를 만들었습니다"})
    return _personality_turn("star", responses, _personality_main_turn(responses, PERSONALITY_ANSWER), (llm,))


def personality_turn_situational(responses: Responses) -> Case:
    return _personality_turn("situational", responses, _personality_main_turn(responses, NO_EXPERIENCE_ANSWER), ())


def _situational_turn(responses: Responses) -> dict[str, Any]:
    text = responses["personality-turn-checks/situational"]["followUp"]["text"]
    return {"questionId": 402, "kind": "FOLLOW_UP", "text": text, "answerText": SITUATIONAL_ANSWER}


def personality_turn_situational_answer(responses: Responses) -> Case:
    return _personality_turn(
        "situational-answer",
        responses,
        _situational_turn(responses),
        (_star({}),),
        previousTurns=[_personality_main_turn(responses, NO_EXPERIENCE_ANSWER)],
        followUpCount=1,
        askedProbeIds=["SITUATIONAL"],
        situationalMode=True,
    )


def personality_thread(responses: Responses) -> Case:
    probe = responses["personality-turn-checks/situational"]
    turns = [
        {
            **_personality_main_turn(responses, NO_EXPERIENCE_ANSWER),
            "precheck": probe["precheck"],
            "probeId": None,
        },
        {
            **_situational_turn(responses),
            "precheck": responses["personality-turn-checks/situational-answer"]["precheck"],
            "probeId": probe["followUp"]["probeId"],
        },
    ]
    meta = _personality_meta(responses)

    def judged(observed: str, evidence: str) -> dict[str, str]:
        return {"evidence": evidence, "reasoning": "가정해서 답함", "basis": "HYPOTHETICAL", "observed": observed}

    criteria = {item: judged("not_observed", "") for item in meta["targetCriteriaIds"]}
    criteria["U1-C2"] = judged("full", "상대가 걱정하는 점을 먼저 듣고")
    llm = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": criteria,
        "delivery": _delivery(),
        "blind_violations": [],
        "feedback": {
            "summary": "상대의 이유를 먼저 확인하겠다고 답했습니다.",
            "strengths": ["상대 입장을 고려했습니다."],
            "improvements": ["실제 경험을 떠올려 말해 보세요."],
            "question_intent": "의견 차이를 조정하는 행동을 확인하는 질문입니다.",
            "better_answer_direction": "작은 경험이라도 상황과 행동, 결과를 말해 보세요.",
            "study_keywords": [],
            "not_verified": [],
        },
    }
    thread = {
        "mainQuestionId": 401,
        "intent": responses["personality-question-sets/ok"]["questions"][0]["intent"],
        "rubricMeta": meta,
        "turns": turns,
    }
    values = [value["name"] for value in PERSONALITY_VALUES]
    return Case(
        "personality-thread-evaluations/situational",
        "personality/thread-evaluations",
        private(coreValues=values, thread=thread),
        (llm,),
    )


PT_ARTICLE = {
    "title": "클라우드 비용 급증에 기업들 최적화 나서",
    "summary": "트래픽 증가로 클라우드 비용이 늘자 기업들이 캐시와 예약 인스턴스로 비용을 줄이고 있다.",
    "press": "IT뉴스",
}
PT_PRESENTATION = "조회가 많은 상품 API에 캐시를 먼저 도입해 비용을 줄이겠습니다. 적중률과 월 비용을 지표로 보겠습니다."
PT_MEMO = "캐시 vs 예약 인스턴스 비교"
PT_QNA_ANSWER = "조회가 쓰기보다 열 배 많아서 캐시 효과가 크다고 봤습니다."


def pt_question_set(_: Responses) -> Case:
    request = {
        "requestId": REQUEST_ID,
        "article": PT_ARTICLE,
        "presentation": PT_PRESENTATION,
        "memo": PT_MEMO,
        "questionCount": 2,
    }
    llm = {
        "questions": [
            {
                "target_unit_id": "U2",
                "intent": "접근 비교 근거 확인",
                "text": "예약 인스턴스 대신 캐시를 고른 이유는 무엇인가요?",
            },
            {"target_unit_id": "U3", "intent": "실패 대응 확인", "text": "캐시 도입이 실패하면 어떻게 되돌리시겠어요?"},
        ]
    }
    return Case("pt-question-sets/ok", "pt/question-sets", request, (llm,))


def pt_thread(responses: Responses) -> Case:
    generated = responses["pt-question-sets/ok"]
    meta = generated["presentationMeta"]
    turns = [
        {
            "questionId": 501,
            "kind": "MAIN",
            "text": "고른 기사를 분석하고 적용 방안을 발표해 주세요.",
            "answerText": PT_PRESENTATION,
            "precheck": "VALID",
        },
        {
            "questionId": 502,
            "kind": "FOLLOW_UP",
            "text": generated["questions"][0]["text"],
            "answerText": PT_QNA_ANSWER,
            "precheck": "VALID",
        },
    ]

    def judged(observed: str, evidence: str) -> dict[str, str]:
        return {"evidence": evidence, "reasoning": "발표에서 드러남", "basis": "ACTUAL", "observed": observed}

    criteria = {item: judged("not_observed", "") for item in meta["targetCriteriaIds"]}
    criteria["U2-C1"] = judged("mostly", "조회가 많은 상품 API에 캐시를 먼저 도입해")
    criteria["U2-C2"] = judged("partial", "캐시 vs 예약 인스턴스 비교")
    criteria["U4-C1"] = judged("full", "조회가 쓰기보다 열 배 많아서")
    llm = {
        "off_topic_reasoning": "",
        "off_topic": False,
        "criteria": criteria,
        "delivery": {
            key: {"evidence": "", "reasoning": "순서대로 설명함", "level": "중"} for key in PT_DELIVERY_KEYS.values()
        },
        "blind_violations": [],
        "feedback": {
            "summary": "적용 대상과 지표를 구체적으로 정했습니다.",
            "strengths": ["질문의 요지에 바로 답했습니다."],
            "improvements": ["메모에 쓴 대안 비교를 발표에서도 말해 보세요."],
            "question_intent": "기사를 서비스 개선 제안으로 바꾸는 능력을 확인합니다.",
            "better_answer_direction": "대안 두 가지를 비교한 뒤 고른 이유를 말해 보세요.",
            "study_keywords": ["캐시 무효화"],
            "not_verified": [],
        },
    }
    thread = {"mainQuestionId": 501, "intent": "PT_PRESENTATION", "rubricMeta": meta, "turns": turns}
    return Case(
        "pt-thread-evaluations/ok",
        "pt/thread-evaluations",
        private(article=PT_ARTICLE, memo=PT_MEMO, thread=thread),
        (llm,),
    )


def pt_tasks(_: Responses) -> Case:
    return Case("pt-tasks/ok", "pt/tasks", {"requestId": REQUEST_ID})


def _section(name: str, interview_type: str, version: str, threads: list[tuple[int, dict[str, Any]]]) -> Case:
    request = private(
        interviewType=interview_type,
        rubricVersion=version,
        threads=[
            {
                "mainQuestionId": question_id,
                "status": body["status"],
                "zeroReason": body["scores"]["zeroReason"],
                "units": [{"unitId": unit["unitId"], "points": unit["points"]} for unit in body["scores"]["units"]],
                "basicScore": body["scores"]["basicScore"],
                "totalScore": body["scores"]["totalScore"],
            }
            for question_id, body in threads
        ],
    )
    return Case(f"section-scores/{name}", "section-scores", request)


def section_experience(responses: Responses) -> Case:
    threads = [
        (101 + index, responses[f"experience-thread-evaluations/{name}"])
        for index, name in enumerate(("ok", "evasive", "not-assessable"))
    ]
    return _section("experience", "EXPERIENCE", threads[0][1]["rubricVersion"], threads)


def section_cs(responses: Responses) -> Case:
    threads = [(201 + index, responses[f"cs-thread-feedbacks/{name}"]) for index, name in enumerate(("ok", "evasive"))]
    return _section("cs", "CS", threads[0][1]["rubricVersion"], threads)


def error_track(responses: Responses) -> Case:
    request = {**section_cs(responses).request, "companyType": "PUBLIC", "interviewType": "PT"}
    return Case("errors/track-not-supported", "section-scores", request, status=422)


def error_invalid(responses: Responses) -> Case:
    request = {**question_set(responses).request, "questionCount": 9}
    return Case("errors/invalid-input", "experience/question-sets", request, status=400)


def error_document(responses: Responses) -> Case:
    request = competency_extraction(responses).request
    blank = [{**document, "text": ""} for document in request["documents"]]
    return Case(
        "errors/document-text-unavailable", "competency-extractions", {**request, "documents": blank}, status=422
    )


# 앞 예시의 응답을 받아 Case를 만든다. 순서대로 실행한다.
CASES = (
    document_analysis,
    competency_extraction,
    transcription,
    uploaded_transcription,
    speech_synthesis,
    embeddings,
    error_logs,
    llm_status,
    question_answer,
    question_set,
    exp_turn_follow_up,
    exp_turn_next_main,
    exp_turn_evasive,
    exp_turn_retry_stt,
    exp_thread,
    exp_thread_evasive,
    exp_thread_not_assessable,
    exp_fit,
    cs_turn_supplement,
    cs_turn_follow_up_answer,
    cs_turn_evasive,
    cs_thread,
    cs_thread_evasive,
    personality_question_set,
    personality_turn_star,
    personality_turn_situational,
    personality_turn_situational_answer,
    personality_thread,
    pt_question_set,
    pt_thread,
    pt_tasks,
    section_experience,
    section_cs,
    error_track,
    error_invalid,
    error_document,
)
