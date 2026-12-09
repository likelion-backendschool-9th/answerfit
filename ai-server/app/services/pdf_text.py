"""PDF는 별도 프로세스에서 읽어 시간·CPU·메모리 상한을 적용한다. OCR은 하지 않는다."""

import io
import json
import resource
import sys


def extract(data: bytes) -> str:
    from pypdf import PdfReader, overwrite_configuration

    overwrite_configuration(
        maximum_declared_stream_length=10 * 1024 * 1024,
        array_based_stream_maximum_output_length=10 * 1024 * 1024,
        zlib_maximum_output_length=10 * 1024 * 1024,
        lzw_maximum_output_length=10 * 1024 * 1024,
        run_length_maximum_output_length=10 * 1024 * 1024,
        stream_decoding_work_maximum_length=20 * 1024 * 1024,
    )

    reader = PdfReader(io.BytesIO(data), strict=True)
    if reader.is_encrypted or not 1 <= len(reader.pages) <= 50:
        raise ValueError("unsupported PDF")
    chunks: list[str] = []
    for page in reader.pages:
        contents = page.get_contents()
        if contents is not None and len(contents.get_data()) > 10 * 1024 * 1024:
            raise ValueError("page too large")
        chunks.append(page.extract_text() or "")
        if sum(map(len, chunks)) > 100_000:
            raise ValueError("text too large")
    text = "\n".join(chunks).strip()
    if not text or len(text) > 100_000:
        raise ValueError("text unavailable")
    return text


if __name__ == "__main__":
    resource.setrlimit(resource.RLIMIT_CPU, (10, 10))
    # shortcut: macOS는 메모리 rlimit를 지원하지 않는다. 운영은 Linux/컨테이너 메모리 제한을 사용한다.
    if sys.platform == "linux":
        resource.setrlimit(resource.RLIMIT_AS, (512 * 1024 * 1024, 512 * 1024 * 1024))
    try:
        print(json.dumps(extract(sys.stdin.buffer.read(5 * 1024 * 1024 + 1))))
    except Exception:
        sys.exit(1)
