package com.likelion.answerfit.user.application.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.SignupCommand;
import com.likelion.answerfit.user.application.port.in.SignupCommand.ProfilePhoto;
import com.likelion.answerfit.user.application.port.in.SignupUseCase;
import com.likelion.answerfit.user.application.port.out.PasswordHashPort;
import com.likelion.answerfit.user.application.port.out.ProfileImagePort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

/** docs/backend/user/README.md */
@Service
@RequiredArgsConstructor
public class SignupService implements SignupUseCase {

    private static final int MAX_PHOTO_BYTES = 5 * 1024 * 1024;
    private static final int MAX_PHOTO_DIMENSION = 4096;
    /** BCrypt는 72바이트까지만 쓴다 */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserPort userPort;
    private final ProfileImagePort profileImagePort;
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
            user.changeProfileImage(storePhoto(photo.contents()));
        }
        // 동시에 같은 이메일·닉네임으로 가입하면 저장소가 DuplicateUserException을 던진다
        userPort.save(user);
    }

    /** JPG·PNG만, 5MB·4096픽셀 이하, 픽셀까지 읽히는 사진만 받는다 */
    private String storePhoto(byte[] contents) {
        if (contents.length > MAX_PHOTO_BYTES) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진은 5MB 이하로 올려 주세요.");
        }
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(contents))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new CustomException(ErrorCode.INVALID_INPUT, "JPG 또는 PNG 사진을 올려 주세요.");
            }
            var reader = readers.next();
            String format;
            try {
                format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!"jpeg".equals(format) && !"png".equals(format)) {
                    throw new CustomException(ErrorCode.INVALID_INPUT, "JPG 또는 PNG 사진을 올려 주세요.");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_PHOTO_DIMENSION || height > MAX_PHOTO_DIMENSION) {
                    throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진은 가로와 세로 각각 4096픽셀 이하로 올려 주세요.");
                }
                reader.addIIOReadWarningListener((source, warning) -> {
                    throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진을 읽을 수 없습니다.");
                });
                reader.read(0);
            } finally {
                reader.dispose();
            }
            String key = UUID.randomUUID().toString();
            profileImagePort.save(key, "image/" + format, contents);
            return key;
        } catch (IOException exception) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진을 읽을 수 없습니다.");
        }
    }
}
