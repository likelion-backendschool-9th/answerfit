package com.likelion.answerfit.user.application.service;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.SignupCommand;
import com.likelion.answerfit.user.application.port.in.SignupCommand.ProfilePhoto;
import com.likelion.answerfit.user.application.port.in.SignupUseCase;
import com.likelion.answerfit.user.application.port.out.PasswordHashPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

/** docs/backend/user/README.md */
@Service
@RequiredArgsConstructor
public class SignupService implements SignupUseCase {

    /** BCrypt는 72바이트까지만 쓴다 */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserPort userPort;
    private final ProfilePhotoStore profilePhotoStore;
    private final PasswordHashPort passwordHashPort;

    @Override
    @Transactional(readOnly = true)
    public boolean isEmailAvailable(String email) {
        return !userPort.existsByEmail(email.strip());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isNicknameAvailable(String nickname) {
        return !userPort.existsByNickname(nickname);
    }

    @Override
    @Transactional
    public void register(SignupCommand command) {
        if (command.consents() == null || !command.consents().allAgreed()) {
            throw new CustomException(ErrorCode.REQUIRED_CONSENT_MISSING);
        }
        if (command.password().getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new CustomException(ErrorCode.INVALID_INPUT);
        }
        String email = command.email().strip().toLowerCase(Locale.ROOT);
        if (userPort.existsByEmail(email)) {
            throw new CustomException(ErrorCode.DUPLICATE_EMAIL);
        }
        if (userPort.existsByNickname(command.nickname())) {
            throw new CustomException(ErrorCode.DUPLICATE_NICKNAME);
        }
        User user = User.createLocal(email, passwordHashPort.hash(command.password()), command.nickname());
        ProfilePhoto photo = command.photo();
        if (photo != null && photo.contents() != null && photo.contents().length > 0) {
            user.changeProfileImage(profilePhotoStore.store(photo.contents()));
        }
        // 동시에 같은 이메일·닉네임으로 가입하면 저장소가 DuplicateUserException을 던진다
        userPort.save(user);
    }
}
