"""두 판정자의 일치도를 재는 순수 함수. 판정은 관찰 수준 문자열이다."""

import random
from collections import Counter
from collections.abc import Callable, Sequence

from app.domain.scoring import OBSERVED_ORDER
from app.enums import ObservedLevel

Pair = tuple[str, str]
_RANK = {level: rank for rank, level in enumerate(reversed(OBSERVED_ORDER))}


def exact_rate(pairs: Sequence[Pair]) -> float | None:
    """not_observed를 포함해 글자 그대로 같은 비율."""
    return sum(left == right for left, right in pairs) / len(pairs) if pairs else None


def not_observed_rate(pairs: Sequence[Pair]) -> float | None:
    """not_observed인지 아닌지가 같은 비율."""
    flag = ObservedLevel.NOT_OBSERVED
    return sum((left == flag) == (right == flag) for left, right in pairs) / len(pairs) if pairs else None


def weighted_kappa(pairs: Sequence[Pair]) -> float | None:
    """이차 가중 카파. 순서가 없는 not_observed가 든 쌍은 뺀다. 판정이 모두 같은 값이면 정의되지 않아 None이다."""
    ranks = [(_RANK[left], _RANK[right]) for left, right in pairs if left in _RANK and right in _RANK]
    if not ranks:
        return None
    total = len(ranks)
    lefts, rights = Counter(left for left, _ in ranks), Counter(right for _, right in ranks)
    observed = sum((left - right) ** 2 for left, right in ranks) / total
    expected = sum((left - right) ** 2 * lefts[left] * rights[right] for left in lefts for right in rights) / (
        total * total
    )
    return None if expected == 0 else 1 - observed / expected


def consistency(runs: Sequence[str]) -> float:
    """같은 답변을 반복 판정했을 때 가장 많이 나온 값의 비율."""
    return Counter(runs).most_common(1)[0][1] / len(runs)


def bootstrap_interval[T](
    groups: Sequence[Sequence[T]],
    measure: Callable[[Sequence[T]], float | None],
    *,
    iterations: int = 1000,
    seed: int = 0,
) -> tuple[float, float] | None:
    """답변(group)을 다시 뽑아 구한 95% 구간. 한 답변의 준거들은 서로 독립이 아니라 답변 단위로 뽑는다."""
    if not groups:
        return None
    rng = random.Random(seed)
    values = []
    for _ in range(iterations):
        sample = [item for group in rng.choices(groups, k=len(groups)) for item in group]
        if (value := measure(sample)) is not None:
            values.append(value)
    if not values:
        return None
    values.sort()
    return values[int(0.025 * (len(values) - 1))], values[round(0.975 * (len(values) - 1))]
