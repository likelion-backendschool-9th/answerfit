package com.likelion.answerfit.user.application.port.out;

import java.time.Instant;
import java.util.Optional;

import com.likelion.answerfit.user.domain.model.User;

/** 회원 저장소. 탈퇴한 회원은 찾지 않는다 */
public interface UserPort {

    Optional<User> findActiveById(Long userId);

    Optional<User> findActiveByIdForUpdate(Long userId);

    /** 대소문자를 무시한다 */
    Optional<User> findActiveByEmail(String email);

    /** 대소문자를 무시한다 */
    boolean existsByEmail(String email);

    boolean existsByNickname(String nickname);

    /** 회원별 계정당 면접 한도. limit이 null이고 무제한이 아니면 기본값을 쓴다 */
    void changeInterviewLimit(Long userId, Integer limit, boolean unlimited);

    /** 탈퇴하지 않은 회원의 면접 한도 설정을 한 번에 읽는다. 회원이 없으면 비어 있다 */
    Optional<InterviewLimitSetting> findActiveInterviewLimit(Long userId);

    /** 로그인에 성공한 시각을 남긴다. 관리자 회원 목록의 마지막 로그인에 쓴다 */
    void recordLogin(Long userId, Instant at);

    /**
     * 저장하고 서버가 만든 ID가 붙은 회원을 돌려준다.
     * 이메일·닉네임 유일 조건에 걸리면 DuplicateUserException, 다른 유일 조건은 DataIntegrityViolationException
     */
    User save(User user);

    /** custom은 회원별로 따로 정한 계정당 면접 한도. 정하지 않았으면 null이다. unlimited면 custom을 보지 않는다 */
    record InterviewLimitSetting(Integer custom, boolean unlimited) {
    }
}
