package com.likelion.answerfit.question.admin.application.port.in;

import java.time.Instant;
import java.util.List;

import com.likelion.answerfit.question.admin.domain.AdminQuestionRules.Major;

public interface AdminQuestionCommands {

    Created create(AdminQuestionActor actor, Create command);
    Edited update(AdminQuestionActor actor, long id, Update command);
    Restored restore(AdminQuestionActor actor, long id);
    Deleted delete(AdminQuestionActor actor, long id);
    Rejected reject(AdminQuestionActor actor, long id, long expectedRevision, String reason);
    GenerationStarted approve(AdminQuestionActor actor, long id, long expectedRevision);
    Regenerated regenerate(AdminQuestionActor actor, long id);
    UnitAssigned assignRubricUnit(AdminQuestionActor actor, long id, String unitId);
    Handled handleReports(AdminQuestionActor actor, long reportId, AdminReportAction action, List<Long> reportIds, String reason);

    record Create(Major major, Long categoryId, String content, String modelAnswer, String hint, List<String> keywords) {}
    /** null인 변경 객체는 생략을 뜻한다. Change(null)은 명시적인 비우기다. */
    record Change<T>(T value) {}
    record Update(long expectedRevision, Change<Long> categoryId, Change<String> content,
                  Change<String> modelAnswer, Change<String> hint, Change<List<String>> keywords) {}
    enum Status { PENDING, APPROVED, REJECTED, HIDDEN }
    enum Source { ADMIN, USER }
    enum AnswerStatus { PENDING, DONE, FAILED }

    record Created(String id, String revision, Status status, AnswerStatus modelAnswerStatus) {}
    record Edited(String id, String revision, String inputRevision, Status status, AnswerStatus modelAnswerStatus) {}
    record Restored(String id, String revision, Status status) {}
    record Deleted(String id, boolean deleted) {}
    record UnitAssigned(String id, String rubricUnitId) {}
    record Rejected(String id, String revision, Status status, String moderationId) {}
    record GenerationStarted(String id, String revision, Status status, AnswerStatus modelAnswerStatus, String generationId) {}
    record Regenerated(String id, String revision, String generationId, AnswerStatus modelAnswerStatus) {}
    record Handled(String questionId, AdminReportAction action, String moderationId, List<String> handledReportIds,
                   long remainingPendingCount, Status questionStatus, Instant deletedAt) {}
}
