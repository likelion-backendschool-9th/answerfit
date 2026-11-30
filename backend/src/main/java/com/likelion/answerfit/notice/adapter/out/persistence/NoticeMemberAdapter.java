package com.likelion.answerfit.notice.adapter.out.persistence;

import com.likelion.answerfit.notice.application.port.out.NoticeMemberPort;
import com.likelion.answerfit.user.entity.Role;
import com.likelion.answerfit.user.entity.User;
import com.likelion.answerfit.user.entity.UserStatus;
import com.likelion.answerfit.user.repository.UserRepository;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class NoticeMemberAdapter implements NoticeMemberPort {
    private final UserRepository users;

    public Optional<Member> find(long id) {
        return users.findActiveById(id).map(user -> new Member(user.getId(), user.getNickname(),
                user.getStatus() == UserStatus.ACTIVE, user.getRole() == Role.ADMIN));
    }

    public Map<Long, String> names(List<Long> ids) {
        return users.findAllById(ids).stream().collect(Collectors.toMap(User::getId, User::getNickname));
    }
}
