package com.likelion.answerfit.interview.adapter.in.web;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.QuestionView;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Setup;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Section;
import com.likelion.answerfit.interview.entity.CompanyType;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.RunMode;
import com.likelion.answerfit.interview.entity.SpeechRate;
import com.likelion.answerfit.interview.entity.SpeechVoice;

import lombok.RequiredArgsConstructor;

/** 프론트 features/interview/api.ts의 계약을 따른다. 회원 ID는 토큰의 subject다 */
@RestController
@RequestMapping("/api/v1/interviews")
@RequiredArgsConstructor
public class InterviewProgressController {

    private static final MediaType AUDIO_MPEG = MediaType.parseMediaType("audio/mpeg");

    private final InterviewProgressUseCase interviews;

    /** 값은 프론트 형식(소문자)이다. */
    /**
     * sections가 없으면 type·count 하나로 만든다. voice(male·female)와 speed(slow·normal·fast)는 비우면 남성·보통이다.
     * coreValues는 인성 면접에서 직접 입력한 회사 핵심가치다.
     */
    public record SetupRequest(String company, String mode, String type, Integer count, List<SectionRequest> sections,
                               String groupId, LocalDate deleteAfter, String voice, String speed, List<String> coreValues) {}

    public record SectionRequest(String type, Integer count) {}

    public record SectionResponse(String type, int count) {}

    /** gazeScore는 브라우저가 잰 정면 응시 점수(0~100)이고, 재지 못했으면 null이다(#92) */
    public record AnswerRequest(Integer seconds, String transcript, Integer gazeScore) {}

    public record QuestionResponse(String id, String type, String category, String text, String hint) {
        static QuestionResponse of(QuestionView view) {
            return view == null ? null : new QuestionResponse(String.valueOf(view.id()), lower(view.type()), view.category(),
                    view.text(), view.hint());
        }
    }

    public record InterviewResponse(String id, String mode, String type, List<SectionResponse> sections,
                                    List<QuestionResponse> questions) {}

    public record Created(String id) {}

    public record AnswerResponse(QuestionResponse followUp) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Created> create(@AuthenticationPrincipal Jwt jwt, @RequestBody SetupRequest request) {
        var sections = request.sections() == null ? List.of(new SectionRequest(request.type(), request.count())) : request.sections();
        var setup = new Setup(parse(CompanyType.class, request.company()), parse(RunMode.class, request.mode()),
                sections.stream().map(section -> new Section(parse(InterviewType.class, section == null ? null : section.type()),
                        section == null || section.count() == null ? 0 : section.count())).toList(),
                request.groupId() == null ? null : id(request.groupId()), request.deleteAfter(),
                voice(request.voice()), rate(request.speed()), request.coreValues());
        return ApiResponse.ok(new Created(String.valueOf(interviews.create(member(jwt), setup))));
    }

    @GetMapping("/{sessionId}")
    public ApiResponse<InterviewResponse> get(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId) {
        var view = interviews.get(member(jwt), sessionId);
        if (view == null) throw new CustomException(ErrorCode.API_NOT_FOUND, "면접을 찾지 못했어요.");
        return ApiResponse.ok(new InterviewResponse(String.valueOf(view.id()), lower(view.mode()), lower(view.type()),
                view.sections().stream().map(section -> new SectionResponse(lower(section.type()), section.count())).toList(),
                view.questions().stream().map(QuestionResponse::of).toList()));
    }

    @PostMapping("/{sessionId}/questions/{questionId}/answer")
    public ApiResponse<AnswerResponse> answer(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId,
            @PathVariable long questionId, @RequestBody AnswerRequest request) {
        if (request.seconds() == null) throw new CustomException(ErrorCode.INVALID_INPUT, "답변 시간이 필요해요.");
        var followUp = interviews.answer(member(jwt), sessionId, questionId, request.seconds(), request.transcript(),
                request.gazeScore());
        return ApiResponse.ok(new AnswerResponse(QuestionResponse.of(followUp)));
    }

    @GetMapping("/{sessionId}/questions/{questionId}/speech")
    public ResponseEntity<byte[]> speech(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId,
            @PathVariable long questionId) {
        return audio(interviews.speech(member(jwt), sessionId, questionId));
    }

    @GetMapping("/speech-sample")
    public ResponseEntity<byte[]> sampleSpeech(@AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String voice, @RequestParam(required = false) String speed) {
        return audio(interviews.sampleSpeech(member(jwt), voice(voice), rate(speed)));
    }

    private static SpeechVoice voice(String value) {
        return value == null ? SpeechVoice.MALE : parse(SpeechVoice.class, value);
    }

    private static SpeechRate rate(String value) {
        return value == null ? SpeechRate.NORMAL : parse(SpeechRate.class, value);
    }

    private static ResponseEntity<byte[]> audio(byte[] audio) {
        // 질문 문장은 바뀌지 않으므로 같은 면접 안에서 다시 들을 때 브라우저가 다시 받지 않게 한다.
        return ResponseEntity.ok().contentType(AUDIO_MPEG).cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .body(audio);
    }

    @PostMapping("/{sessionId}/finish")
    public ApiResponse<Void> finish(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId) {
        interviews.finish(member(jwt), sessionId);
        return ApiResponse.ok();
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        if (value == null) return null;
        try {
            return Enum.valueOf(type, value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException unknown) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "면접 설정 값이 올바르지 않아요.");
        }
    }

    private static long id(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException invalid) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "서류 그룹을 찾지 못했어요.");
        }
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }

    private static long member(Jwt jwt) {
        return Long.parseLong(jwt.getSubject());
    }
}
