package com.likelion.answerfit.auth.adapter.in.security;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.user.application.port.in.MemberUseCase;

/**
 * 기본 보안 체인의 JWT를 인증으로 바꾸기 전에 토큰의 회원이 지금도 있는지 DB에서 확인한다.
 * 서명이 맞아도 탈퇴했거나 없는 회원의 토큰이면 401이다. 탈퇴해도 발급한 토큰이 만료될 때까지 남기 때문이다
 */
@Component
public class ActiveMemberJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    private final MemberUseCase memberUseCase;
    private final JwtAuthenticationConverter delegate = new JwtAuthenticationConverter();

    public ActiveMemberJwtAuthenticationConverter(MemberUseCase memberUseCase) {
        this.memberUseCase = memberUseCase;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        Long userId = userIdOf(jwt.getSubject());
        if (memberUseCase.findActiveMember(userId).isEmpty()) {
            throw new InvalidBearerTokenException("탈퇴했거나 없는 회원의 토큰입니다.");
        }
        return delegate.convert(jwt);
    }

    private static Long userIdOf(String subject) {
        if (subject == null || !subject.matches("[1-9][0-9]{0,18}")) {
            throw new InvalidBearerTokenException("토큰의 회원 정보가 올바르지 않습니다.");
        }
        try {
            return Long.valueOf(subject);
        } catch (NumberFormatException exception) {
            throw new InvalidBearerTokenException("토큰의 회원 정보가 올바르지 않습니다.");
        }
    }
}
