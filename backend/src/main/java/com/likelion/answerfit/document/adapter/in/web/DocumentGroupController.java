package com.likelion.answerfit.document.adapter.in.web;

import com.likelion.answerfit.document.application.port.in.DocumentGroupUseCase;
import com.likelion.answerfit.document.domain.model.DocumentGroupView;
import com.likelion.answerfit.global.common.ApiResponse;

import lombok.RequiredArgsConstructor;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/document-groups")
public class DocumentGroupController {
    private final DocumentGroupUseCase groups;

    public record Rename(String name) {}

    @GetMapping
    public ApiResponse<List<DocumentGroupView>> list(@AuthenticationPrincipal Jwt jwt) {
        return ApiResponse.ok(groups.list(Long.parseLong(jwt.getSubject())));
    }

    @PostMapping("/{id}/name")
    public ApiResponse<Void> rename(
            @AuthenticationPrincipal Jwt jwt, @PathVariable long id, @RequestBody Rename body) {
        groups.rename(Long.parseLong(jwt.getSubject()), id, body.name());
        return ApiResponse.ok();
    }

    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        groups.delete(Long.parseLong(jwt.getSubject()), id);
        return ApiResponse.ok();
    }
}
