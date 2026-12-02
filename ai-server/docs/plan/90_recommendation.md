# 90. 약점 기반 문제 추천 (팀원 계획 13-1) — P2, MVP 제외

기획서 v2에는 이 기능이 없다. 기획서에 있는 비슷한 기능은 "아카이브에서 지금 질문과 가까운 질문을 함께 보여줌(P1)"이고, 이것은 질문 임베딩끼리의 근접 검색이라 Spring + pgvector만으로 된다(Python은 `/embeddings`만 제공). 아래는 나중에 13-1을 붙일 때 **"Python은 DB에 연결하지 않는다"** 원칙에 맞게 경계를 다시 그은 설계다. 지금은 구현하지 않는다.

## 1. 팀원 계획에서 바꿀 점

| 팀원 계획 | 문제 | 바꾼 설계 |
|---|---|---|
| Python `question_retriever`가 pgvector에서 메타데이터 필터·유사도 검색 | Python DB 연결 금지 위반 | 필터·벡터 검색·대체 검색(키워드·중분류)은 **Spring**. Python은 쿼리 문장 만들기, 쿼리 임베딩, 후보 재정렬·사유 작성 |
| `vector_store.py` | 같은 이유 | 만들지 않음 |
| 경험면접 문제은행이 없으면 LLM이 복습용 질문 생성 | 범위 확장, 품질 검수 없음 | 제외. 경험면접은 질문별 `better_answer_direction`으로 대신 |
| 인성 확장 | 인성 은행이 작음 | 제외 |

## 2. 경계 (붙일 때)
1. Python `POST /recommendation-queries`: CS 스레드 판정 결과(`missingKeywords`, `misconceptions`, `studyKeywords`, 낮은 준거)에서 약점 목록과 검색 쿼리 문장을 만든다. 충분한 키워드가 있으면 LLM 없이 코드로, 관련 개념끼리 묶어 쿼리 여러 개. `not_observed` 준거는 약점이 아니다.
2. Python `POST /embeddings`로 쿼리 임베딩.
3. Spring: pgvector 검색(같은 유형, APPROVED, 숨김 아님, 이미 출제 제외, 약점별 Top 5). 실패 시 `question_keywords` 일치 → 중분류 조회 순서로 대체하고 `retrievalMethod`(VECTOR/KEYWORD/CATEGORY) 기록.
4. Python `POST /recommendation-rankings`: 후보 목록 + 약점 → 중복 제거·순위 + 추천 사유(실제 평가 결과 문장에 근거, 후보에 없는 질문을 만들지 않음).
5. 유사도는 추천 순위에만 쓰고 면접 점수에 넣지 않는다.

## 3. 지금 미리 해 둘 것
- CS 턴 판정 스키마에 `misconceptions`를 이미 넣었다(20_cs 3-3). 약점 추출 재료로 쓰인다.
- 그 외 코드는 만들지 않는다.
