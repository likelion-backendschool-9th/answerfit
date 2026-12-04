package com.likelion.answerfit.question.admin.adapter.out.audit;

import org.springframework.stereotype.Component;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;
import com.likelion.answerfit.question.admin.application.port.out.AdminAuditTrail;

@Component
public final class AdminAuditTrailAdapter implements AdminAuditTrail {

    private final RecordAdminAction audit;

    public AdminAuditTrailAdapter(RecordAdminAction audit) {
        this.audit = audit;
    }

    @Override
    public void record(long adminId, Action action, long questionId, String question, String reason, String detail) {
        AdminAction mapped = switch (action) {
            case CREATE -> AdminAction.QUESTION_CREATE;
            case UPDATE -> AdminAction.QUESTION_UPDATE;
            case DELETE -> AdminAction.QUESTION_DELETE;
            case RESTORE -> AdminAction.QUESTION_RESTORE;
            case RUBRIC_UNIT -> AdminAction.QUESTION_RUBRIC_UNIT;
            case APPROVE -> AdminAction.QUESTION_APPROVE;
            case REJECT -> AdminAction.QUESTION_REJECT;
            case REGENERATE -> AdminAction.QUESTION_REGENERATE;
            case REPORT_HIDE -> AdminAction.REPORT_HIDE;
            case REPORT_DELETE -> AdminAction.REPORT_DELETE;
            case REPORT_DISMISS -> AdminAction.REPORT_DISMISS;
        };
        audit.record(new RecordAdminAction.Entry(adminId, mapped, String.valueOf(questionId), question, reason, detail));
    }
}
