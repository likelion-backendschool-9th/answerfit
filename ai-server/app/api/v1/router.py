"""내부 API 라우터. 여기에 포함한 모든 라우터는 내부 토큰을 검사한다.

이 패키지의 모듈은 `router`와 `install(app, deps)`를 둔다. 모듈을 더하면 이 파일과 main.py를 고치지 않아도 붙는다.
"""

import importlib
import pkgutil
from types import ModuleType

from fastapi import APIRouter, Depends

from app.core.security import require_internal_token


def api_modules() -> list[ModuleType]:
    """이름 순서로 돌려준다. 순서에 의존하는 모듈은 없다."""
    package = importlib.import_module(__package__ or "app.api.v1")
    names = sorted(info.name for info in pkgutil.iter_modules(package.__path__) if info.name != "router")
    return [importlib.import_module(f"{package.__name__}.{name}") for name in names]


router = APIRouter(prefix="/internal/v1", dependencies=[Depends(require_internal_token)])
for module in api_modules():
    router.include_router(module.router)
