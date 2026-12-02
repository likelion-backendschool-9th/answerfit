import pytest

from scripts.agreement import bootstrap_interval, consistency, exact_rate, not_observed_rate, weighted_kappa


def test_perfect_agreement() -> None:
    pairs = [("full", "full"), ("none", "none"), ("partial", "partial")]
    assert (weighted_kappa(pairs), exact_rate(pairs), not_observed_rate(pairs)) == (1, 1, 1)


def test_weighted_kappa_known_value() -> None:
    # 관측 불일치는 1/4, 기대 불일치는 모든 조합의 차이 제곱 평균 48/16이다.
    pairs = [("none", "none"), ("partial", "partial"), ("mostly", "full"), ("full", "full")]
    assert weighted_kappa(pairs) == pytest.approx(1 - 0.25 / 3)


def test_larger_gap_lowers_kappa_more() -> None:
    base = [("full", "full"), ("none", "none"), ("partial", "partial")]
    near, far = weighted_kappa([*base, ("full", "mostly")]), weighted_kappa([*base, ("full", "none")])
    assert near is not None and far is not None and near > far


def test_opposite_judgments_are_negative() -> None:
    value = weighted_kappa([("full", "none"), ("none", "full")])
    assert value == -1


def test_not_observed_is_left_out_of_kappa() -> None:
    pairs = [("full", "full"), ("none", "none"), ("not_observed", "full"), ("not_observed", "not_observed")]
    assert weighted_kappa(pairs) == 1
    assert exact_rate(pairs) == 0.75
    assert not_observed_rate(pairs) == 0.75


@pytest.mark.parametrize("pairs", [[], [("full", "full"), ("full", "full")], [("not_observed", "full")]])
def test_undefined_kappa_is_none(pairs: list[tuple[str, str]]) -> None:
    assert weighted_kappa(pairs) is None


def test_empty_rates_are_none() -> None:
    assert (exact_rate([]), not_observed_rate([])) == (None, None)


def test_consistency() -> None:
    assert consistency(["full"] * 5) == 1
    assert consistency(["full", "full", "full", "mostly", "none"]) == 0.6


def test_bootstrap_interval_is_reproducible_and_contains_estimate() -> None:
    groups = [[("full", "full")], [("none", "none")], [("partial", "mostly")], [("mostly", "mostly")]] * 5
    first = bootstrap_interval(groups, exact_rate)
    assert first == bootstrap_interval(groups, exact_rate)
    assert first is not None and 0 <= first[0] <= 0.75 <= first[1] <= 1


def test_bootstrap_interval_without_values() -> None:
    assert bootstrap_interval([], exact_rate) is None
    assert bootstrap_interval([[("full", "full")]], weighted_kappa) is None
