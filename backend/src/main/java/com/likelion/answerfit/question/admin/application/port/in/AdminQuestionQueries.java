package com.likelion.answerfit.question.admin.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.AnswerStatus;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Source;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Status;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules.Major;

public interface AdminQuestionQueries {

    Questions questions(AdminQuestionActor actor, QuestionFilter filter);
    Reports reports(AdminQuestionActor actor, ReportFilter filter);

    record QuestionFilter(Long questionId, Major major, Long categoryId, Source source, Set<Status> statuses,
                          String keyword, AdminQuestionSort sort, int page, int pageSize) {}
    record ReportFilter(Long questionId, ReportState status, Status questionStatus, String keyword,
                        int page, int pageSize, ReportState entryStatus, int entryPage, int entryPageSize) {}
    enum ReportState { ALL, PENDING, ACCEPTED, DISMISSED }

    /** interpretedKeyword: 검색어를 사전의 이 말로 넓혀 찾았다. 넓히지 않았으면 null */
    record Questions(List<QuestionItem> items, long totalCount, int page, int pageSize, long totalPages, QuestionCounts counts,
                     String interpretedKeyword) {}
    record QuestionItem(String id, String code, String revision, String inputRevision, Major major, Category category,
                        String content, String modelAnswer, String hint, List<String> keywords, Source source, Author author,
                        Status status, AnswerStatus modelAnswerStatus, long likeCount, Instant reviewedAt, Instant createdAt,
                        Instant updatedAt, Capabilities capabilities, String rubricUnitId) {}
    record Capabilities(boolean canUpdate, boolean canDelete, boolean canReview, boolean canRestore, boolean canRegenerate) {}
    record Category(String id, String name) {}
    record Author(String id, String nickname, String email) {}
    record QuestionCounts(long bank, long pending, long rejected, Map<String, Long> bankByMajor,
                          Map<String, Long> bankByCategory) {}

    record Reports(List<ReportGroup> items, long totalCount, int page, int pageSize, long totalPages, ReportCounts counts,
                   ReportDetail detail) {}
    record ReportCounts(long pendingQuestionCount, long pendingReportCount, long totalReportCount) {}
    record ReportGroup(String questionId, String code, String content, Status questionStatus, Instant deletedAt,
                        long pendingCount, long reportCount, Instant latestReportedAt, Map<String, Long> reasonCounts) {}
    record ReportDetail(String questionId, List<ReportEntry> entries, long totalCount, int page, int pageSize, long totalPages) {}
    record ReportEntry(String id, String reasonType, String detail, ReportState status, Instant createdAt, String handledBy,
                       Instant handledAt, Moderation moderation) {}
    record Moderation(String id, String type, String reason, String moderatorId, Instant createdAt) {}
}
