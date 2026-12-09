package com.likelion.answerfit.user.adapter.in.web;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

import org.springframework.http.MediaType;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.ProfileUseCase;
import com.likelion.answerfit.user.application.port.in.ProfileView;
import com.likelion.answerfit.user.application.port.in.UpdateProfileCommand;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;

/** 계정 설정. docs/backend/user/profile.md */
@RestController
@RequestMapping("/api/v1/members/me")
@RequiredArgsConstructor
public class ProfileController {

    private final ProfileUseCase profileUseCase;

    @GetMapping("/profile")
    public ApiResponse<ProfileResponse> profile(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(ProfileResponse.from(profileUseCase.getProfile(userId(jwt))));
    }

    @GetMapping("/profile/photo")
    public ResponseEntity<byte[]> photo(@AuthenticationPrincipal Jwt jwt, @RequestParam(required = false) String v) {
        var headers = new HttpHeaders();
        headers.setCacheControl(CacheControl.noStore().cachePrivate());
        headers.set("X-Content-Type-Options", "nosniff");
        var photo = profileUseCase.getPhoto(userId(jwt));
        if (photo.isEmpty()) return new ResponseEntity<>(headers, HttpStatus.NO_CONTENT);
        if (photo.get().version().equals(v)) {
            headers.setCacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate().immutable());
        }
        headers.setContentType(MediaType.parseMediaType(photo.get().mediaType()));
        return new ResponseEntity<>(photo.get().contents(), headers, HttpStatus.OK);
    }

    @PutMapping(path = "/profile", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Void> updateProfile(@AuthenticationPrincipal Jwt jwt, @Valid @ModelAttribute ProfileForm form) {
        profileUseCase.updateProfile(userId(jwt), form.toCommand());
        return ApiResponse.ok();
    }

    @PutMapping("/password")
    public ApiResponse<Void> changePassword(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PasswordRequest request) {
        profileUseCase.changePassword(userId(jwt), request.current(), request.next());
        return ApiResponse.ok();
    }

    private static Long userId(Jwt jwt) {
        return Long.valueOf(jwt.getSubject());
    }

    /** provider는 kakao·google·github, label은 화면에 쓰는 이름 */
    public record ProfileResponse(String nickname, String email, boolean hasPassword, List<Link> links, String photoVersion) {

        public record Link(String provider, String label, String account) {
        }

        static ProfileResponse from(ProfileView view) {
            return new ProfileResponse(view.nickname(), view.email(), view.hasPassword(), view.links().stream()
                    .map(link -> new Link(link.provider().name().toLowerCase(Locale.ROOT), link.provider().getDisplayName(),
                            link.account()))
                    .toList(), view.photoVersion());
        }
    }

    public record ProfileForm(
            @NotBlank(message = "닉네임을 입력해 주세요.")
            @Pattern(regexp = "[가-힣A-Za-z0-9]{2,12}",
                    message = "닉네임은 한글, 영문, 숫자 2~12자로 입력해 주세요.") String nickname,
            MultipartFile photo, Boolean useDefaultPhoto
    ) {

        UpdateProfileCommand toCommand() {
            return new UpdateProfileCommand(nickname, bytesOf(photo), Boolean.TRUE.equals(useDefaultPhoto));
        }

        private static byte[] bytesOf(MultipartFile photo) {
            if (photo == null || photo.isEmpty()) {
                return null;
            }
            try {
                return photo.getBytes();
            } catch (IOException exception) {
                throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진을 읽을 수 없습니다.");
            }
        }
    }

    public record PasswordRequest(
            @NotBlank(message = "현재 비밀번호를 입력해 주세요.") String current,
            @NotBlank(message = "새 비밀번호를 입력해 주세요.")
            @Pattern(regexp = "(?s)(?=.*[A-Za-z])(?=.*[0-9]).{8,72}",
                    message = "비밀번호는 영문과 숫자를 포함해 8~72자로 입력해 주세요.") String next
    ) {
    }
}
