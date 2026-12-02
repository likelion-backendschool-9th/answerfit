package com.likelion.answerfit.auth.adapter.in.security;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.likelion.answerfit.auth.application.service.SuspendedMembers;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.global.exception.ErrorResponse;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/**
 * 토큰 인증 뒤, 지금 이용 정지 중인 회원의 요청을 SUSPENDED(403)와 사유·해제일로 막는다.
 * 로그인·가입(/api/v1/auth/**)은 막지 않는다. 빈으로 등록하지 않고 SecurityConfig가 기본 체인에만 붙인다.
 * 회원은 ActiveMemberJwtAuthenticationConverter가 details에 담아 둔 것을 쓰고, 없을 때만 조회한다
 */
public class SuspendedMemberFilter extends OncePerRequestFilter {

    private final MemberUseCase memberUseCase;
    private final JsonMapper jsonMapper;

    public SuspendedMemberFilter(MemberUseCase memberUseCase, JsonMapper jsonMapper) {
        this.memberUseCase = memberUseCase;
        this.jsonMapper = jsonMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return request.getRequestURI().startsWith("/api/v1/auth/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken token && token.getName() != null
                && token.getName().matches("[1-9][0-9]{0,18}")) {
            MemberView member = token.getDetails() instanceof MemberView found ? found
                    : memberUseCase.findActiveMember(Long.valueOf(token.getName())).orElse(null);
            if (member != null && member.isSuspended()) {
                response.setStatus(ErrorCode.SUSPENDED.getHttpStatus().value());
                response.setCharacterEncoding(StandardCharsets.UTF_8.name());
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                jsonMapper.writeValue(response.getWriter(), ApiResponse.fail(new ErrorResponse(request.getRequestURI(),
                        ErrorCode.SUSPENDED, SuspendedMembers.message(member), null)));
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
