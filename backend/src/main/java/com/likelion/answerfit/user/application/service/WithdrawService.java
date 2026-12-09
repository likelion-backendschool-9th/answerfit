package com.likelion.answerfit.user.application.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.WithdrawUseCase;
import com.likelion.answerfit.user.application.port.out.ProfileImagePort;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional
public class WithdrawService implements WithdrawUseCase {

    private final UserPort userPort;
    private final SocialAccountPort socialAccountPort;
    private final ProfileImagePort profileImagePort;

    @Override
    public void withdraw(Long userId) {
        User user = userPort.findActiveByIdForUpdate(userId).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        String profileImageKey = user.getProfileImageKey();

        user.withdraw();
        socialAccountPort.deleteAllByUserId(userId);
        userPort.save(user);
        if (profileImageKey != null) {
            profileImagePort.delete(profileImageKey);
        }
    }
}
