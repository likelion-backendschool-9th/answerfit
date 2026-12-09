package com.likelion.answerfit.global.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.oauth2.server.resource.OAuth2ResourceServerConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;

import com.likelion.answerfit.auth.adapter.in.security.ActiveMemberJwtAuthenticationConverter;
import com.likelion.answerfit.auth.adapter.in.security.MemberActivityFilter;
import com.likelion.answerfit.auth.adapter.in.security.SuspendedMemberFilter;
import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.global.exception.ErrorResponse;
import com.likelion.answerfit.question.admin.adapter.in.security.AdminQuestionAuthentication;
import com.likelion.answerfit.question.auth.QuestionJwtAuthenticationConverter;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.RecordMemberActivity;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import tools.jackson.databind.json.JsonMapper;

/** 서버 세션 없이 Bearer JWT로만 회원을 확인한다. 로그인 API만 토큰 없이 부를 수 있다. */
@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@RequiredArgsConstructor
public class SecurityConfig {

    private final JsonMapper jsonMapper;
    private final QuestionJwtAuthenticationConverter questionJwtAuthenticationConverter;
    private final ActiveMemberJwtAuthenticationConverter activeMemberJwtAuthenticationConverter;
    private final MemberUseCase memberUseCase;
    private final RecordMemberActivity recordMemberActivity;

    @Bean
    @Order(1)
    public SecurityFilterChain questionSecurityFilterChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/api/v1/categories", "/api/v1/learning/questions/**", "/api/v1/admin", "/api/v1/admin/**");
        configure(http, jwt -> jwt.jwtAuthenticationConverter(questionJwtAuthenticationConverter));
        return http.build();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        // 탈퇴했거나 없는 회원의 토큰은 서명이 맞아도 막는다
        configure(http, jwt -> jwt.jwtAuthenticationConverter(activeMemberJwtAuthenticationConverter));
        // 이용 정지 회원은 로그인·가입을 뺀 모든 API에서 막는다. 문제은행·관리자 체인은 자체 규칙으로 403을 준다
        http.addFilterAfter(new SuspendedMemberFilter(memberUseCase, jsonMapper), BearerTokenAuthenticationFilter.class);
        // 정지되지 않은 회원의 요청만 그날의 활성 회원으로 센다
        http.addFilterAfter(new MemberActivityFilter(recordMemberActivity), SuspendedMemberFilter.class);
        return http.build();
    }

    private void configure(HttpSecurity http, Customizer<OAuth2ResourceServerConfigurer<HttpSecurity>.JwtConfigurer> jwtConfiguration)
            throws Exception {
        // 필터에서 막힌 요청도 컨트롤러와 같은 ApiResponse 형식으로 답한다 (docs/api-response.md)
        AuthenticationEntryPoint unauthorized = (request, response, e) -> fail(request, response, ErrorCode.UNAUTHORIZED);
        AccessDeniedHandler forbidden = (request, response, e) -> fail(request, response, ErrorCode.FORBIDDEN);
        http
                .csrf(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/v1/auth/**", "/error").permitAll()
                        .requestMatchers("/api/v1/admin", "/api/v1/admin/**")
                        .access((authentication, context) -> {
                            var principal = authentication.get();
                            return new AuthorizationDecision(principal != null && principal.isAuthenticated()
                                    && AdminQuestionAuthentication.canAccess(principal));
                        })
                        .anyRequest().authenticated())
                .oauth2ResourceServer(server -> server
                        .jwt(jwtConfiguration)
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(unauthorized)
                        .accessDeniedHandler(forbidden));
    }

    private void fail(HttpServletRequest request, HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getHttpStatus().value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        jsonMapper.writeValue(response.getWriter(), ApiResponse.fail(new ErrorResponse(request.getRequestURI(), errorCode)));
    }
}
