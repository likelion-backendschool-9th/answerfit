package com.likelion.answerfit.question.admin.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.AnswerStatus;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Source;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Status;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules.Major;

public interface AdminQuestionStore {

    <T> T inTransaction(Supplier<T> work);
    Optional<Snapshot> lockQuestion(long id);
    Optional<Snapshot> lockQuestionIncludingDeleted(long id);
    Optional<Category> category(long id);
    Snapshot create(Major major, Long categoryId, Fields fields, long adminId);
    Snapshot update(long id, Long categoryId, Fields fields);
    Snapshot restore(long id);
    void assignRubricUnit(long id, String unitId);
    Snapshot delete(long id);
    Snapshot hide(long id);
    Snapshot startGeneration(long id, Long approvingAdminId);
    Snapshot reject(long id, long adminId);
    long recordModeration(long questionId, boolean rejection, String reason, long adminId);

    Optional<Long> questionIdForReport(long reportId);
    List<Report> lockReports(long questionId, List<Long> ids);
    void finishReports(List<Long> ids, long moderationId, long adminId, boolean dismiss);
    long pendingReportCount(long questionId);

    record Category(long id, String name, Major major) {}
    record Fields(String content, String modelAnswer, String hint, List<String> keywords) {}
    record Snapshot(long id, Major major, Long categoryId, Fields fields, Source source, Status status,
                    AnswerStatus answerStatus, long revision, long inputRevision, Instant deletedAt, Long authorId) {}
    record Report(long id, long questionId, boolean pending, long reporterId) {}
}
