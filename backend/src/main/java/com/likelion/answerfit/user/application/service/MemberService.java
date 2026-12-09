package com.likelion.answerfit.user.application.service;

import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.out.UserPort;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class MemberService implements MemberUseCase {

    private final UserPort userPort;

    @Override
    public MemberView getMe(Long userId) {
        return findActiveMember(userId).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
    }

    @Override
    public Optional<MemberView> findActiveMember(Long userId) {
        return userPort.findActiveById(userId).map(MemberView::from);
    }
}
