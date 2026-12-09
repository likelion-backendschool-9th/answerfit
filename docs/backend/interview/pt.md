# PT 면접 진행과 평가

관련: [이슈 #91](https://github.com/likelion-backendschool-9th/answerfit/issues/91), [이슈 #145](https://github.com/likelion-backendschool-9th/answerfit/issues/145), [면접 도메인](README.md), [면접 진행](progress.md), [STT](stt.md), 화면 [PT 면접](../../frontend/interview/pt.md), AI 서버 [40_pt.md](../../../ai-server/docs/plan/40_pt.md)

## 시나리오

1. 회원이 사기업 PT 면접(연습·실전, 질문 수 3~8)을 만들면 네이버 뉴스 검색 API에서 AI·IT 이슈 기사 후보 3개를 골라 회차에 저장하고, 준비 마감 시각(지금 + 20분)을 정한다
2. 기사를 가져오지 못하면(API 오류, 후보 3개 미만) 회차를 만들지 않고 503 `PT_ARTICLES_UNAVAILABLE`이다. 이용 한도도 차감하지 않는다
3. 회원이 후보 중 하나를 고르면 그 기사의 제목·요약·언론사·링크·날짜를 회차에 남긴다. 두 번 고르거나 후보가 아니면 409·400이다
4. 메모를 저장한다. 준비·발표 중에만 받고, 5,000자를 넘으면 400이다
5. 기사를 고른 뒤 발표 시작을 보내거나 준비 마감이 지나면 발표 단계가 되고 발표 마감 시각(시작 + 6분)을 정한다. 두 번 보내도 처음 시각을 유지한다. 기사를 고르기 전의 발표 시작은 409 `INTERVIEW_STATE_CONFLICT`다. 고르지 않은 채 준비 마감이 지나면 준비 단계에 머물고, 기사를 고르는 요청이 발표 단계로 바꾼다(발표 시작 = 고른 시각)
6. 발표는 회차의 첫 문항이다. 발표 녹화를 그 문항의 녹화로 올리고 답변을 보내면 STT로 글자로 바꾸고, AI 서버가 기사 요약·발표 글·메모로 질의응답 질문을 질문 수만큼 만든다. 질문은 발표에서 약하거나 빠진 단위를 먼저 겨냥한다. 발표를 시작하기 전에 발표 답변을 보내면 409다. 질문 생성이 실패하면 502이고, 같은 답을 다시 보내면 다시 만든다
7. 질의응답 답변은 기존 답변 API로 받는다. 턴 점검과 꼬리 질문은 부르지 않는다
8. 면접을 끝내면 발표와 질의응답 전체를 AI 서버가 한 번에 판정하고 결과에 반영한다(#90 평가 흐름)
9. 다른 회원의 PT 회차는 조회(404)·변경(403)할 수 없다. 단계에 맞지 않는 요청(준비 중 답변, 끝난 회차의 메모)은 409 `INTERVIEW_STATE_CONFLICT`다. 기사 고르기·메모·발표 시작은 면접 종료와 같은 회차 잠금을 잡고 상태를 확인해서, 종료와 동시에 온 요청도 종료 뒤 상태로 거절한다
10. 기사 본문·발표 글·메모를 로그에 남기지 않는다. 기사 제목·요약은 AI에 데이터로만 넘기고, 그 안의 지시를 따르지 않게 프롬프트에서 감싼다
11. 공기업 PT 면접도 사기업과 같이 기사 후보 3개로 만들고, 발표 문항·질문 생성·최종 판정도 사기업과 같다. 기사를 가져오지 못하면 503 `PT_ARTICLES_UNAVAILABLE`이다 (고침 #91: 사기업 PT를 AI·IT 이슈 견해 발표로 바꾼 뒤 공기업만 NCS 과제로 남아 같은 서비스 안에서 PT 형식이 달랐음)
12. NCS 발표과제로 만든 예전 공기업 회차(`task_id` 있음)는 그대로 진행·평가된다. 질문 생성과 최종 판정은 과제 ID가 있을 때만 공기업 과제 기준을 쓴다

## API

| 요청 | 본문 | 응답 |
| --- | --- | --- |
| `POST /api/v1/interviews` | 기존과 같다. `type: "pt"`, `count` 3~8 | 201 `{id}` |
| `GET /api/v1/interviews/{id}/pt` | | `{phase, articles: [{id, title, summary, press, url, publishedAt}], selectedArticleId, memo, prepEndsAt, presentationEndsAt, serverTime}` |
| `POST /api/v1/interviews/{id}/pt/article` | `{articleId}` | 200 |
| `PUT /api/v1/interviews/{id}/pt/memo` | `{memo}` | 204 |
| `POST /api/v1/interviews/{id}/pt/presentation` | | 200 `{presentationEndsAt}` |
| `PUT /api/v1/interviews/{id}/questions/{발표 문항}/video` | 기존 답변 녹화 업로드(영상 + WAV) | 200 |
| `POST /api/v1/interviews/{id}/questions/{발표 문항}/answer` | 기존 답변. `seconds`, `transcript`(선택) | 200 `{followUp: null}`. 질의응답 질문은 `GET /interviews/{id}`에 붙는다 |

`phase`는 `preparing` → `presenting` → `qna`이고, 질의응답이 끝나면 회차 상태(분석 중·완료)로 본다. 화면은 `serverTime`과 마감 시각의 차이로 남은 시간을 그린다. 발표 문항은 `GET /interviews/{id}`의 첫 질문이다.

## 데이터 구조

- 회차에 PT 상태 한 줄(`interview_pt`): `phase`, `prep_ends_at`, `presentation_started_at`, `presentation_ends_at`, `selected_article_id`, `memo`
- 발표는 `interview_questions`의 첫 문항(`intent = PT_PRESENTATION`)이다. 녹화·음성 키·발표 글은 그 문항의 답변 칸에 둔다. 녹화 업로드·STT·영상 보관·결과 화면을 다른 답변과 같이 쓰려는 것이다
- 기사 후보(`interview_pt_articles`) 3줄: 제목·요약·언론사·원문 링크·날짜. 네이버가 주는 `<b>` 태그와 HTML 엔티티는 저장할 때 벗긴다
- 질의응답 질문은 발표의 꼬리질문(`main_question_id` = 발표 문항)으로 두고, 겨냥한 단위는 `rubric_meta.rubricMeta.targetUnitIds`에 둔다. 발표와 질의응답을 한 스레드로 판정하려는 것이다. 화면에는 PT 꼬리질문도 차례로 묻는 질문으로 보낸다
- 발표 문항의 `rubric_meta`에는 질문 생성이 돌려준 `presentationMeta`(모든 단위·준거)를 둔다. 최종 판정의 목표가 된다

## AI 서버 API

| 요청 | 보내는 것 | 받는 것 |
| --- | --- | --- |
| `POST /internal/v1/pt/question-sets` | `requestId`, `companyType`(기본 `PRIVATE`), `article: {title, summary, press}`, `presentation`, `memo`, `questionCount`(1~8), `presentationSeconds`. `taskId`는 NCS 과제로 만든 예전 공기업 회차에만 보낸다. 없으면 기업 구분과 상관없이 견해 발표 기준이다 | `questions: [{text, targetUnitId, intent, targetCriterionId}]`, `presentationMeta: {targetUnitIds, targetCriteriaIds}`. 빈 질문·500자 넘는 질문·중복을 빼고 질문 수만큼 자른다. 하나도 없으면 422 |
| `POST /internal/v1/pt/thread-evaluations` | 기존 스레드 판정 요청(발표가 메인 턴, 질의응답이 꼬리 턴, `rubricMeta`는 `presentationMeta`)에 `article`, `memo`, `presentationSeconds`를 더한다. 예전 공기업 과제 회차는 `taskId`를 더하고, 질의응답 턴의 `probeId`가 그 질문이 확인하려던 평가준거다 | 기존 스레드 판정 응답. 견해 발표의 기본 역량은 발표 전달력(핵심 메시지·구성·근거 자료), 예전 공기업 과제 회차는 과제의 직업기초능력 하위능력이다 |

판정 규칙(`pt.json`): 메모에만 있는 내용도 준거 근거로 인정하고 발표 전달력 근거로는 쓰지 않는다. PT는 앞으로의 제안을 보므로 가정형 상한을 두지 않는다. 기사는 요약만 보내므로 피드백의 확인하지 못한 점에 요약 기준으로 판정했다고 덧붙인다. 요청·응답 예시는 [AI 서버 API 예시](../../../ai-server/docs/api-examples/README.md)에 있다.

#145의 발표 판정(`presentation-evaluations`)은 따로 만들지 않는다. 질문 생성이 약한 단위를 스스로 고르고, 최종 판정이 발표까지 함께 보므로 호출만 늘기 때문이다.

### 공기업 PT (NCS 과제로 만든 예전 회차)

새 공기업 PT는 사기업과 같은 견해 발표라 아래는 NCS 과제로 이미 만든 회차를 진행·평가할 때만 쓴다. 과제 후보를 고르는 코드(`PtTaskPicker`, AI `POST /pt/tasks`)는 지웠다. (고침 #91: 사기업 PT를 AI·IT 이슈 견해 발표로 바꾼 뒤 공기업만 NCS 과제로 남아 같은 서비스 안에서 PT 형식이 달랐음)


- 과제 후보는 `interview_pt_articles`에 기사와 같이 둔다. `title`은 과제명, `summary`는 지시문, `press`는 직무(정보기술운영·정보기술개발), `task_id`·`background`·`artifact`(none·code·diagram)는 과제에만 있고 `url`·`published_at`은 비운다. 회차 생성·고르기·메모·발표 시작 API와 화면 흐름을 사기업과 그대로 같이 쓰려는 것이다(`backend/sql/public-pt-postgresql.sql`).
- AI 서버는 기준 소유자의 원본 프롬프트(`app/prompts/public/pt.py`) 흐름을 사기업 계약에 맞춰 나눈다. 질문 생성은 발표를 먼저 판정해 덜 드러난 평가준거(none → partial → mostly 순)를 고르고, 그 준거를 묻는 질문을 만든다. 최종 판정은 발표를 다시 판정하고 질의응답 답변을 하나씩 판정해, 같은 준거의 판정 중 높은 쪽(`merge_policy: max`)을 남긴다. 직무 80%와 직업기초능력 20%로 합친다(`pt_tasks.json`의 `_scoring`).
- 예전 공기업 과제 회차의 발표 문항은 "고른 과제의 지시문과 배경자료를 바탕으로 발표해 주세요."로 저장되어 있다. 새 회차는 기업 구분과 상관없이 `InterviewPt.PRESENTATION_TEXT`(견해 발표)다. (고침 #91: 공기업 과제에도 기사용 문구가 나옴) (고침 #91: 사기업 PT를 AI·IT 이슈 견해 발표로 바꾼 뒤 공기업만 NCS 과제로 남아 같은 서비스 안에서 PT 형식이 달랐음)
- 질문 생성은 LLM을 두 번 차례로 불러, Spring은 공기업 PT 질문 생성만 응답을 130초까지 기다린다(사기업 65초).
- 발표 판정을 Spring에 저장하지 않고 최종 판정 때 다시 부른다. 발표 문항의 저장 계약(`rubricMeta`)을 바꾸지 않으려는 것이다.
- 최종 판정은 발표 1번과 확인할 준거가 있는 질의응답 답변마다 1번을 부른다. 확인할 준거가 없는 일반 질문의 답은 합칠 준거가 없어 부르지 않는다. 평가는 AI 서버의 배경 동시 호출(동시 호출 수의 절반, 운영 2개)로 나눠 불러 질문 8개면 9번이 5묶음이 되므로, 다른 유형의 90초로는 모자라다. 그래서 공기업 PT 최종 판정만 AI 서버 240초(`PUBLIC_PT_THREAD_EVALUATION_TIMEOUT_S`), Spring 읽기 250초로 두고, 평가 작업 점유(300초)보다 짧게 맞춘다. 답변 판정을 한 번에 묶으면 호출은 줄지만 원본 프롬프트의 질의응답 판정이 답변 하나를 전제로 해 묶지 않는다. (고침 #179 리뷰: 질문 8개에서 최종 판정 시간 초과)
- 과제마다 능력단위 ID가 U1·U2로 겹친다. 섹션 점수는 ID별로 모으고, 한 회차는 과제 하나라 과제에 없는 단위는 측정되지 않은 단위로 빠진다.

## 범위 밖

- 기사 원문 전체 저장·표시(네이버 API는 요약만 주고, 원문 수집은 언론사 약관 문제)
- PT와 다른 유형 묶기
- 공기업 과제 중 지원자 서류가 필요한 과제(PT-ITD-01 "내가 수행한 가장 큰 프로젝트"). 과제를 면접 시작 뒤에 고르므로, 넣으려면 면접 준비에서 서류 그룹을 먼저 받아야 한다
- 공기업 과제의 원래 준비·발표 시간(준비 30~60분, 발표 5~15분). 발표 10분을 넘으면 음성이 STT 한도(25MB)를 넘어, 사기업과 같은 20분·6분으로 둔다
- 발표 자료 파일 올리기

## 작업 순서

1. 네이버 뉴스 클라이언트와 기사 후보 고르기(설정: 검색어 목록, 최근 며칠, 키). 단위 테스트는 가짜 응답으로
2. PT 회차 생성·상태·기사 고르기·메모·발표 시작 API와 마감 시각 처리
3. 발표 녹화 업로드 → STT → AI 질문 생성, 질의응답 답변에서 턴 점검 건너뛰기
4. AI 서버 `question-sets`, `thread-evaluations`와 평가 결과 연결
5. 프론트 PT 화면(기사 고르기·준비·발표·분석)과 기존 면접실 연결
6. [직접] 실제 키로 기사 가져오기, 6분 발표 STT, 질문 생성

## 가정

- 네이버 뉴스 검색 API 키는 팀 계정으로 네이버 클라우드 NAVER API HUB에서 발급해 `NAVER_CLIENT_ID`, `NAVER_CLIENT_SECRET`으로 둔다. 하루 25,000회 한도는 회차 생성 1회에 1~3회 호출이라 충분하다. (고침 #91: 네이버 개발자센터의 검색 API가 NAVER API HUB로 옮겨져 개발자센터에서 새로 신청할 수 없고, 개발자센터 키는 Hub에 쓸 수 없음)
- NAVER API HUB는 무료 한도 안에서도 네이버 클라우드 회원가입·실명인증과 결제수단 등록이 있어야 신청된다.
- "랜덤 AI·IT 이슈 기사"는 검색어 목록(예: AI 규제, AI 저작권, 딥페이크, 개인정보 유출, 플랫폼 규제)에서 하나를 무작위로 골라 최근 7일 기사를 최신순으로 받고, 같은 언론사·같은 제목을 뺀 뒤 3개를 무작위로 고른다.
- 사기업 PT는 기술 적용 제안이 아니라 AI·IT 이슈에 대한 견해 발표다. 기술 키워드 기사로는 견해를 세우기 어려워 검색어를 이슈 중심으로 바꿨고, 평가 기준 `pt.json`은 v5(이슈 이해·입장과 논증·시사점과 제안·질의응답)로 바꿨다. 어느 입장을 택했는지로 점수를 달리하지 않는다. 공기업도 같은 견해 발표다(아래 결정). v5 기준 문장은 평가 기준 담당자 확인 전이다. (고침 #91: 기사 속 기술을 서비스에 적용하는 설계 발표보다 AI·IT 이슈에 대한 견해 발표가 신입 개발자 PT에 맞다고 봄)
- 6분 발표 음성(16kHz WAV, 약 11.5MB)은 STT 25MB 한도 안이다. AI 서버 STT 시간 제한(`stt_timeout_s` 10초)이 긴 발표에 모자라는지는 6단계에서 실제 발표로 확인하고, 모자라면 늘린다.
- 발표 시간 초과·과소 사용(`pt.json` `_notes`)은 참고 지표라 이번에는 계산하지 않는다.
- 공기업 과제 데이터(`pt_tasks.json`)는 NCS 발표면접 과제를 옮긴 것이다. 원본 출처에 "서비스 반영 전 공공누리 이용조건 확인 필요"라고 적혀 있어, 운영 공개 전에 이용조건을 확인한다.

## 참고

- 네이버 뉴스 검색(NAVER API HUB): `GET https://naverapihub.apigw.ntruss.com/search/v1/news?query=&display=&sort=date`, 헤더 `X-NCP-APIGW-API-KEY-ID`(Client ID), `X-NCP-APIGW-API-KEY`(Client Secret). 응답 항목은 개발자센터와 같은 `title`, `originallink`, `link`, `description`, `pubDate`이고 제목·요약에 `<b>` 태그가 섞여 온다. [API 문서](https://api.ncloud-docs.com/docs/naver-api-hub-search-news), [이관 가이드](https://guide.ncloud-docs.com/docs/apihub-migration)
- 언론사 이름은 응답에 없다. `originallink`의 도메인으로 표시하거나 도메인→언론사 표를 둔다.
- 공기업 PT도 견해 발표로 통일한다. AI 서버는 `taskId`가 있으면 공기업 과제 기준, 없으면 기업 구분과 상관없이 `pt.json`(견해 발표) 기준으로 질문을 만들고 판정한다. 섹션 점수는 판정에 쓴 기준의 버전으로 고른다. (고침 #91: 사기업 PT를 AI·IT 이슈 견해 발표로 바꾼 뒤 공기업만 NCS 과제로 남아 같은 서비스 안에서 PT 형식이 달랐음)
