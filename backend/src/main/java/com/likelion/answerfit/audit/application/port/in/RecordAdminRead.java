package com.likelion.answerfit.audit.application.port.in;

/**
 * 관리자가 회원 개인정보가 담긴 목록을 본 것을 이력에 남긴다. 같은 관리자가 같은 목록을 같은 검색 조건으로 THROTTLE 안에 다시 보면 남기지 않는다.
 * 데이터를 주기 전에 부르고, 남기지 못하면 예외가 나서 목록도 주지 않는다. docs/backend/audit/README.md
 */
public interface RecordAdminRead {

    void recordRead(long actorId, AdminAction action, String detail);
}
