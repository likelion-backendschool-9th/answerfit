package com.likelion.answerfit.auth.adapter.out.token;

import java.time.Duration;
import java.time.Instant;

import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.auth.application.port.out.AccessTokenPort;
import com.likelion.answerfit.user.domain.model.Role;

import lombok.RequiredArgsConstructor;

/** HS256 JWT. 검증은 JwtConfig의 JwtDecoder가 한다 */
@Component
@RequiredArgsConstructor
public class JwtTokenAdapter implements AccessTokenPort {

    // 리프레시 토큰이 생기기 전까지 프론트의 "로그인 상태 유지"(14일)와 맞춘다
    public static final Duration ACCESS_TOKEN_TTL = Duration.ofDays(14);
    public static final String ISSUER = "answerfit";

    private final JwtEncoder jwtEncoder;

    @Override
    public String issue(Long userId, Role role) {
        Instant now = Instant.now();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(String.valueOf(userId))
                .issuedAt(now)
                .expiresAt(now.plus(ACCESS_TOKEN_TTL))
                .claim("role", role.name())
                .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }
}
