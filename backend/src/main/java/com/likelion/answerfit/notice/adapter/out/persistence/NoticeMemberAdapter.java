package com.likelion.answerfit.notice.adapter.out.persistence;

import com.likelion.answerfit.notice.application.port.out.NoticeMemberPort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.UserStatus;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NoticeMemberAdapter implements NoticeMemberPort {
    private final MemberUseCase users;

    public Optional<Member> find(long id) {
        return users.findActiveMember(id).map(user -> new Member(user.id(), user.nickname(),
                user.status() == UserStatus.ACTIVE, user.role() == Role.ADMIN));
    }

    public Map<Long, String> names(List<Long> ids) {
        return ids.stream().map(users::findActiveMember).flatMap(Optional::stream)
                .collect(Collectors.toMap(user -> user.id(), user -> user.nickname()));
    }
}
