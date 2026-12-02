package com.likelion.answerfit.question.admin.application.service;

import static com.likelion.answerfit.question.admin.application.exception.AdminQuestionFailure.Reason.*;

import java.util.List;
import java.util.Objects;

import com.likelion.answerfit.question.admin.application.exception.AdminQuestionFailure;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionActor;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands;
import com.likelion.answerfit.question.admin.application.port.in.AdminReportAction;
import com.likelion.answerfit.question.admin.application.port.out.AdminAnswerQueue;
import com.likelion.answerfit.question.admin.application.port.out.AdminModerationNotifications;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionStore;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionStore.Fields;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionStore.Snapshot;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules.Major;

public final class AdminQuestionCommandService implements AdminQuestionCommands {

    private final AdminQuestionStore store;
    private final AdminAnswerQueue generation;
    private final AdminModerationNotifications notificationEvents;

    public AdminQuestionCommandService(AdminQuestionStore store, AdminAnswerQueue generation, AdminModerationNotifications notificationEvents) {
        this.store = store;
        this.generation = generation;
        this.notificationEvents = notificationEvents;
    }

    @Override
    public Created create(AdminQuestionActor actor, Create command) {
        long adminId = actor.userId();
        Fields fields = new Fields(AdminQuestionRules.content(command.content()),
                AdminQuestionRules.modelAnswer(command.modelAnswer()), AdminQuestionRules.hint(command.hint()),
                AdminQuestionRules.keywords(command.keywords()));
        return store.inTransaction(() -> {
            requireCategory(command.major(), command.categoryId());
            Snapshot saved = store.create(command.major(), command.categoryId(), fields, adminId);
            return new Created(id(saved.id()), id(saved.revision()), saved.status(), saved.answerStatus());
        });
    }

    @Override
    public Edited update(AdminQuestionActor actor, long id, Update command) {
        Objects.requireNonNull(actor);
        return store.inTransaction(() -> {
            Snapshot current = lock(id);
            requireBankQuestion(current);
            AdminQuestionRules.requireRevision(current.revision(), command.expectedRevision());
            Long categoryId = unchangedOr(command.categoryId(), current.categoryId());
            requireCategory(current.major(), categoryId);
            Fields previous = current.fields();
            Fields fields = new Fields(command.content() == null ? previous.content() : AdminQuestionRules.content(command.content().value()),
                    command.modelAnswer() == null ? previous.modelAnswer() : AdminQuestionRules.modelAnswer(command.modelAnswer().value()),
                    command.hint() == null ? previous.hint() : AdminQuestionRules.hint(command.hint().value()),
                    command.keywords() == null ? previous.keywords() : AdminQuestionRules.keywords(command.keywords().value()));
            Snapshot saved = store.update(id, categoryId, fields);
            return new Edited(id(id), id(saved.revision()), id(saved.inputRevision()), saved.status(), saved.answerStatus());
        });
    }

    @Override
    public Restored restore(AdminQuestionActor actor, long id) {
        Objects.requireNonNull(actor);
        return store.inTransaction(() -> {
            if (lock(id).status() != Status.HIDDEN) throw new AdminQuestionFailure(STATE_CHANGED);
            Snapshot saved = store.restore(id);
            return new Restored(id(id), id(saved.revision()), saved.status());
        });
    }

    @Override
    public UnitAssigned assignRubricUnit(AdminQuestionActor actor, long id, String unitId) {
        Objects.requireNonNull(actor);
        return store.inTransaction(() -> {
            if (lock(id).major() != Major.PERSONALITY) {
                throw new AdminQuestionRules.RuleViolation(AdminQuestionRules.Kind.INVALID_INPUT, "unitId",
                        "인성 질문에만 능력단위를 지정할 수 있어요.");
            }
            store.assignRubricUnit(id, unitId);
            return new UnitAssigned(id(id), unitId);
        });
    }

    @Override
    public Deleted delete(AdminQuestionActor actor, long id) {
        Objects.requireNonNull(actor);
        return store.inTransaction(() -> {
            lock(id);
            store.delete(id);
            return new Deleted(id(id), true);
        });
    }

    @Override
    public Rejected reject(AdminQuestionActor actor, long id, long expectedRevision, String reason) {
        String normalized = AdminQuestionRules.reason(reason);
        return store.inTransaction(() -> {
            requireReview(lock(id), expectedRevision);
            Snapshot saved = store.reject(id, actor.userId());
            long moderationId = store.recordModeration(id, true, normalized, actor.userId());
            publishReview(saved);
            return new Rejected(id(id), id(saved.revision()), saved.status(), id(moderationId));
        });
    }

