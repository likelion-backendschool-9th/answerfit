package com.likelion.answerfit.auth.application.service;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import com.likelion.answerfit.auth.application.port.in.DevAdminLoginUseCase;
import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.application.port.in.DevAdminUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;

import lombok.RequiredArgsConstructor;

/** 운영 배포 전 삭제 (#69) */
@ConditionalOnProperty(name = "answerfit.dev-admin.enabled", havingValue = "true")
@Service
@RequiredArgsConstructor
public class DevAdminLoginService implements DevAdminLoginUseCase {

    private final DevAdminUseCase devAdminUseCase;
    private final AccessTokenPort accessTokenPort;

    @Override
    public String login() {
        MemberView admin = devAdminUseCase.findOrCreateDevAdmin();
        SuspendedMembers.reject(admin);
        return accessTokenPort.issue(admin.id(), admin.role());
    }
}
