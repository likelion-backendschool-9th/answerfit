"""두 LLM 제공자가 함께 지원하는 JSON Schema 부분집합의 검사."""

from typing import Any, TypedDict


class StrictSchema(TypedDict):
    name: str
    strict: bool
    schema: dict[str, Any]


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
