package com.likelion.answerfit.interview.adapter.in.web;
import java.io.IOException;
import com.likelion.answerfit.interview.application.port.in.InterviewVideoUseCase;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.storage.adapter.in.web.DownloadResponse;
import com.likelion.answerfit.global.common.ApiResponse;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import lombok.RequiredArgsConstructor;
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/interviews/{sessionId}")
public class InterviewVideoController {
    private final InterviewVideoUseCase videos;
    @PutMapping(path = "/questions/{questionId}/video", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Void> upload(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId, @PathVariable long questionId,
            @RequestPart("video") MultipartFile video) throws IOException {
        videos.upload(Long.parseLong(jwt.getSubject()), sessionId, questionId,
            new Upload(video.getOriginalFilename(), video.getContentType(), video.getSize(), video::getInputStream));
        return ApiResponse.ok();
    }

    @PutMapping(path = "/questions/{questionId}/audio", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Void> uploadAudio(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId, @PathVariable long questionId,
            @RequestPart("audio") MultipartFile audio) throws IOException {
        videos.uploadAudio(Long.parseLong(jwt.getSubject()), sessionId, questionId,
            new Upload(audio.getOriginalFilename(), audio.getContentType(), audio.getSize(), audio::getInputStream));
        return ApiResponse.ok();
    }
    @GetMapping("/questions/{questionId}/video")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId,
            @PathVariable long questionId, @RequestParam(defaultValue = "false") boolean download) throws IOException {
        return DownloadResponse.of(videos.download(Long.parseLong(jwt.getSubject()), sessionId, questionId), download);
    }
    @DeleteMapping("/videos")
    public ApiResponse<Void> discard(@AuthenticationPrincipal Jwt jwt, @PathVariable long sessionId) throws IOException {
        videos.discard(Long.parseLong(jwt.getSubject()), sessionId); return ApiResponse.ok();
    }
}
