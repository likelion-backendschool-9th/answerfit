package com.likelion.answerfit.question.admin.adapter.out.persistence;

import static com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.search.SearchKeyword;
import com.likelion.answerfit.question.admin.application.exception.AdminQuestionFailure;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.AnswerStatus;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Source;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Status;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionReadPort;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules.Major;
import com.likelion.answerfit.question.entity.ReportReasonType;
import com.likelion.answerfit.question.validation.QuestionText;

@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminQuestionReads implements AdminQuestionReadPort {

    private final NamedParameterJdbcTemplate jdbc;

    public AdminQuestionReads(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Questions questions(QuestionFilter filter) {
        var where = new Conditions("q.deleted_at is null");
        String interpreted = null;
        if (filter.questionId() != null) {
            where.equal("q.id", "id", filter.questionId());
        } else {
            where.equal("q.major", "major", name(filter.major()));
            where.equal("q.category_id", "category", filter.categoryId());
            where.equal("q.source", "source", name(filter.source()));
            where.add("q.status in (:statuses)", "statuses", filter.statuses().stream().map(Enum::name).toList());
            interpreted = where.search(filter.keyword());
        }
        long count = count("select count(*) from questions q where " + where.sql, where.params);
        if (filter.questionId() != null && count == 0) {
            throw new AdminQuestionFailure(AdminQuestionFailure.Reason.QUESTION_NOT_FOUND);
        }
        Page page = Page.of(count, filter.page(), filter.pageSize());
        String sort = switch (filter.sort()) {
            case LATEST -> "q.created_at desc, q.id desc";
            case UPDATED -> "q.updated_at desc, q.id desc";
            case LIKES -> "like_count desc, q.updated_at desc, q.id desc";
        };
        page.bind(where.params);
        var rows = count == 0 ? List.<QuestionItem>of() : jdbc.query("""
                select q.*, c.name as category_name, u.nickname, u.email,
                       (select count(*) from question_likes l where l.question_id = q.id) like_count
                from questions q left join categories c on c.id = q.category_id
                left join users u on u.id = q.author_id and u.deleted_at is null
                where
                """ + where.sql + " order by " + sort + Page.LIMIT, where.params, AdminQuestionReads::question);
        var keywords = new HashMap<String, List<String>>();
        if (!rows.isEmpty()) {
            jdbc.query("""
                    select question_id, keyword from question_keywords where question_id in (:ids)
                    order by question_id, sort_order, id
                    """, Map.of("ids", rows.stream().map(row -> Long.valueOf(row.id())).toList()), rs -> {
                keywords.computeIfAbsent(rs.getString("question_id"), ignored -> new ArrayList<>()).add(rs.getString("keyword"));
            });
        }
        return new Questions(rows.stream().map(row -> withKeywords(row, keywords.getOrDefault(row.id(), List.of()))).toList(),
                count, page.number, page.size, page.totalPages, questionCounts(), interpreted);
    }

    private QuestionCounts questionCounts() {
        var totals = jdbc.queryForObject("""
                select count(case when status in ('APPROVED','HIDDEN') then 1 end) bank,
                       count(case when source = 'USER' and major = 'CS' and status = 'PENDING' then 1 end) pending,
                       count(case when source = 'USER' and status = 'REJECTED' then 1 end) rejected
                from questions where deleted_at is null
                """, Map.of(), (rs, index) -> new long[] {rs.getLong(1), rs.getLong(2), rs.getLong(3)});
        var majors = new LinkedHashMap<String, Long>();
        for (Major major : Major.values()) majors.put(major.name(), 0L);
        var categories = new LinkedHashMap<String, Long>();
        jdbc.query("""
                select c.id from categories c order by c.id
                """, Map.of(), rs -> { categories.put(rs.getString(1), 0L); });
        jdbc.query("""
                select major, category_id, count(*) from questions
                where deleted_at is null and status in ('APPROVED','HIDDEN')
                group by major, category_id
                """, Map.of(), rs -> {
            long present = rs.getLong(3);
            majors.merge(rs.getString(1), present, Long::sum);
            String category = rs.getString(2);
            if (category != null) categories.put(category, present);
        });
        return new QuestionCounts(totals[0], totals[1], totals[2], majors, categories);
    }

    @Override
    public Reports reports(ReportFilter filter) {
        var where = new Conditions("exists (select 1 from question_reports r where r.question_id = q.id"
                + (filter.questionId() != null || filter.status() == ReportState.ALL ? "" : " and r.status = :status") + ")");
        if (filter.questionId() != null) {
            where.equal("q.id", "id", filter.questionId());
        } else {
            if (filter.status() != ReportState.ALL) where.params.put("status", filter.status().name());
            where.equal("q.status", "questionStatus", name(filter.questionStatus()));
            where.search(filter.keyword());
        }
        long count = count("select count(*) from questions q where " + where.sql, where.params);
        if (filter.questionId() != null && count == 0) {
            throw new AdminQuestionFailure(AdminQuestionFailure.Reason.REPORT_NOT_FOUND);
        }
        Page page = Page.of(count, filter.page(), filter.pageSize());
        page.bind(where.params);
        var groups = count == 0 ? List.<ReportGroup>of() : jdbc.query("""
                select q.id, q.source, q.content, q.status, q.deleted_at,
                       (select max(r.created_at) from question_reports r where r.question_id = q.id) latest
                from questions q where
                """ + where.sql + " order by latest desc, q.id desc" + Page.LIMIT,
                where.params, (rs, row) -> new ReportGroup(rs.getString("id"), code(rs.getString("source"), rs.getLong("id")),
                        rs.getString("content"), Status.valueOf(rs.getString("status")), instant(rs, "deleted_at"),
                        0, 0, instant(rs, "latest"), Map.of()));
        var reportGroups = groupCounts(groups);
        ReportCounts counts = jdbc.queryForObject("""
                select count(distinct case when status = 'PENDING' then question_id end),
                       count(case when status = 'PENDING' then 1 end), count(*) from question_reports
                """, Map.of(), (rs, row) -> new ReportCounts(rs.getLong(1), rs.getLong(2), rs.getLong(3)));
        return new Reports(reportGroups, count, page.number, page.size, page.totalPages, counts,
                filter.questionId() == null ? null : reportDetail(filter));
    }

    private List<ReportGroup> groupCounts(List<ReportGroup> groups) {
        if (groups.isEmpty()) return groups;
        var reasons = new HashMap<String, Map<String, Long>>();
        var pending = new HashMap<String, Long>();
        jdbc.query("""
                select question_id, reason_type, count(*) total, count(case when status = 'PENDING' then 1 end) pending
                from question_reports where question_id in (:ids) group by question_id, reason_type
                """, Map.of("ids", groups.stream().map(group -> Long.valueOf(group.questionId())).toList()), rs -> {
            String id = rs.getString(1);
            reasons.computeIfAbsent(id, ignored -> emptyReasons()).put(rs.getString(2), rs.getLong(3));
            pending.merge(id, rs.getLong(4), Long::sum);
        });
        return groups.stream().map(group -> {
            var counts = reasons.get(group.questionId());
            return new ReportGroup(group.questionId(), group.code(), group.content(), group.questionStatus(), group.deletedAt(),
                    pending.get(group.questionId()), counts.values().stream().mapToLong(Long::longValue).sum(),
                    group.latestReportedAt(), counts);
        }).toList();
    }

    private ReportDetail reportDetail(ReportFilter filter) {
        var where = new Conditions("r.question_id = :id");
        where.params.put("id", filter.questionId());
        if (filter.entryStatus() != ReportState.ALL) where.equal("r.status", "status", filter.entryStatus().name());
        long count = count("select count(*) from question_reports r where " + where.sql, where.params);
        Page page = Page.of(count, filter.entryPage(), filter.entryPageSize());
        page.bind(where.params);
        var entries = count == 0 ? List.<ReportEntry>of() : jdbc.query("""
                select r.*, m.moderation_type, m.moderator_id, m.reason moderation_reason, m.created_at moderation_at
                from question_reports r left join question_moderations m on m.id = r.moderation_id where
                """ + where.sql + " order by r.created_at desc, r.id desc" + Page.LIMIT, where.params,
                (rs, row) -> {
                    String moderationId = rs.getString("moderation_id");
                    Moderation moderation = moderationId == null ? null : new Moderation(moderationId,
                            rs.getString("moderation_type"), rs.getString("moderation_reason"),
                            rs.getString("moderator_id"), instant(rs, "moderation_at"));
                    return new ReportEntry(rs.getString("id"), rs.getString("reason_type"), rs.getString("reason"),
                            ReportState.valueOf(rs.getString("status")), instant(rs, "created_at"), rs.getString("handled_by"),
                            instant(rs, "handled_at"), moderation);
                });
        return new ReportDetail(filter.questionId().toString(), entries, count, page.number, page.size, page.totalPages);
    }

    private static QuestionItem question(ResultSet rs, int row) throws SQLException {
        String categoryId = rs.getString("category_id");
        String authorId = rs.getString("author_id");
        String nickname = rs.getString("nickname");
        String answer = rs.getString("model_answer_status");
        Status status = Status.valueOf(rs.getString("status"));
        Source source = Source.valueOf(rs.getString("source"));
        Major major = Major.valueOf(rs.getString("major"));
        boolean bank = status == Status.APPROVED || status == Status.HIDDEN;
        return new QuestionItem(rs.getString("id"), code(source.name(), rs.getLong("id")), rs.getString("revision"),
                rs.getString("input_revision"), major, categoryId == null ? null : new Category(categoryId, rs.getString("category_name")),
                rs.getString("content"), rs.getString("model_answer"), rs.getString("hint"), List.of(),
                source, source == Source.ADMIN || authorId == null ? null : new Author(authorId,
                        nickname == null ? "탈퇴한 회원" : nickname, rs.getString("email")),
                status, answer == null ? null : AnswerStatus.valueOf(answer), rs.getLong("like_count"),
                instant(rs, "reviewed_at"), instant(rs, "created_at"), instant(rs, "updated_at"),
                new Capabilities(bank, true, source == Source.USER && major == Major.CS && status == Status.PENDING,
                        status == Status.HIDDEN, bank && !"PENDING".equals(answer)), rs.getString("rubric_unit_id"));
    }

    private static QuestionItem withKeywords(QuestionItem row, List<String> keywords) {
        return new QuestionItem(row.id(), row.code(), row.revision(), row.inputRevision(), row.major(), row.category(),
                row.content(), row.modelAnswer(), row.hint(), List.copyOf(keywords), row.source(), row.author(), row.status(),
                row.modelAnswerStatus(), row.likeCount(), row.reviewedAt(), row.createdAt(), row.updatedAt(), row.capabilities(),
                row.rubricUnitId());
    }

    private long count(String sql, Map<String, Object> params) {
        return jdbc.queryForObject(sql, params, Long.class);
    }

    private static Map<String, Long> emptyReasons() {
        var counts = new LinkedHashMap<String, Long>();
        for (ReportReasonType type : ReportReasonType.values()) counts.put(type.name(), 0L);
        return counts;
    }

    private static String code(String source, long id) {
        return ("ADMIN".equals(source) ? "Q-" : "U-") + String.format(Locale.ROOT, "%04d", id);
    }

    private static Instant instant(ResultSet rs, String name) throws SQLException {
        var value = rs.getTimestamp(name);
        return value == null ? null : value.toInstant();
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private record Page(int number, int size, long totalPages) {
        static final String LIMIT = " limit :limit offset :offset";

        static Page of(long count, int requested, int size) {
            long pages = count == 0 ? 1 : (count - 1) / size + 1;
            return new Page((int) Math.min(pages, requested), size, pages);
        }

        void bind(Map<String, Object> params) {
            params.put("limit", size);
            params.put("offset", (long) (number - 1) * size);
        }
    }

    private static final class Conditions {
        private String sql;
        private final Map<String, Object> params = new HashMap<>();

        Conditions(String base) {
            sql = base;
        }

        void add(String condition, String parameter, Object value) {
            sql += " and " + condition;
            params.put(parameter, value);
        }

        void equal(String column, String parameter, Object value) {
            if (value != null) add(column + " = :" + parameter, parameter, value);
        }

        /** 검색어와 그 비슷한 말 중 하나라도 들어 있는 질문. 넓혀 찾은 대표어를 돌려준다 */
        String search(String raw) {
            SearchKeyword keyword = SearchKeyword.of(raw);
            if (keyword.isEmpty()) return null;
            String value = keyword.terms().getFirst();
            String normalized = "lower(q.content)";
            for (int index = 0; index < QuestionText.SEARCH_WHITESPACE.length(); index++) {
                String parameter = "space" + index;
                normalized = "replace(" + normalized + ", :" + parameter + ", '')";
                params.put(parameter, String.valueOf(QuestionText.SEARCH_WHITESPACE.charAt(index)));
            }
            List<String> likes = new ArrayList<>();
            for (int index = 0; index < keyword.terms().size(); index++) {
                likes.add(normalized + " like :keyword" + index + " escape '!'");
                params.put("keyword" + index, SearchKeyword.likePattern(keyword.terms().get(index)));
            }
            String predicate = "(" + String.join(" or ", likes) + ")";
            if (value.matches("[qu]-[0-9]{4,19}")) {
                try {
                    long id = Long.parseLong(value.substring(2));
                    String source = value.startsWith("q") ? "ADMIN" : "USER";
                    if (code(source, id).equalsIgnoreCase(QuestionText.trim(raw))) {
                        predicate = "(" + predicate + " or (q.id = :codeId and q.source = :codeSource))";
                        params.put("codeId", id);
                        params.put("codeSource", source);
                    }
                } catch (NumberFormatException ignored) {
                    // Long 범위를 벗어나는 값은 일반 검색어로 취급한다.
                }
            }
            sql += " and " + predicate;
            return keyword.interpreted();
        }
    }
}
