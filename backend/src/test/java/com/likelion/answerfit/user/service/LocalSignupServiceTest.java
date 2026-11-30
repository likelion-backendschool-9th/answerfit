package com.likelion.answerfit.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.entity.User;
import com.likelion.answerfit.user.entity.UserProfileImage;
import com.likelion.answerfit.user.repository.UserProfileImageRepository;
import com.likelion.answerfit.user.repository.UserRepository;
import com.likelion.answerfit.user.service.LocalSignupService.RequiredConsents;

class LocalSignupServiceTest {
    private static final int FIVE_MIB = 5 * 1024 * 1024;
    private static final RequiredConsents CONSENTS = new RequiredConsents(true, true, true);

    private final UserRepository users = mock(UserRepository.class);
    private final UserProfileImageRepository images = mock(UserProfileImageRepository.class);
    private final LocalSignupService signup = new LocalSignupService(users, images);

    @Test
    void 이메일을_정규화하고_비밀번호_해시를_저장한다() {
        signup.register(" TEST@example.com ", "password1", "재현", new RequiredConsents(true, true, true), null);

        ArgumentCaptor<User> captured = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(captured.capture());
        User user = captured.getValue();
        assertThat(user.getEmail()).isEqualTo("test@example.com");
        assertThat(user.getProfileImageKey()).isNull();
        assertThat(new BCryptPasswordEncoder().matches("password1", user.getPasswordHash())).isTrue();
    }

    @Test
    void 필수_동의가_빠지면_저장하기_전에_거절한다() {
        assertThatThrownBy(() -> signup.register("test@example.com", "password1", "재현",
                new RequiredConsents(true, true, false), null))
                .isInstanceOfSatisfying(CustomException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.REQUIRED_CONSENT_MISSING));
        verifyNoInteractions(users);
    }

    @Test
    void 대소문자를_무시하고_이메일_중복을_확인한다() {
        when(users.existsByEmailIgnoreCase("test@example.com")).thenReturn(true);
        assertThatThrownBy(() -> signup.register("TEST@example.com", "password1", "재현",
                new RequiredConsents(true, true, true), null))
                .isInstanceOfSatisfying(CustomException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_EMAIL));
    }

    @ParameterizedTest
    @MethodSource("passwordsAtLimit")
    void UTF8_72바이트_비밀번호는_저장한다(String password) {
        signup.register("test@example.com", password, "재현", CONSENTS, null);

        ArgumentCaptor<User> captured = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(captured.capture());
        assertThat(new BCryptPasswordEncoder().matches(password, captured.getValue().getPasswordHash())).isTrue();
    }

    @ParameterizedTest
    @MethodSource("passwordsAtLimit")
    void UTF8_73바이트_비밀번호는_회원과_사진을_저장하지_않는다(String password) throws IOException {
        assertRejected(password + "a", photo(png(1, 1)));
    }

    @Test
    void 정확히_5MiB인_사진은_저장한다() throws IOException {
        // 정상 PNG 뒤를 채워 픽셀 유효성과 업로드 크기를 독립적으로 검증한다.
        signup.register("test@example.com", "password1", "재현", CONSENTS,
                photo(Arrays.copyOf(png(4096, 1), FIVE_MIB)));

        verify(images).save(any(UserProfileImage.class));
        verify(users).saveAndFlush(any(User.class));
    }

    @Test
    void 사진이_5MiB를_한_바이트_넘은_사진은_회원과_사진을_저장하지_않는다() throws IOException {
        assertRejected("password1", photo(Arrays.copyOf(png(1, 1), FIVE_MIB + 1)));
    }

    @Test
    void IHDR만_있는_PNG는_회원과_사진을_저장하지_않는다() throws IOException {
        assertRejected("password1", photo(Arrays.copyOf(png(1, 1), 33)));
    }

    @Test
    void 한_변이_4096픽셀을_넘은_PNG는_회원과_사진을_저장하지_않는다() throws IOException {
        assertRejected("password1", photo(png(4097, 1)));
    }

    private static Stream<String> passwordsAtLimit() {
        return Stream.of("a1" + "a".repeat(70), "a1" + "한".repeat(23) + "a");
    }

    private void assertRejected(String password, MockMultipartFile photo) {
        assertThatThrownBy(() -> signup.register("test@example.com", password, "재현", CONSENTS, photo))
                .isInstanceOfSatisfying(CustomException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        verify(users, never()).saveAndFlush(any(User.class));
        verifyNoInteractions(images);
    }

    private static MockMultipartFile photo(byte[] contents) {
        return new MockMultipartFile("photo", "profile.png", "image/png", contents);
    }

    private static byte[] png(int width, int height) throws IOException {
        var image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", image);
        return image.toByteArray();
    }
}
