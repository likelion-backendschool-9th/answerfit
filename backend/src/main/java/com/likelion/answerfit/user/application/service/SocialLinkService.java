package com.likelion.answerfit.user.application.service;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.application.port.in.SocialLinkUseCase;
import com.likelion.answerfit.user.application.port.in.SocialSignupCommand;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class SocialLinkService implements SocialLinkUseCase {
    private final UserPort users;
    private final SocialAccountPort accounts;

    private User member(long id) {
        var user =
                users.findActiveByIdForUpdate(id)
                        .orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
        if (user.getStatus() == UserStatus.SUSPENDED)
            throw new CustomException(ErrorCode.SUSPENDED);
        return user;
    }

    public void link(long memberId, SocialSignupCommand account) {
        member(memberId);
        if (!account.emailVerified() || account.email() == null || account.email().isBlank())
            throw new CustomException(ErrorCode.EMAIL_NOT_VERIFIED);
        var existing =
                accounts.findByProviderAndProviderUserId(
                        account.provider(), account.providerUserId());
        if (existing.isPresent()) {
            if (existing.get().getUserId().equals(memberId)) return;
            throw new CustomException(ErrorCode.FORBIDDEN, "이미 다른 회원에게 연결된 계정이에요.");
        }
        if (accounts.findAllByUserId(memberId).stream()
                .anyMatch(a -> a.getProvider() == account.provider()))
            throw new CustomException(
                    ErrorCode.FORBIDDEN, "이미 연결된 로그인 방식이에요. 연결을 해제한 뒤 다시 시도해 주세요.");
        try {
            accounts.save(
                    SocialAccount.link(
                            memberId,
                            account.provider(),
                            account.providerUserId(),
                            account.email()));
        } catch (DuplicateUserException conflict) {
            throw new CustomException(ErrorCode.FORBIDDEN, "이미 다른 회원에게 연결된 계정이에요.");
        }
    }

    public void unlink(long memberId, SocialProvider provider) {
        var user = member(memberId);
        var linked = accounts.findAllByUserId(memberId);
        if (linked.stream().noneMatch(a -> a.getProvider() == provider)) return;
        if (user.getPasswordHash() == null && linked.size() <= 1)
            throw new CustomException(ErrorCode.FORBIDDEN, "마지막 로그인 방식은 해제할 수 없어요.");
        accounts.deleteByUserIdAndProvider(memberId, provider);
    }
}
