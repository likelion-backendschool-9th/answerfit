from typing import Any

import pytest

from app.domain.schema_builder import StrictSchema, assert_strict, conforms
from tests.fakes import SCHEMA


def obj(properties: dict[str, Any]) -> dict[str, Any]:
    return {"type": "object", "additionalProperties": False, "required": list(properties), "properties": properties}


def wrap(properties: dict[str, Any]) -> StrictSchema:
    return {"name": "sample", "strict": True, "schema": obj(properties)}


def nested(depth: int) -> dict[str, Any]:
    node: dict[str, Any] = {"type": "string"}
    for _ in range(depth):
        node = obj({"child": node})
    return node


def test_accepts_common_subset() -> None:
    assert_strict(SCHEMA)
    level = {"type": "string", "enum": ["full", "none"]}
    assert_strict(wrap({"items": {"type": "array", "items": obj({"level": level})}}))


def test_property_named_like_a_keyword_is_allowed() -> None:
    assert_strict(wrap({"pattern": {"type": "string"}}))


@pytest.mark.parametrize(
    "node",
    [
        {"type": "string", "minLength": 1},
        {"type": "string", "pattern": "a"},
        {"type": "string", "format": "date"},
        {"anyOf": [{"type": "string"}]},
        {"$ref": "#/x"},
        {"type": ["string", "null"]},
        {"type": "integer"},
        {"type": "array"},
        {"type": "array", "items": {"type": "string", "minLength": 1}},
        {"type": "object", "additionalProperties": False, "required": [], "properties": {"a": {"type": "string"}}},
        {"type": "object", "required": [], "properties": {}},
    ],
)
def test_rejects_unsupported_nodes(node: dict[str, Any]) -> None:
    with pytest.raises(ValueError):
        assert_strict(wrap({"value": node}))


def test_object_depth_boundary() -> None:
    assert_strict({"name": "sample", "strict": True, "schema": nested(5)})
    with pytest.raises(ValueError, match="깊이"):
        assert_strict({"name": "sample", "strict": True, "schema": nested(6)})


NODE = obj(
    {
        "flag": {"type": "boolean"},
        "level": {"type": "string", "enum": ["full", "none"]},
        "items": {"type": "array", "items": obj({"text": {"type": "string"}})},
    }
)
GOOD = {"flag": True, "level": "full", "items": [{"text": "a"}]}


def test_conforms() -> None:
    assert conforms(GOOD, NODE)
    assert conforms({**GOOD, "items": []}, NODE)


@pytest.mark.parametrize(
    "value",
    [
        [],
        {},
        {"flag": True, "level": "full"},
        {**GOOD, "extra": 1},
        {**GOOD, "flag": 1},
        {**GOOD, "flag": "true"},
        {**GOOD, "level": "high"},
        {**GOOD, "items": {}},
        {**GOOD, "items": [{"text": None}]},
        {**GOOD, "items": [{}]},
    ],
)
def test_does_not_conform(value: Any) -> None:
    assert not conforms(value, NODE)
