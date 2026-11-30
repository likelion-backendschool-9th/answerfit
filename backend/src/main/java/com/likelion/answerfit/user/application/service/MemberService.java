package com.likelion.answerfit.user.application.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService implements MemberUseCase {

    private final UserPort userPort;

    @Override
    public User getMe(Long userId) {
        return userPort.findActiveById(userId).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
    }

    @Override
    public Optional<User> findActiveMember(Long userId) {
        return userPort.findActiveById(userId);
    }
}
