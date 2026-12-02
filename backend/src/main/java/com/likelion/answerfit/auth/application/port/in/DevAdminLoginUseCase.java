package com.likelion.answerfit.auth.application.port.in;

/** 운영 배포 전 삭제: 누르면 시연 관리자로 로그인하는 임시 기능(#69) */
public interface DevAdminLoginUseCase {

    /** 시연 관리자의 액세스 토큰 */
    String login();
}
