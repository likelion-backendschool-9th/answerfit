package com.likelion.answerfit.user.application.service;

import org.springframework.stereotype.Service;

import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.application.port.in.SocialMemberUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;

import lombok.RequiredArgsConstructor;

/**
 * 트랜잭션을 걸지 않는다. 유일 조건에 걸린 트랜잭션은 되돌려야 하므로, 다시 할 때는 SocialMemberWriter의 새 트랜잭션으로 한다
 */
@Service
@RequiredArgsConstructor
public class SocialMemberService implements SocialMemberUseCase {

    private final SocialMemberWriter writer;

    @Override
    public MemberView findOrSignUp(SocialSignupCommand command) {
        try {
            return MemberView.from(writer.findOrSignUp(command));
        } catch (DuplicateUserException e) {
            // 같은 소셜 계정이나 같은 닉네임으로 동시에 가입했다. 먼저 만든 회원을 찾거나 다른 닉네임을 고른다
            return MemberView.from(writer.findOrSignUp(command));
        }
    }
}
