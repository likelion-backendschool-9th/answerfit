# 관리자 계정 지정·해제

화면: 관리자 계정(`/admin/admins`). 순서와 화면 구성은 [관리자 화면 구성 2단계](../../frontend/admin.md#2-관리자-계정)에 있다.

## 시나리오

- `S1` `GET /api/v1/admin/admins`는 탈퇴하지 않은 관리자를 준다. 한 줄은 `id`(문자열), 닉네임, 이메일, 지정일(`grantedOn`, 한국 시간 YYYY-MM-DD), 지정한 관리자의 닉네임(`grantedBy`), 요청한 관리자 자신인지(`self`)다. 지정 기록이 없는 관리자(SQL로 지정한 첫 관리자, 임시 관리자)는 `grantedOn`·`grantedBy`가 null이고 맨 앞에 온다. 그다음은 지정한 순서다.
- `S2` `POST /api/v1/admin/admins`(`{ email }`)로 회원을 관리자로 올린다. 이메일은 앞뒤 공백을 빼고 대소문자를 무시해 찾는다.
- `S3` 빈 이메일은 `INVALID_INPUT`(400), 없거나 탈퇴한 회원은 `USER_NOT_FOUND`(404), 이미 관리자면 `ALREADY_ADMIN`(409, 118), 이용 정지 중이면 `ALREADY_SUSPENDED`(409, 115)다.
- `S4` `DELETE /api/v1/admin/admins/{id}`로 일반 회원으로 내린다. 자기 자신은 `CANNOT_REVOKE_SELF`(409, 117), 관리자가 아니면 `NOT_ADMIN`(409, 119), 없거나 탈퇴한 회원은 `USER_NOT_FOUND`(404)다. 다른 관리자는 해제할 수 있다.
- `S5` 지정·해제는 관리자 행을 모두 잠그고 하나씩 한다. 잠금을 얻은 뒤 요청한 사람이 관리자가 아니면 `FORBIDDEN`(403)이다. 관리자 A와 B가 서로를 동시에 해제하면 늦은 쪽은 이미 해제되어 403을 받으므로 관리자가 0명이 되지 않는다. 자기 해제 금지와 함께 "마지막 관리자 해제 금지"를 따로 검사하지 않아도 된다.
- `S6` 바뀐 역할은 바로 반영된다. 관리자 API는 요청마다 DB의 역할을 읽고(`AdminQuestionAuthentication`), 프론트 세션도 요청마다 `/api/v1/members/me`로 역할을 받는다. 일반 회원 때 받은 토큰으로도 지정 직후 관리자 API를 쓰고, 해제하면 가지고 있던 토큰으로도 바로 403이다.
- `S7` [직접] 관리자로 `/admin/admins`에서 회원을 지정·해제하고, 그 회원의 브라우저에서 관리자 메뉴가 생기고 사라지는지 확인한다.

## 정한 것

- 역할과 지정 기록(`admin_granted_at`, `admin_granted_by`)은 `UserPort.changeRole`로만 바꾼다. `UserJpaEntity.apply`는 역할을 건드리지 않고 `role` 열은 `updatable = false`다. 먼저 읽어 둔 회원을 저장해 바뀐 역할을 되돌리지 않기 위해서다. 면접 한도와 같은 방식이고, `User.restore`의 인자를 늘리지 않는다.
- 해제하면 지정 기록을 지운다. 누가 언제 해제했는지는 관리자 이력(계획 4단계)이 남긴다.
- `admin_granted_by`에는 외래 키를 걸지 않는다. 회원은 탈퇴해도 행이 남고, 지정한 관리자가 탈퇴하면 닉네임이 "탈퇴회원"으로 보인다.
- 첫 관리자는 운영 DB에서 SQL로 지정한다([관리자 화면 구성 2단계](../../frontend/admin.md#2-관리자-계정)).

## 범위 밖

- 지정·해제 이력. 관리자 이력(계획 4단계)에서 남긴다.
- 관리자 권한 단계(최고 관리자 등). 모든 관리자는 같은 권한이다.

## 참고

- 운영 DB에는 [admin-roles-postgresql.sql](../../../backend/sql/admin-roles-postgresql.sql)로 열 두 개를 더한다. 모두 NULL 허용이다. 새 DB는 `init-production.sql`이 함께 적용한다.
- 관리자 행 잠금은 엔티티를 고르는 쿼리(`UserJpaRepository.lockAdmins`)에 건다. id만 고르는 쿼리에는 Hibernate가 행 잠금을 걸지 않을 수 있다.
