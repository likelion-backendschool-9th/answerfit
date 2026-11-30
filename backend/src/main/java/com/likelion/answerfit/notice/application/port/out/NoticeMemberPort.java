package com.likelion.answerfit.notice.application.port.out;

import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface NoticeMemberPort {
    record Member(long id, String nickname, boolean active, boolean admin) {}
    Optional<Member> find(long id);
    Map<Long, String> names(List<Long> ids);
}
