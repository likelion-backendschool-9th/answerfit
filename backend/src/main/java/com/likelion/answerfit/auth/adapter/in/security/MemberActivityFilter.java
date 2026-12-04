package com.likelion.answerfit.auth.adapter.in.security;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import com.likelion.answerfit.user.application.port.in.RecordMemberActivity;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 토큰으로 인증된 회원을 그날의 활성 회원으로 남긴다. 기록이 실패해도 요청은 그대로 처리한다.
 * 빈으로 등록하지 않고 SecurityConfig가 기본 체인에만 붙인다. 프론트는 화면마다 /api/v1/members/me를 부르므로 이 체인으로 충분하다
 */
public class MemberActivityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(MemberActivityFilter.class);

    private final RecordMemberActivity activity;

    public MemberActivityFilter(RecordMemberActivity activity) {
        this.activity = activity;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof JwtAuthenticationToken token
                && token.getName() != null && token.getName().matches("[1-9][0-9]{0,18}")) {
            try {
                activity.markActive(Long.parseLong(token.getName()));
            } catch (DataAccessException failure) {
                log.warn("활성 회원 기록 실패: {}", failure.getClass().getSimpleName());
            }
        }
        chain.doFilter(request, response);
    }
}
