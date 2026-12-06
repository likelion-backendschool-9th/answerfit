package com.likelion.answerfit.notification.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.likelion.answerfit.notification.application.port.in.AdminMessageUseCase.Sent;

public interface AdminMessageStore {

    /** recipientId가 null이면 회원 전체에게 보낸 것이다. 새 ID를 돌려준다 */
    long save(long senderId, Long recipientId, String content, Instant at);

    List<Sent> recentBroadcasts(int limit);

    /** 활동 중인 관리자면 닉네임을 돌려준다 */
    Optional<String> activeAdminNickname(long memberId);
}
