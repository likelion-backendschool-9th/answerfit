package com.likelion.answerfit.document.adapter.in.web;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import com.likelion.answerfit.document.application.port.in.DocumentFilesUseCase;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.storage.adapter.in.web.DownloadResponse;
import com.likelion.answerfit.global.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartHttpServletRequest;
@RestController
@RequiredArgsConstructor
public class DocumentFilesController {
    private final DocumentFilesUseCase files;
    public record Input(String title, String type, String source, String text, String url, String filePart) {}
    public record Registration(String name, LocalDate interviewDate, List<Input> documents) {}
    public record Created(String id) {}
    @PostMapping(path = "/api/v1/document-groups", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Created> register(@AuthenticationPrincipal Jwt jwt, @RequestPart("request") Registration body, MultipartHttpServletRequest request) throws IOException {
        var inputs = body.documents() == null ? null : body.documents().stream().map(input -> {
            if (input == null) return (DocumentFilesUseCase.Input)null;
            var part = input.filePart() == null ? null : request.getFile(input.filePart());
            var upload = part == null ? null : new Upload(part.getOriginalFilename(), part.getContentType(), part.getSize(), part::getInputStream);
            return new DocumentFilesUseCase.Input(input.title(), input.type(), input.source(), input.text(), input.url(), upload);
        }).toList();
        return ApiResponse.ok(new Created(Long.toString(files.register(Long.parseLong(jwt.getSubject()), body.name(), body.interviewDate(), inputs))));
    }
    @GetMapping("/api/v1/documents/{id}/download")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) throws IOException {
        return DownloadResponse.of(files.download(Long.parseLong(jwt.getSubject()), id), true);
    }
}
