package com.likelion.answerfit.user.adapter.in.web;

import java.io.IOException;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.SignupCommand;
import com.likelion.answerfit.user.application.port.in.SignupCommand.Consents;
import com.likelion.answerfit.user.application.port.in.SignupCommand.ProfilePhoto;
import com.likelion.answerfit.user.application.port.in.SignupUseCase;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class LocalSignupController {

    private final SignupUseCase signupUseCase;

    @GetMapping("/email-availability")
    public ApiResponse<EmailAvailability> checkEmail(
            @RequestParam @NotBlank(message = "이메일을 입력해 주세요.")
            @Email(message = "이메일 형식이 올바르지 않습니다.")
            @Size(max = 254, message = "이메일은 254자 이하로 입력해 주세요.") String email) {
        return ApiResponse.ok(new EmailAvailability(signupUseCase.isEmailAvailable(email)));
    }

    @PostMapping(path = "/signup", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Void> register(@Valid @ModelAttribute SignupForm form) {
        signupUseCase.register(form.toCommand());
        return ApiResponse.ok();
    }

    public record EmailAvailability(boolean available) {}

    public record SignupForm(
            @NotBlank(message = "이메일을 입력해 주세요.")
            @Email(message = "이메일 형식이 올바르지 않습니다.")
            @Size(max = 254, message = "이메일은 254자 이하로 입력해 주세요.") String email,
            @NotBlank(message = "비밀번호를 입력해 주세요.")
            @Pattern(regexp = "(?s)(?=.*[A-Za-z])(?=.*[0-9]).{8,72}",
                    message = "비밀번호는 영문과 숫자를 포함해 8~72자로 입력해 주세요.") String password,
            @NotBlank(message = "닉네임을 입력해 주세요.")
            @Pattern(regexp = "[가-힣A-Za-z0-9]{2,12}",
                    message = "닉네임은 한글, 영문, 숫자 2~12자로 입력해 주세요.") String nickname,
            Boolean termsOfService, Boolean privacyCollection, Boolean interviewRecording, MultipartFile photo
    ) {

        SignupCommand toCommand() {
            Consents consents = new Consents(Boolean.TRUE.equals(termsOfService), Boolean.TRUE.equals(privacyCollection),
                    Boolean.TRUE.equals(interviewRecording));
            return new SignupCommand(email, password, nickname, consents, photoOf(photo));
        }

        private static ProfilePhoto photoOf(MultipartFile photo) {
            if (photo == null || photo.isEmpty()) {
                return null;
            }
            try {
                return new ProfilePhoto(photo.getBytes());
            } catch (IOException exception) {
                throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진을 읽을 수 없습니다.");
            }
        }
    }
}
