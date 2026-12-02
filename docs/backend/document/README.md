# document 도메인

서류(`documents`), 서류 그룹(`document_groups`), JD 역량(`document_competencies`), 경험(`experiences`, `experience_details`)을 다룬다.

화면: [경험 정리](../../frontend/document/experiences.md)

## 이슈와 문서

| 이슈 | 내용 | 문서 |
| --- | --- | --- |
| [#87](https://github.com/likelion-backendschool-9th/answerfit/issues/87) | 서류 본문·JD 역량 분석 | [분석](analysis.md) |
| [#17](https://github.com/likelion-backendschool-9th/answerfit/issues/17) | 경험 정리 API | - |

## 정한 것

- 경험 코드는 `experience` 패키지에 헥사고날 구조로 둔다. `domain`은 스프링·JPA·Lombok 없는 순수 자바이고, 다른 도메인 패키지(`user`, `document` 등)를 import하지 않는다. 나중에 전체를 헥사고날로 옮길 때 경계를 그대로 쓰기 위해서다. (#17, 2026-11-30)
- 경험의 주인은 회원 ID(`Long`)로만 들고 다닌다. 회원 ID는 토큰의 `subject`에서 꺼내므로 `user` 패키지의 엔티티·저장소를 쓰지 않는다. (#17, 2026-11-30)
- 경험과 역량 행의 ID는 서버가 만든다(`BIGINT`). 화면은 `POST`로 만든 뒤 받은 ID로 `PUT`·`DELETE`한다. (#17, 2026-11-30)
- 기간은 날짜(`DATE`)로만 저장한다. 화면의 "월까지" 선택은 빼기로 했다. (#17, 2026-11-30)
- 필수 열은 화면 기준이다. `experiences`는 제목·회원 ID, `experience_details`는 경험 ID·키워드(빈 배열 허용)만 필수이고 나머지는 비워도 된다. (#17, 2026-11-30)
- 역량 행의 "태그"를 "키워드"로 부른다. API 필드는 `stories[].keywords`, DB 열은 `experience_details.keyword`다. 처음 ERD의 열 이름 `tag`에서 바꿨다. (#45, 2026-11-30)
- 만들기(`POST`)는 선택 헤더 `Idempotency-Key`(64자)를 받는다. 같은 회원이 같은 키로 다시 보내면 내용이 달라도 새로 만들지 않고 먼저 만든 경험을 그대로 돌려준다. 응답을 잃은 화면이 다시 보내 경험이 둘 생기는 것을 막는다. 헤더가 없으면 늘 새로 만든다. (#17, 2026-11-30)
- `global`의 기존 클래스(`ApiResponse`, `CustomException`, `ErrorCode`, `SecurityConfig`, `GlobalExceptionHandler`)는 `auth`·`user`가 쓰고 있어 옮기지 않는다. 헥사고날 위치로 옮기는 일은 다른 도메인을 바꿀 때 함께 한다. (#17, 2026-11-30)

## 데이터 구조

- `experiences`: 회원의 경험 하나. 제목, 활동 구분(`activity_type`), 시작일·종료일, 소속(`organization_name`), 역할(`my_position`), 회원 ID(`users_id`), 만들기 요청의 키(`idempotency_key`, `VARCHAR(64)`, 없을 수 있음, 회원마다 유일)
- `experience_details`: 경험 하나의 역량 행(경험 1 : 역량 행 N). 키워드(`keyword`, `TEXT[]`), 활동 내용(`content`), 성과(`performance`)
- 기존 `user_experiences`(`document.entity.UserExperience`)는 경험을 한 벌로만 담는 이전 설계다. 이번 작업에서는 건드리지 않는다.

화면: [경험 정리](../../frontend/document/experiences.md)

## 아직 정하지 않은 것

- [ ] TODO: 서류와 서류 그룹의 관계. 기획문서와 `documents.user_id` 주석은 서류 하나를 여러 서류 그룹에서 재사용(N:M)한다고 하지만, DDL은 `documents.document_groups_id NOT NULL`이라 서류마다 그룹이 하나(N:1)다. 재사용이 필요하면 연결 테이블(예: `document_group_items`)을 두고 `document_groups_id`를 뺀다. 지금 엔티티는 DDL대로 N:1이다(`Document.documentGroup`).
- [ ] `user_experiences`와 `document.entity.ActivityType`을 지울지. 새 `experiences`가 같은 일을 한다. `document` 패키지 작업 때 정한다.
- [ ] `experiences.users_id`의 외래 키. `experience`는 `User` 엔티티를 참조하지 않으므로 JPA가 만드는 스키마에는 외래 키가 없다. 운영 DDL에서 건다.

## 마이페이지 서류 관리 (#66)

- `GET /api/v1/document-groups`는 본인의 그룹과 삭제하지 않은 서류를 반환한다. 기존 N:1 관계를 그대로 사용하며 N:M 전환은 하지 않는다.
- `POST /api/v1/document-groups/{id}/name`으로 이름을 변경하고, `DELETE /api/v1/document-groups/{id}`로 그룹과 포함 서류를 soft delete한다. 변경·삭제는 본인 그룹만 가능하다. 이름은 화면과 같은 1~30자다.
- 그룹 삭제는 면접 회차와 평가를 삭제하지 않는다. 파일 원본 저장과 신규 그룹 등록은 기존 화면에도 준비 중인 별도 기능이다.

## 서류 분석 (#87)

- [분석 계약과 입력 정책](analysis.md)에 따라 기존 본문·역량 상태를 연결한다. JD 역량 완료 전에는 그룹을 준비 완료로 표시하지 않는다.
