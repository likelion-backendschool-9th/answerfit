package com.likelion.answerfit.notification.adapter.in.web;

import java.security.Principal;
import java.time.Instant;
import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.notification.application.port.in.AdminMessageUseCase;

import lombok.RequiredArgsConstructor;

/** 관리자 메시지. /api/v1/admin/**는 관리자만 들어온다. docs/backend/notification/admin-message.md */
@RestController
@RequiredArgsConstructor
public class AdminMessageController {

    private final AdminMessageUseCase messages;

    @GetMapping("/api/v1/admin/messages")
    public ApiResponse<List<SentResponse>> recent() {
        return ApiResponse.ok(messages.recentBroadcasts().stream()
                .map(sent -> new SentResponse(Long.toString(sent.id()), sent.sender(), sent.content(), sent.sentAt())).toList());
    }

    @PostMapping("/api/v1/admin/messages")
    public ApiResponse<Void> sendToMembers(Principal principal, @RequestBody SendRequest request) {
        messages.sendToMembers(Long.parseLong(principal.getName()), request.content());
        return ApiResponse.ok();
    }

    @PostMapping("/api/v1/admin/admins/{memberId}/messages")
    public ApiResponse<Void> sendToAdmin(Principal principal, @PathVariable String memberId, @RequestBody SendRequest request) {
        if (!memberId.matches("[1-9][0-9]{0,18}")) {
            throw new CustomException(ErrorCode.USER_NOT_FOUND);
        }
        messages.sendToAdmin(Long.parseLong(principal.getName()), Long.parseLong(memberId), request.content());
        return ApiResponse.ok();
    }

    public record SendRequest(String content) {
    }

    public record SentResponse(String id, String sender, String content, Instant sentAt) {
    }
}
