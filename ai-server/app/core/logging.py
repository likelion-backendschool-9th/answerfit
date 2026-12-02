"""로그 설정. 요청·응답 원문은 남기지 않는다."""

import logging


def configure_logging() -> None:
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(name)s %(message)s")
    # 외부 호출 라이브러리는 URL이나 본문을 찍을 수 있어 경고부터만 남긴다.
    for name in ("httpx", "httpx2", "httpcore", "httpcore2", "openai", "anthropic"):
        logging.getLogger(name).setLevel(logging.WARNING)
