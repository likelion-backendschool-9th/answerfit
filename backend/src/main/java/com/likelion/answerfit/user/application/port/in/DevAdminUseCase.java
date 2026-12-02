package com.likelion.answerfit.user.application.port.in;

/**
 * 운영 배포 전 삭제: 개발 중 관리자 화면을 확인하기 위한 임시 관리자 계정(#69).
 * 누구나 부를 수 있으므로 운영에 나가면 누구나 관리자가 된다
 */
public interface DevAdminUseCase {

    /** 고정된 시연 관리자를 찾고, 없으면 만든다. 같은 이메일의 일반 회원이 있으면 EMAIL_ALREADY_REGISTERED(409) */
    MemberView findOrCreateDevAdmin();
}
