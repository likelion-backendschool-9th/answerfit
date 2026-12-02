package com.likelion.answerfit.auth.application.service;

import org.springframework.stereotype.Service;

import com.likelion.answerfit.auth.application.port.in.LocalLoginUseCase;
import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.in.LocalMemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;

import lombok.RequiredArgsConstructor;

/** docs/backend/user/local-login.md */
@Service
@RequiredArgsConstructor
public class LocalLoginService implements LocalLoginUseCase {

    private final LocalMemberUseCase localMemberUseCase;
    private final AccessTokenPort accessTokenPort;

    @Override
    public String login(String email, String password) {
        MemberView member = localMemberUseCase.authenticate(email, password);
        SuspendedMembers.reject(member);
        return accessTokenPort.issue(member.id(), member.role());
    }
}
