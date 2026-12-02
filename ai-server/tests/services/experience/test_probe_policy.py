from dataclasses import replace

import pytest

from app.enums import CompanyType, InterviewType, NextAction, PrecheckResult
from app.rubrics.loader import load_bundles
from app.services.experience.probe_policy import (
    Decision,
    ProbeConfig,
    TurnCheck,
    decide,
    probe_config,
    unit_priority,
)

BUNDLE = load_bundles()[InterviewType.EXPERIENCE, CompanyType.PRIVATE]
TARGETS = ["U1-C1", "U2-C2", "U2-C1"]
CFG = replace(
    probe_config(BUNDLE, 2, 1),
    templates={name: f"{name} 질문" for name in ("U1-C1", "U2-C1", "U2-C2", "U5-C1", "HYPOTHETICAL")},
)
NEXT_MAIN = Decision(NextAction.NEXT_MAIN)


def run(
    precheck: PrecheckResult = PrecheckResult.VALID,
    observed: tuple[str, ...] = (),
    hypothetical: bool = False,
    count: int = 0,
    retries: int = 0,
    asked: tuple[str, ...] = (),
    cfg: ProbeConfig = CFG,
) -> Decision:
    check = TurnCheck(frozenset(observed), hypothetical) if precheck is PrecheckResult.VALID else None
    return decide(precheck, check, count, retries, asked, TARGETS, cfg)


def ask(probe_id: str) -> Decision:
    return Decision(NextAction.FOLLOW_UP, probe_id)


def test_stt_noise_retries_once() -> None:
    assert run(PrecheckResult.STT_NOISE) == Decision(NextAction.RETRY_STT)
    assert run(PrecheckResult.STT_NOISE, retries=1) == NEXT_MAIN


@pytest.mark.parametrize("precheck", [PrecheckResult.EVASIVE, PrecheckResult.OFF_TOPIC, PrecheckResult.NO_EXPERIENCE])
def test_unusable_answer_moves_on(precheck: PrecheckResult) -> None:
    assert run(precheck) == NEXT_MAIN


@pytest.mark.parametrize(("count", "expected"), [(0, ask("U2-C1")), (1, ask("U2-C1")), (2, NEXT_MAIN), (3, NEXT_MAIN)])
def test_follow_up_limit(count: int, expected: Decision) -> None:
    assert run(count=count) == expected


def test_priority_follows_unit_then_rubric_order() -> None:
    assert run() == ask("U2-C1")
    assert run(asked=("U2-C1",)) == ask("U2-C2")
    assert run(asked=("U2-C1", "U2-C2")) == ask("U1-C1")
    assert run(asked=("U2-C1", "U2-C2", "U1-C1")) == NEXT_MAIN
    assert [item[:2] for item in dict.fromkeys(item[:2] for item in CFG.criterion_priority)] == [
        "U2",
        "U1",
        "U4",
        "U3",
        "U5",
    ]


def test_observed_criteria_are_not_asked_again() -> None:
    assert run(observed=("U2-C1",)) == ask("U2-C2")
    assert run(observed=tuple(TARGETS)) == NEXT_MAIN


def test_hypothetical_answer_is_asked_for_real_case_once() -> None:
    assert run(hypothetical=True) == ask("HYPOTHETICAL")
    assert run(hypothetical=True, asked=("HYPOTHETICAL",)) == ask("U2-C1")
    assert run(hypothetical=True, observed=tuple(TARGETS), asked=("HYPOTHETICAL",)) == NEXT_MAIN
    assert run(hypothetical=True, count=2) == NEXT_MAIN


def test_only_confirmed_templates_are_used() -> None:
    assert run(cfg=replace(CFG, templates={"U1-C1": "질문"})) == ask("U1-C1")
    assert run(cfg=replace(CFG, templates={"U2-C1": "질문"}), hypothetical=True) == ask("U2-C1")


def test_rubric_drafts_are_not_used() -> None:
    # 기준 소유자가 확정하기 전(Q-R3)에는 꼬리질문이 나가지 않는다.
    cfg = probe_config(BUNDLE, 2, 1)
    assert cfg.templates == {}
    assert run(cfg=cfg) == run(cfg=cfg, hypothetical=True) == NEXT_MAIN


def test_unknown_unit_goes_last() -> None:
    assert [unit_priority(unit) for unit in ("U2", "U5", "U6")] == [0, 4, 5]
