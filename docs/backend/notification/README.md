# 알림

| 이슈 | 내용 | 백엔드 문서 | 화면 문서 |
| --- | --- | --- | --- |
| [#44](https://github.com/likelion-backendschool-9th/answerfit/issues/44) | 인앱 알림 저장·실시간 수신·읽음 처리와 이벤트 연동 | [백엔드 청사진과 TODO](in-app-notification.md) | [헤더 알림 드롭다운](../../frontend/notification/dropdown.md) |
| [#175](https://github.com/likelion-backendschool-9th/answerfit/issues/175) | 관리자 메시지(회원 전체·관리자 한 명)와 오류 알림 | [관리자 메시지와 오류 알림](admin-message.md) | [관리자 화면 7단계](../../frontend/admin.md#7-메시지와-오류-알림) |

## 범위와 결정

- 시연 모드는 방문자 저장소를 사용한다. API 모드는 회원별 알림 목록·읽음과 SSE를 사용하고, 재접속할 때 PostgreSQL에 저장된 알림을 다시 조회한다. (#44, 2026-11-30)
- 개인 알림과 공용 공지를 한 목록에서 조회한다. 공지는 한 건을 공유하고 읽음 기록은 회원별로 저장한다. 보관 기간은 발생 시각부터 90일이고, 목록은 기본 20건·최대 50건이다. (#44, 2026-11-30)
- 관리자에게 AI 제공자 크레딧·한도 소진을 알린다(`AI_QUOTA_EXHAUSTED`, [#125](../aitoken/quota-alert.md)). 받는 사람마다 개인 알림으로 저장한다. (#125, 2026-12-02)
- 관리자가 회원 전체나 다른 관리자 한 명에게 한 줄 메시지를 보낸다(`ADMIN_MESSAGE`). 이동할 곳이 없어 `href`가 `null`이다. 새 ERROR 로그는 관리자에게 한 시간에 한 번까지 알린다(`ERROR_LOGGED`). [관리자 메시지와 오류 알림](admin-message.md) (#175, 2026-12-05)

## 정할 것

- 영상 스토리지 삭제 완료와 면접 AI 결과 저장을 확정하는 시점에 알림을 발행한다. 연동에 필요한 생산자 계약은 [면접 이벤트 연동](in-app-notification.md#면접-이벤트-연동)을 따른다.
