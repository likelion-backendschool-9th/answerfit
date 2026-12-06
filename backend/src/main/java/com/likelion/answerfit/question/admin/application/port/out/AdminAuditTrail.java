package com.likelion.answerfit.question.admin.application.port.out;

/** 관리자 조치를 관리자 이력에 남긴다. 조치와 같은 트랜잭션(AdminQuestionStore.inTransaction) 안에서 부른다 */
public interface AdminAuditTrail {

    enum Action { CREATE, UPDATE, DELETE, RESTORE, RUBRIC_UNIT, APPROVE, REJECT, REGENERATE, REPORT_HIDE, REPORT_DELETE, REPORT_DISMISS }

    /** question은 질문 내용, reason은 관리자가 쓴 사유, detail은 바뀐 값의 요약이다. 없으면 null이다 */
    void record(long adminId, Action action, long questionId, String question, String reason, String detail);
}