    @Override
    public GenerationStarted approve(AdminQuestionActor actor, long id, long expectedRevision) {
        return store.inTransaction(() -> {
            requireReview(lock(id), expectedRevision);
            return startGeneration(id, actor.userId());
        });
    }

    @Override
    public Regenerated regenerate(AdminQuestionActor actor, long id) {
        Objects.requireNonNull(actor);
        return store.inTransaction(() -> {
            Snapshot current = lock(id);
            requireBankQuestion(current);
            if (current.answerStatus() == AnswerStatus.PENDING) throw new AdminQuestionFailure(STATE_CHANGED);
            GenerationStarted started = startGeneration(id, null);
            return new Regenerated(started.id(), started.revision(), started.generationId(), started.modelAnswerStatus());
        });
    }

    private GenerationStarted startGeneration(long id, Long approvingAdminId) {
        if (!generation.available()) throw new AdminQuestionFailure(AI_NOT_CONFIGURED);
        Snapshot saved = store.startGeneration(id, approvingAdminId);
        String generationId = generation.enqueue(saved);
        if (approvingAdminId != null) publishReview(saved);
        return new GenerationStarted(id(id), id(saved.revision()), saved.status(), saved.answerStatus(), generationId);
    }

    private void publishReview(Snapshot question) {
        if (question.authorId() == null) return;
        notificationEvents.questionReviewed(question.id(), question.revision(), question.authorId(), question.status());
    }

    @Override
    public Handled handleReports(AdminQuestionActor actor, long reportId, AdminReportAction action, List<Long> reportIds, String reason) {
        List<Long> selected = AdminQuestionRules.reportIds(reportId, reportIds);
        String normalized = AdminQuestionRules.reason(reason);
        return store.inTransaction(() -> {
            long questionId = store.questionIdForReport(reportId).orElseThrow(() -> new AdminQuestionFailure(REPORT_NOT_FOUND));
            Snapshot question = store.lockQuestionIncludingDeleted(questionId).orElseThrow(() -> new AdminQuestionFailure(REPORT_NOT_FOUND));
            List<AdminQuestionStore.Report> reports = store.lockReports(questionId, selected);
            if (reports.size() != selected.size()) throw new AdminQuestionFailure(REPORT_NOT_FOUND);
            if (reports.stream().anyMatch(report -> report.questionId() != questionId)) {
                throw new AdminQuestionRules.RuleViolation(AdminQuestionRules.Kind.ADMIN_INVALID_REPORT_SELECTION, null, null);
            }
            if (reports.stream().anyMatch(report -> !report.pending())) throw new AdminQuestionFailure(REPORT_ALREADY_HANDLED);
            if (action != AdminReportAction.DISMISS && question.deletedAt() != null) throw new AdminQuestionFailure(STATE_CHANGED);
            Snapshot saved = switch (action) {
                case HIDE -> {
                    if (question.status() != Status.APPROVED) throw new AdminQuestionFailure(STATE_CHANGED);
                    yield store.hide(questionId);
                }
                case DELETE -> store.delete(questionId);
                case DISMISS -> question;
            };
            long moderationId = store.recordModeration(questionId, false, normalized, actor.userId());
            store.finishReports(selected, moderationId, actor.userId(), action == AdminReportAction.DISMISS);
            for (var report : reports) {
                notificationEvents.reportHandled(report.id(), moderationId, report.reporterId(), action);
            }
            return new Handled(id(questionId), action, id(moderationId), selected.stream().map(String::valueOf).toList(),
                    store.pendingReportCount(questionId), saved.status(), saved.deletedAt());
        });
    }

    private Snapshot lock(long id) {
        return store.lockQuestion(id).orElseThrow(() -> new AdminQuestionFailure(QUESTION_NOT_FOUND));
    }

    private void requireCategory(Major major, Long categoryId) {
        Major categoryMajor = categoryId == null ? null : store.category(categoryId).orElseThrow(() ->
                new AdminQuestionRules.RuleViolation(AdminQuestionRules.Kind.ADMIN_INVALID_CATEGORY, null, null)).major();
        AdminQuestionRules.requireCategory(major, categoryMajor);
    }

    private static void requireReview(Snapshot question, long expectedRevision) {
        if (question.source() != Source.USER || question.major() != Major.CS || question.status() != Status.PENDING) {
            throw new AdminQuestionFailure(STATE_CHANGED);
        }
        AdminQuestionRules.requireRevision(question.revision(), expectedRevision);
    }

    private static void requireBankQuestion(Snapshot question) {
        if (question.status() != Status.APPROVED && question.status() != Status.HIDDEN) throw new AdminQuestionFailure(STATE_CHANGED);
    }

    private static <T> T unchangedOr(Change<T> change, T previous) {
        return change == null ? previous : change.value();
    }

    private static String id(long value) {
        return Long.toString(value);
    }
}
