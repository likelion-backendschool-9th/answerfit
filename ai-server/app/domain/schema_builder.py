"""두 LLM 제공자가 함께 지원하는 JSON Schema 부분집합의 생성과 검사."""

from collections.abc import Iterable, Mapping
from typing import Any, TypedDict

from app.enums import AnswerBasis


class StrictSchema(TypedDict):
    name: str
    strict: bool
    schema: dict[str, Any]


STR: dict[str, Any] = {"type": "string"}
BOOL: dict[str, Any] = {"type": "boolean"}
STR_ARRAY: dict[str, Any] = {"type": "array", "items": STR}


def enum(values: Iterable[str]) -> dict[str, Any]:
    return {"type": "string", "enum": [str(value) for value in values]}


def strict_object(properties: Mapping[str, Any]) -> dict[str, Any]:
    return {
        "type": "object",
        "additionalProperties": False,
        "required": list(properties),
        "properties": dict(properties),
    }


def strict_schema(name: str, properties: Mapping[str, Any]) -> StrictSchema:
    return {"name": name, "strict": True, "schema": strict_object(properties)}


def criteria_object(ids: Iterable[str], levels: Iterable[str], *, with_basis: bool = False) -> dict[str, Any]:
    """준거 ID를 속성 이름으로 고정해 누락과 지어낸 ID를 스키마에서 막는다. 근거를 먼저 쓰게 한다."""
    basis = {"basis": enum(AnswerBasis)} if with_basis else {}
    item = strict_object({"evidence": STR, "reasoning": STR, **basis, "observed": enum(levels)})
    return strict_object({criterion_id: item for criterion_id in ids})


def named_levels_object(names: Iterable[str], levels: Iterable[str]) -> dict[str, Any]:
    """하위능력 이름을 속성 이름으로 고정한다."""
    item = strict_object({"evidence": STR, "reasoning": STR, "level": enum(levels)})
    return strict_object({name: item for name in names})


def object_to_items(obj: Mapping[str, Mapping[str, Any]], key: str = "id") -> list[dict[str, Any]]:
    """{ID: {...}}를 [{"id": ID, ...}]로 바꾼다."""
    return [{key: name, **value} for name, value in obj.items()]


def conforms(value: Any, node: Mapping[str, Any]) -> bool:
    """LLM 출력이 스키마와 맞는지 본다. assert_strict를 통과한 스키마만 다룬다."""
    match node["type"]:
        case "object":
            properties = node["properties"]
            return (
                isinstance(value, dict)
                and set(value) == set(properties)
                and all(conforms(value[name], child) for name, child in properties.items())
            )
        case "array":
            return isinstance(value, list) and all(conforms(item, node["items"]) for item in value)
        case "boolean":
            return isinstance(value, bool)
        case _:
            return isinstance(value, str) and ("enum" not in node or value in node["enum"])


_ALLOWED_TYPES = {"object", "array", "string", "boolean"}
_ALLOWED_KEYWORDS = {"type", "properties", "required", "additionalProperties", "items", "enum", "description"}
_MAX_OBJECT_DEPTH = 5


def assert_strict(schema: StrictSchema) -> None:
    """공통 부분집합을 벗어나면 ValueError를 던진다. python -O에서도 동작하도록 assert를 쓰지 않는다."""
    if schema["strict"] is not True:
        raise ValueError(f"{schema['name']}: strict=true 필요")
    if schema["schema"].get("type") != "object":
        raise ValueError(f"{schema['name']}: 최상위는 object여야 함")
    _check(schema["schema"], schema["name"], 0)


def _check(node: dict[str, Any], path: str, depth: int) -> None:
    if unknown := set(node) - _ALLOWED_KEYWORDS:
        raise ValueError(f"{path}: 금지 키워드 {sorted(unknown)}")
    node_type = node.get("type")
    # nullable은 type을 배열로 쓰므로 문자열인지 먼저 본다.
    if not isinstance(node_type, str) or node_type not in _ALLOWED_TYPES:
        raise ValueError(f"{path}: 허용하지 않는 type {node_type}")
    if node_type == "array":
        if not isinstance(node.get("items"), dict):
            raise ValueError(f"{path}: items 필요")
        _check(node["items"], f"{path}[]", depth)
    if node_type == "object":
        _check_object(node, path, depth + 1)


def _check_object(node: dict[str, Any], path: str, depth: int) -> None:
    if depth > _MAX_OBJECT_DEPTH:
        raise ValueError(f"{path}: 객체 깊이 {_MAX_OBJECT_DEPTH} 초과")
    properties = node.get("properties", {})
    if set(node.get("required", [])) != set(properties):
        raise ValueError(f"{path}: required와 properties 불일치")
    if node.get("additionalProperties") is not False:
        raise ValueError(f"{path}: additionalProperties=false 필요")
    for name, child in properties.items():
        _check(child, f"{path}.{name}", depth)
