# 관리자 메시지와 오류 알림

관리자가 알림함으로 한 줄 메시지를 보내고, 새 오류가 생기면 관리자에게 알린다. 화면은 [관리자 화면 7단계](../../frontend/admin.md#7-메시지와-오류-알림)에 있다.

## 관리자 메시지

- 받는 사람은 둘이다. 회원 전체(공지처럼 한 건을 공유하는 알림)와 관리자 한 명(그 관리자의 개인 알림)이다. 회원 한 명이나 일부를 고르는 기능은 두지 않는다.
- 글은 줄바꿈 없이 앞뒤 공백을 뺀 1~200자다. 알림 한 줄에 들어가게 하려는 것이고, 링크나 이동할 곳은 없다. 알림 API의 `href`가 `null`이며, 화면은 누르면 읽음만 표시한다.
- 관리자에게 보낸 것은 알림에 "보낸 관리자 닉네임: 글"로 보인다. 회원 전체에게 보낸 것은 글만 보인다.
- 받는 관리자는 활동 중인 관리자여야 하고 자기 자신이면 안 된다. 관리자가 아니면 409(`NOT_ADMIN`), 자기 자신이면 400이다.
- 보낸 글은 고치거나 지우지 않는다. 메시지 저장, 알림 이벤트, 관리자 이력(`MESSAGE_SEND_ALL`·`MESSAGE_SEND_ADMIN`)이 한 트랜잭션이다.
- 알림 문장은 알림 워커가 저장할 때 `admin_messages`에서 읽는다. 알림 이벤트(outbox)에는 문장 칸이 없어서다.

| 요청 | 설명 |
| --- | --- |
| `GET /api/v1/admin/messages` | 회원 전체에게 보낸 최근 20건, 최신순. `{ id, sender, content, sentAt }` |
| `POST /api/v1/admin/messages` | `{ content }`. 회원 전체에게 보낸다 |
| `POST /api/v1/admin/admins/{id}/messages` | `{ content }`. 관리자 한 명에게 보낸다 |

`admin_messages`: `id`, `sender_id`, `recipient_id`(null이면 회원 전체), `content`(200자), `sent_at`. 운영 DB는 [admin-messages-postgresql.sql](../../../backend/sql/admin-messages-postgresql.sql)로 만든다. 이 파일은 `notifications`의 "받는 사람이 없으면 공지" 조건도 관리자 메시지를 빼도록 바꾼다.

## 오류 알림

- 오류 로그에 ERROR가 저장되면 활동 중인 관리자마다 개인 알림(`ERROR_LOGGED`)을 쌓는다. 문장은 "새 오류가 생겼어요. 오류 로그를 확인해 주세요."이고 누르면 `/admin/error-logs`로 간다. WARN은 알리지 않는다.
- 한 시간(UTC 기준 정시부터)에 한 번까지다. 서버 메모리에 마지막으로 알린 시를 두고, 이벤트 키 `ERROR_LOGGED:<epoch 시간>`이 같아 서버를 다시 켜도 같은 시에는 한 번만 들어간다.
- 알리지 못하면 로그는 그대로 저장하고 경고만 남긴다. 같은 시의 다음 ERROR에서 다시 알린다.
