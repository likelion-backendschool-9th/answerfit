package com.likelion.answerfit.question.admin.application.port.out;

import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Status;
import com.likelion.answerfit.question.admin.application.port.in.AdminReportAction;

public interface AdminModerationNotifications {
    void questionReviewed(long questionId, long revision, long authorId, Status status);
    void reportHandled(long reportId, long moderationId, long reporterId, AdminReportAction action);
}
