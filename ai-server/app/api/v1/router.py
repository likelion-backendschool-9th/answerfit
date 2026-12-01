"""내부 API 라우터. 여기에 포함한 모든 라우터는 내부 토큰을 검사한다."""

from fastapi import APIRouter, Depends

from app.api.v1 import cs, documents, embeddings, experience, personality, questions, scoring, speech
from app.core.security import require_internal_token

router = APIRouter(prefix="/internal/v1", dependencies=[Depends(require_internal_token)])
router.include_router(documents.router)
router.include_router(experience.router)
router.include_router(cs.router)
router.include_router(personality.router)
router.include_router(questions.router)
router.include_router(scoring.router)
router.include_router(speech.router)
router.include_router(embeddings.router)
