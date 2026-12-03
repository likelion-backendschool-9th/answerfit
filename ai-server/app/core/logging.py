"""로그 설정. 요청·응답 원문은 남기지 않는다."""

import logging
import threading
import traceback
import uuid
from collections import deque
from dataclasses import dataclass
from datetime import UTC, datetime

# 관리자 오류 로그 화면에 보낼 최근 경고·오류 수. 넘치면 오래된 것부터 버린다
ERROR_LOG_CAPACITY = 500
_MAX_MESSAGE = 2000
_MAX_EXCEPTION = 8000


@dataclass(frozen=True)
class ErrorLogEntry:
    seq: int
    at: datetime
    level: str
    logger: str
    message: str
    exception: str | None


class ErrorLogBuffer(logging.Handler):
    """경고 이상 로그를 메모리에 모은다. Spring이 내부 API로 읽어 가 저장한다(AI 서버는 DB에 연결하지 않는다).

    boot_id는 서버를 다시 띄우면 바뀐다. seq가 처음부터 다시 시작했다는 것을 Spring이 알 수 있게 한다.
    """

    def __init__(self, capacity: int = ERROR_LOG_CAPACITY) -> None:
        super().__init__(level=logging.WARNING)
        self.boot_id = str(uuid.uuid4())
        self._entries: deque[ErrorLogEntry] = deque(maxlen=capacity)
        self._seq = 0
        self._guard = threading.Lock()

    def emit(self, record: logging.LogRecord) -> None:
        try:
            message = record.getMessage()[:_MAX_MESSAGE]
        except (TypeError, ValueError):
            message = str(record.msg)[:_MAX_MESSAGE]
        with self._guard:
            self._seq += 1
            self._entries.append(
                ErrorLogEntry(
                    seq=self._seq,
                    at=datetime.fromtimestamp(record.created, UTC),
                    level=record.levelname,
                    logger=record.name,
                    message=message,
                    exception=_exception_text(record),
                )
            )

    def after(self, seq: int) -> list[ErrorLogEntry]:
        with self._guard:
            return [entry for entry in self._entries if entry.seq > seq]


def _exception_text(record: logging.LogRecord) -> str | None:
    """예외 종류와 호출 위치만 남긴다. 예외 메시지에는 답변·서류 원문이 섞일 수 있어 뺀다."""
    if not record.exc_info or record.exc_info[0] is None:
        return None
    kind, _, trace = record.exc_info
    frames = "".join(traceback.format_tb(trace)) if trace else ""
    return f"{kind.__module__}.{kind.__qualname__}\n{frames}"[:_MAX_EXCEPTION]


error_logs = ErrorLogBuffer()


def configure_logging() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    # 외부 호출 라이브러리는 URL이나 본문을 찍을 수 있어 경고부터만 남긴다.
    for name in ("httpx", "httpx2", "httpcore", "httpcore2", "openai", "anthropic"):
        logging.getLogger(name).setLevel(logging.WARNING)
    root = logging.getLogger()
    if error_logs not in root.handlers:
        root.addHandler(error_logs)
