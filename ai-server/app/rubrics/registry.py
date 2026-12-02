"""(면접 유형, 트랙)으로 평가 기준을 찾는다."""

from collections.abc import Mapping

from app.core.errors import AppError, ErrorCode
from app.enums import CompanyType, InterviewType
from app.rubrics.models import RubricBundle


class RubricRegistry:
    def __init__(self, bundles: Mapping[tuple[InterviewType, CompanyType], RubricBundle]) -> None:
        self._bundles = dict(bundles)

    def get(self, interview_type: InterviewType, company_type: CompanyType) -> RubricBundle:
        bundle = self._bundles.get((interview_type, company_type))
        if bundle is None:
            raise AppError(ErrorCode.TRACK_NOT_SUPPORTED, f"지원하지 않는 면접이다: {interview_type}/{company_type}")
        return bundle
