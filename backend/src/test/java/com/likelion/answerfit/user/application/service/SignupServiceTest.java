package com.likelion.answerfit.user.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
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
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.adapter.out.security.BcryptPasswordHashAdapter;
import com.likelion.answerfit.user.application.port.in.SignupCommand;
import com.likelion.answerfit.user.application.port.in.SignupCommand.Consents;
import com.likelion.answerfit.user.application.port.in.SignupCommand.ProfilePhoto;
import com.likelion.answerfit.user.application.port.out.ProfileImagePort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.User;

class SignupServiceTest {
    private static final int FIVE_MIB = 5 * 1024 * 1024;
    private static final Consents CONSENTS = new Consents(true, true, true);

    private final UserPort users = mock(UserPort.class);
    private final ProfileImagePort images = mock(ProfileImagePort.class);
    private final SignupService signup = new SignupService(users, new ProfilePhotoStore(images), new BcryptPasswordHashAdapter());

    private void register(String email, String password, Consents consents, ProfilePhoto photo) {
        signup.register(new SignupCommand(email, password, "재현", consents, photo));
    }

    @Test
    void 이메일을_정규화하고_비밀번호_해시를_저장한다() {
        register(" TEST@example.com ", "password1", CONSENTS, null);

        ArgumentCaptor<User> captured = ArgumentCaptor.forClass(User.class);
        verify(users).save(captured.capture());
        User user = captured.getValue();
        assertThat(user.getEmail()).isEqualTo("test@example.com");
        assertThat(user.getProfileImageKey()).isNull();
        assertThat(new BCryptPasswordEncoder().matches("password1", user.getPasswordHash())).isTrue();
    }

    @Test
    void 필수_동의가_빠지면_저장하기_전에_거절한다() {
        assertThatThrownBy(() -> register("test@example.com", "password1", new Consents(true, true, false), null))
                .isInstanceOfSatisfying(CustomException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.REQUIRED_CONSENT_MISSING));
        verifyNoInteractions(users);
    }

    @Test
    void 대소문자를_무시하고_이메일_중복을_확인한다() {
        when(users.existsByEmail("test@example.com")).thenReturn(true);
        assertThatThrownBy(() -> register("TEST@example.com", "password1", CONSENTS, null))
                .isInstanceOfSatisfying(CustomException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_EMAIL));
    }

    @Test
    void 쓰이는_닉네임이면_거절한다() {
        when(users.existsByNickname("재현")).thenReturn(true);
        assertThatThrownBy(() -> register("test@example.com", "password1", CONSENTS, null))
                .isInstanceOfSatisfying(CustomException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.DUPLICATE_NICKNAME));
        verify(users, never()).save(any());
    }

    @Test
    void 가입_폼의_이메일과_닉네임_확인() {
        when(users.existsByEmail("taken@example.com")).thenReturn(true);
        when(users.existsByNickname("지우")).thenReturn(true);

        assertThat(signup.isEmailAvailable(" taken@example.com ")).isFalse();
        assertThat(signup.isEmailAvailable("new@example.com")).isTrue();
        assertThat(signup.isNicknameAvailable("지우")).isFalse();
        assertThat(signup.isNicknameAvailable("재현")).isTrue();
    }

    @ParameterizedTest
    @MethodSource("passwordsAtLimit")
    void UTF8_72바이트_비밀번호는_저장한다(String password) {
        register("test@example.com", password, CONSENTS, null);

        ArgumentCaptor<User> captured = ArgumentCaptor.forClass(User.class);
        verify(users).save(captured.capture());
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
        register("test@example.com", "password1", CONSENTS, photo(Arrays.copyOf(png(4096, 1), FIVE_MIB)));

        verify(images).save(anyString(), eq("image/png"), any());
        ArgumentCaptor<User> captured = ArgumentCaptor.forClass(User.class);
        verify(users).save(captured.capture());
        assertThat(captured.getValue().getProfileImageKey()).isNotNull();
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

    private void assertRejected(String password, ProfilePhoto photo) {
        assertThatThrownBy(() -> register("test@example.com", password, CONSENTS, photo))
                .isInstanceOfSatisfying(CustomException.class, error ->
                        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_INPUT));
        verify(users, never()).save(any());
        verifyNoInteractions(images);
    }

    private static ProfilePhoto photo(byte[] contents) {
        return new ProfilePhoto(contents);
    }

    private static byte[] png(int width, int height) throws IOException {
        var image = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), "png", image);
        return image.toByteArray();
    }
}
