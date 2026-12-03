package com.likelion.answerfit.user.application.service;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import com.likelion.answerfit.user.domain.model.ProfilePhoto;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.ProfileUseCase;
import com.likelion.answerfit.user.application.port.in.ProfileView;
import com.likelion.answerfit.user.application.port.in.ProfileView.LinkedLogin;
import com.likelion.answerfit.user.application.port.in.UpdateProfileCommand;
import com.likelion.answerfit.user.application.port.out.PasswordHashPort;
import com.likelion.answerfit.user.application.port.out.ProfileImagePort;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;

import lombok.RequiredArgsConstructor;

/** docs/backend/user/profile.md */
@Service
@RequiredArgsConstructor
@Transactional
public class ProfileService implements ProfileUseCase {

    /** 로그인 화면의 소셜 버튼과 같은 순서 */
    private static final List<SocialProvider> LINK_ORDER = List.of(SocialProvider.GOOGLE, SocialProvider.GITHUB, SocialProvider.KAKAO);
    /** BCrypt는 72바이트까지만 쓴다 */
    private static final int MAX_PASSWORD_BYTES = 72;

    private final UserPort userPort;
    private final SocialAccountPort socialAccountPort;
    private final ProfileImagePort profileImagePort;
    private final ProfilePhotoStore profilePhotoStore;
    private final PasswordHashPort passwordHashPort;

    @Override
    @Transactional(readOnly = true)
    public ProfileView getProfile(Long userId) {
        User user = member(userId);
        Map<SocialProvider, SocialAccount> linked = socialAccountPort.findAllByUserId(userId).stream()
                .collect(Collectors.toMap(SocialAccount::getProvider, Function.identity(), (first, second) -> first));
        var links = LINK_ORDER.stream()
                .map(provider -> new LinkedLogin(provider, accountOf(linked.get(provider))))
                .toList();
        return new ProfileView(user.getNickname(), user.getEmail(), user.getPasswordHash() != null, links, ProfilePhoto.versionOf(user.getProfileImageKey()));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProfilePhoto> getPhoto(Long userId) {
        User user = member(userId);
        return Optional.ofNullable(user.getProfileImageKey()).flatMap(profileImagePort::find);
    }

    @Override
    public void updateProfile(Long userId, UpdateProfileCommand command) {
        User user = lockedMember(userId);
        if (!command.nickname().equals(user.getNickname()) && userPort.existsByNickname(command.nickname())) {
            throw new CustomException(ErrorCode.DUPLICATE_NICKNAME);
        }
        user.changeNickname(command.nickname());

        String previousImage = user.getProfileImageKey();
        boolean newPhoto = command.photo() != null && command.photo().length > 0;
        if (newPhoto) {
            user.changeProfileImage(profilePhotoStore.store(command.photo()));
        } else if (command.useDefaultPhoto()) {
            user.changeProfileImage(null);
        }
        // 동시에 같은 닉네임으로 바꾸면 저장소가 DuplicateUserException(DUPLICATE_NICKNAME)을 던진다
        userPort.save(user);
        if (previousImage != null && !previousImage.equals(user.getProfileImageKey())) {
            profileImagePort.delete(previousImage);
        }
    }

    @Override
    public void changePassword(Long userId, String currentPassword, String newPassword) {
        User user = lockedMember(userId);
        if (user.getPasswordHash() == null) {
            throw new CustomException(ErrorCode.PASSWORD_NOT_SET);
        }
        if (!passwordHashPort.matches(currentPassword, user.getPasswordHash())) {
            throw new CustomException(ErrorCode.PASSWORD_MISMATCH);
        }
        if (newPassword.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "비밀번호는 UTF-8 기준 72바이트 이하로 입력해 주세요.");
        }
        if (newPassword.equals(currentPassword)) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "지금과 다른 비밀번호를 입력해 주세요.");
        }
        user.changePassword(passwordHashPort.hash(newPassword));
        userPort.save(user);
    }

    private User lockedMember(Long userId) {
        return userPort.findActiveByIdForUpdate(userId).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
    }

    private User member(Long userId) {
        return userPort.findActiveById(userId).orElseThrow(() -> new CustomException(ErrorCode.UNAUTHORIZED));
    }

    /** 제공자 이메일이 없으면 제공자 이름을 보인다. null이면 연결하지 않은 것이다 */
    private static String accountOf(SocialAccount account) {
        if (account == null) {
            return null;
        }
        String email = account.getProviderEmail();
        return email == null || email.isBlank() ? account.getProvider().getDisplayName() : email;
    }
}
