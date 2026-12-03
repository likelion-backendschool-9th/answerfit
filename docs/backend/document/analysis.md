# 서류 본문·JD 역량 분석

관련: [이슈 #87](https://github.com/likelion-backendschool-9th/answerfit/issues/87), [이슈 #108](https://github.com/likelion-backendschool-9th/answerfit/issues/108), [서류 도메인](README.md), [원본 저장](../storage/README.md), [마이페이지](../../frontend/my.md)

## 사용자 흐름

원본 등록 → 서류 관리에서 분석·재시도 → 분석 중 표시 → 본문/역량 저장 → 면접 설정에서 사용 가능한 그룹 표시. 이미 완료한 서류는 다시 분석하지 않는다. 실패한 서류만 다시 처리한다. 실제 호출 실패는 목업 결과로 대체하지 않는다.

## 계약과 경계

- 브라우저는 Spring의 `POST /api/v1/document-groups/{id}/analysis`를 호출한다. 본인·정지 여부를 검사하고 분석 작업을 접수한 뒤 202를 반환한다. 키와 원문은 브라우저가 AI 서버에 직접 보내지 않는다.
- Spring은 `/internal/v1/document-analysis`에 `X-Internal-Token`과 requestId, source, docType 및 해당 원문(text/pdfBase64/url)을 보낸다. AI 서버는 text와 competencies(직무역량)·coreValues(핵심가치)를 name/description/evidence로 반환한다. coreValues가 없는 응답은 빈 목록으로 받는다.
- 역량은 공고 역량 추출 API와 같은 공통 추출기(`CompetencyExtractor`)로 JD에서만 뽑는다. 다른 서류는 본문만 추출하고 LLM을 부르지 않는다. 추출기가 공백·문장부호를 맞춰 인용을 대조하고, 인용이 본문에 없는 항목만 뺀다(이전에는 응답 전체를 502로 거절했다). Spring은 값의 길이·빈 값·이름 중복만 검사하고 인용 대조는 다시 하지 않는다.
- 직무역량은 20개, 핵심가치는 10개까지 저장한다. `document_competencies.kind`로 둘을 나눈다. 인성 판정(`/personality/thread-evaluations`)은 섹션 서류 그룹의 CORE_VALUE 이름을 `coreValues`로 보낸다.
- 클레임/시작/완료/실패는 짧은 DB 트랜잭션으로, 외부 추출·LLM 호출은 트랜잭션 밖에서 실행한다. 그룹 잠금 순서를 기존 삭제와 맞춘다. 삭제한 그룹이나 다른 작업 토큰의 늦은 완료는 반영하지 않는다.
- 그룹 목록은 토큰이 남은 작업의 가장 최근 `analysisStartedAt`을 함께 반환한다. 화면은 이 시각부터 180초까지만 3초 간격으로 조회하며, 만료되면 조회를 중단하고 재시도를 허용한다. 새로고침·재방문으로 상한을 연장하지 않고 재시도한 새 작업은 새 시작 시각을 사용한다. 시작 시각이 없는 비정상 응답도 무한 조회하지 않는다.
- 프로세스 중단·큐 유실은 180초 클레임 만료 후 사용자가 재시도할 수 있다. 실행 시 토큰을 다시 확인한다. 작업기는 2개와 대기 20개로 제한하고 초과 요청은 실패 상태로 돌린다. DB와 작업 큐 사이에 분산 원자성을 보장하는 작업 시스템은 두지 않았다.
- 파일 키는 기존 저장 포트로 읽는다. Spring은 응답 본문 1MiB와 헤더·본문을 포함한 호출 대기 100초를 제한한다. AI 작업은 대기·추출·LLM을 합쳐 90초로 제한한다.

## 입력 정책

- 텍스트 본문은 100,000자까지다. PDF는 기존 5MiB 제한을 유지하고 텍스트가 있는 50페이지 이하만 처리한다. 암호·스캔본은 텍스트 붙여넣기를 안내한다. OCR은 범위 밖이다.
- PDF 추출은 별도 프로세스에서 15초/CPU 10초로 제한한다. 압축 스트림·디코딩 작업 상한도 적용한다. Linux는 자식 프로세스 주소 공간 512MiB를 제한한다. macOS의 메모리 rlimit는 사용할 수 없어 개발 시 시간·파서 제한만 적용하며, 운영은 Linux 및 컨테이너 메모리 제한이 필요하다.
- 링크는 `DOCUMENT_URL_HOSTS`에 명시한 HTTPS 호스트의 443 포트만 허용한다. 기본값은 비어 있어 모든 링크 분석을 거절한다. 임의 링크 등록 자체를 금지하지는 않으며 미허용 출처는 본문 붙여넣기를 안내한다.
- DNS의 모든 응답을 공인 주소인지 검사하고 검사한 IP에 직접 연결한다. TLS 인증서는 원래 호스트로 확인한다. 리다이렉트·압축 응답·인증 URL은 허용하지 않는다. HTML/평문만 2MiB, 네트워크 읽기 10초 범위로 처리한다. HTML의 script/style 내용은 제외한다. 동적 렌더링·로그인 페이지 지원은 범위 밖이다.
- 운영에서는 외부 송신 방화벽으로 내부망·메타데이터 접근도 차단한다. 허용 호스트는 운영자가 검토한 출처만 넣는다.

## 상태와 실패

본문 추출 상태와 JD 역량 상태는 기존 엔티티를 재사용한다. TEXT는 기존 SUCCESS를 유지하되 JD 역량 DONE 전에는 그룹을 준비 완료로 표시하지 않는다. FILE/URL 분석 실패는 FAILED, JD 역량 실패는 FAILED로 저장한다. 실패 원문과 제공자 예외를 로그나 화면에 노출하지 않는다. 원본 파일은 재시도를 위해 유지한다.

## 적용과 확인

- 기존 데이터베이스에서는 `backend/sql/document-analysis-postgresql.sql`과 `backend/sql/document-competency-kind-postgresql.sql`을 먼저 적용한다.
- Spring의 `DOCUMENT_AI_URL`과 `DOCUMENT_AI_TOKEN`, AI 서버의 기존 제공자 키·INTERNAL_TOKEN을 설정한다. 링크를 지원할 출처만 DOCUMENT_URL_HOSTS에 넣는다.
- 자동 검사: PDF 정상/손상/암호/스캔, URL 허용·차단·리다이렉트·크기, 내부 인증, 역량 근거, 소유권, 중복 요청, 실패 재시도, 클레임 만료, 삭제 후 늦은 결과, 응답 상한을 검증한다.
- 실제 제공자 키를 사용하는 JD 분석의 품질·지연과 실제 브라우저 화면은 별도로 검증한다. 가짜 LLM 테스트를 실제 제공자 호출 성공으로 기록하지 않는다.

## 역량 추출 교체(#108)

`/document-analysis`의 역량 추출을 `CompetencyExtractor`로 바꿨다. 핵심가치, 공백을 허용하는 인용 검사, 문서 지시 방어가 함께 들어왔다. 회사 유형은 서류 분석 요청에 없어 민간(PRIVATE)으로 고정한다. 공공 기관 공고의 NCS 판단은 질문 생성 단계가 맡는다. 인성 질문 생성도 이 핵심가치를 쓴다([인성 면접](../interview/personality.md), #132). 중복 분석 요청의 INVALID_INPUT(400)은 공통 오류 코드 유지 방침에 따라 그대로 둔다.

## 참고

[pypdf의 텍스트 추출 문서](https://pypdf.readthedocs.io/en/latest/user/extract-text.html)는 스캔 문서에 OCR이 필요할 수 있고 큰 콘텐츠 스트림은 많은 메모리를 요구함을 설명한다. 이 때문에 원본 크기만 검사하지 않고 별도 프로세스와 파서 상한을 함께 적용한다.
