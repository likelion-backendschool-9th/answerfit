package com.likelion.answerfit.question.admin.adapter.in.web;

import static com.likelion.answerfit.question.admin.adapter.in.security.AdminQuestionAuthentication.requireAdmin;

import java.net.URI;
import java.security.Principal;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.likelion.answerfit.global.common.ApiResponse;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionAction;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Change;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Source;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionCommands.Status;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionDecision;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries.ReportState;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionSort;
import com.likelion.answerfit.question.admin.application.port.in.AdminReportAction;
import com.likelion.answerfit.question.admin.domain.AdminQuestionRules.Major;
import com.likelion.answerfit.question.validation.QuestionText;

import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/v1/admin")
public class AdminQuestionsController {

    private static final Set<String> RUBRIC_UNITS = Set.of("U1", "U2", "U3", "U4");
    private static final Set<String> EDIT_FIELDS = Set.of("categoryId", "content", "modelAnswer", "hint", "keywords");
    private final AdminQuestionCommands commands;
    private final AdminQuestionQueries queries;

    public AdminQuestionsController(AdminQuestionCommands commands, AdminQuestionQueries queries) {
        this.commands = commands;
        this.queries = queries;
    }

    @GetMapping("/questions")
    public ApiResponse<AdminQuestionQueries.Questions> questions(Principal principal, @RequestParam MultiValueMap<String, String> query) {
        var actor = requireAdmin(principal);
        requireQueryFields(query, "questionId", "major", "categoryId", "source", "status", "keyword", "sort", "page", "pageSize");
        Long questionId = optionalId(query, "questionId");
        if (questionId != null && query.size() != 1) throw bad("questionId", "질문 ID는 단독으로 조회해 주세요.");
        var statuses = EnumSet.of(Status.APPROVED, Status.HIDDEN);
        if (query.containsKey("status")) {
            statuses.clear();
            for (String status : query.get("status")) statuses.add(value(Status.class, status, "status"));
        }
        var filter = new AdminQuestionQueries.QuestionFilter(questionId, optionalEnum(query, Major.class, "major", null),
                optionalId(query, "categoryId"), optionalEnum(query, Source.class, "source", null), statuses, keyword(query),
                optionalEnum(query, AdminQuestionSort.class, "sort", AdminQuestionSort.UPDATED),
                page(query, "page", 1, Integer.MAX_VALUE), page(query, "pageSize", 10, 100));
        return ApiResponse.ok(queries.questions(actor, filter));
    }

    @PostMapping("/questions")
    public ResponseEntity<ApiResponse<AdminQuestionCommands.Created>> create(Principal principal, @RequestBody JsonNode body) {
        var actor = requireAdmin(principal);
        requireFields(body, "major", "categoryId", "content", "modelAnswer", "hint", "keywords");
        var command = new AdminQuestionCommands.Create(value(Major.class, text(body.get("major"), "major"), "major"),
                optionalId(body.get("categoryId"), "categoryId"), text(body.get("content"), "content"),
                text(body.get("modelAnswer"), "modelAnswer"), text(body.get("hint"), "hint"), keywords(body.get("keywords")));
        var created = commands.create(actor, command);
        return ResponseEntity.created(URI.create("/api/v1/admin/questions?questionId=" + created.id())).body(ApiResponse.ok(created));
    }

    @PatchMapping("/questions/{questionId}")
    public ApiResponse<?> change(Principal principal, @PathVariable("questionId") String questionId, @RequestBody JsonNode body) {
        var actor = requireAdmin(principal);
        long id = number(questionId, "questionId", 1);
        requireObject(body);
        AdminQuestionAction action = action(AdminQuestionAction.class, body.get("action"));
        if (action != AdminQuestionAction.UPDATE) {
            if (body.size() != 1) throw invalidAction();
            return switch (action) {
                case RESTORE -> ApiResponse.ok(commands.restore(actor, id));
                case REGENERATE_ANSWER -> ApiResponse.ok(commands.regenerate(actor, id));
                case UPDATE -> throw new IllegalStateException();
            };
        }
        requireFields(body, "action", "expectedRevision", "categoryId", "content", "modelAnswer", "hint", "keywords");
        if (EDIT_FIELDS.stream().noneMatch(body::has)) throw invalidAction();
        var update = new AdminQuestionCommands.Update(revision(body), body.has("categoryId")
                ? new Change<>(optionalId(body.get("categoryId"), "categoryId")) : null,
                changeText(body, "content"), changeText(body, "modelAnswer"), changeText(body, "hint"),
                body.has("keywords") ? new Change<>(keywords(body.get("keywords"))) : null);
        return ApiResponse.ok(commands.update(actor, id, update));
    }

    @DeleteMapping("/questions/{questionId}")
    public ApiResponse<AdminQuestionCommands.Deleted> delete(Principal principal, @PathVariable("questionId") String id) {
        return ApiResponse.ok(commands.delete(requireAdmin(principal), number(id, "questionId", 1)));
    }

    /** 인성 질문의 평가 기준 능력단위. null이면 지운다(인성 면접에 출제하지 않는다). */
    @PutMapping("/questions/{questionId}/rubric-unit")
    public ApiResponse<AdminQuestionCommands.UnitAssigned> assignRubricUnit(Principal principal,
            @PathVariable("questionId") String id, @RequestBody JsonNode body) {
        var actor = requireAdmin(principal);
        requireFields(body, "unitId");
        String unitId = text(body.get("unitId"), "unitId");
        if (unitId != null && !RUBRIC_UNITS.contains(unitId)) throw bad("unitId", "능력단위는 U1~U4 중에서 골라 주세요.");
        return ApiResponse.ok(commands.assignRubricUnit(actor, number(id, "questionId", 1), unitId));
    }

    @PatchMapping("/questions/{questionId}/review")
    public ApiResponse<?> review(Principal principal, @PathVariable("questionId") String id, @RequestBody JsonNode body) {
        var actor = requireAdmin(principal);
        requireFields(body, "decision", "expectedRevision", "reason");
        long questionId = number(id, "questionId", 1);
        long expected = revision(body);
        return switch (action(AdminQuestionDecision.class, body.get("decision"))) {
            case APPROVE -> {
                if (body.has("reason")) throw invalidAction();
                yield ApiResponse.ok(commands.approve(actor, questionId, expected));
            }
            case REJECT -> ApiResponse.ok(commands.reject(actor, questionId, expected, text(body.get("reason"), "reason")));
        };
    }

    @GetMapping("/question-reports")
    public ApiResponse<AdminQuestionQueries.Reports> reports(Principal principal, @RequestParam MultiValueMap<String, String> query) {
        var actor = requireAdmin(principal);
        Long questionId = optionalId(query, "questionId");
        if (questionId == null) requireQueryFields(query, "status", "questionStatus", "keyword", "page", "pageSize");
        else requireQueryFields(query, "questionId", "entryStatus", "entryPage", "entryPageSize");
        return ApiResponse.ok(queries.reports(actor, new AdminQuestionQueries.ReportFilter(questionId,
                optionalEnum(query, ReportState.class, "status", ReportState.PENDING),
                optionalEnum(query, Status.class, "questionStatus", null), keyword(query),
                page(query, "page", 1, Integer.MAX_VALUE), page(query, "pageSize", 10, 100),
                optionalEnum(query, ReportState.class, "entryStatus", ReportState.ALL),
                page(query, "entryPage", 1, Integer.MAX_VALUE), page(query, "entryPageSize", 20, 100))));
    }

    @PatchMapping("/question-reports/{reportId}")
    public ApiResponse<AdminQuestionCommands.Handled> handleReports(Principal principal, @PathVariable("reportId") String id,
            @RequestBody JsonNode body) {
        var actor = requireAdmin(principal);
        requireFields(body, "action", "reportIds", "reason");
        var ids = body.get("reportIds");
        if (ids == null || !ids.isArray() || ids.isEmpty() || ids.size() > 100) throw invalidSelection();
        List<Long> selected = new ArrayList<>();
        for (var entry : ids) {
            try {
                selected.add(number(text(entry, "reportIds"), "reportIds", 1));
            } catch (AdminQuestionValidationException invalid) {
                throw invalidSelection();
            }
        }
        return ApiResponse.ok(commands.handleReports(actor, number(id, "reportId", 1),
                action(AdminReportAction.class, body.get("action")), selected, text(body.get("reason"), "reason")));
    }

    private static void requireFields(JsonNode body, String... allowed) {
        requireObject(body);
        Set<String> fields = Set.of(allowed);
        for (String field : body.propertyNames()) {
            if (!fields.contains(field)) throw bad("body", "지원하지 않는 요청 항목이 있습니다.");
        }
    }

    private static void requireObject(JsonNode body) {
        if (body == null || !body.isObject()) throw bad("body", "요청 본문은 JSON 객체여야 합니다.");
    }

    private static void requireQueryFields(MultiValueMap<String, String> query, String... allowed) {
        Set<String> fields = Set.of(allowed);
        if (!fields.containsAll(query.keySet())) throw bad("query", "지원하지 않는 조회 조건이 있습니다.");
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isNull()) return null;
        if (!node.isString()) throw bad(field, "문자열을 입력해 주세요.");
        return node.stringValue();
    }

    private static Change<String> changeText(JsonNode body, String field) {
        return body.has(field) ? new Change<>(text(body.get(field), field)) : null;
    }

    private static List<String> keywords(JsonNode node) {
        if (node == null || node.isNull() || !node.isArray()) throw bad("keywords", "키워드 목록을 전달해 주세요.");
        List<String> values = new ArrayList<>();
        for (var value : node) values.add(text(value, "keywords"));
        return values;
    }

    private static Long optionalId(JsonNode node, String field) {
        String value = text(node, field);
        return value == null ? null : number(value, field, 1);
    }

    private static Long optionalId(MultiValueMap<String, String> query, String field) {
        String value = parameter(query, field);
        return value == null ? null : number(value, field, 1);
    }

    private static String parameter(MultiValueMap<String, String> query, String field) {
        var values = query.get(field);
        if (values == null) return null;
        if (values.size() != 1) throw bad(field, "조건은 한 번만 전달해 주세요.");
        return values.getFirst();
    }

    private static String keyword(MultiValueMap<String, String> query) {
        String value = QuestionText.trim(parameter(query, "keyword"));
        if (value != null && value.codePointCount(0, value.length()) > 100) throw bad("keyword", "검색어는 100자 이내로 입력해 주세요.");
        return value;
    }

    private static long revision(JsonNode body) {
        return number(text(body.get("expectedRevision"), "expectedRevision"), "expectedRevision", 0);
    }

    private static long number(String value, String field, long minimum) {
        if (value != null && value.matches("[0-9]{1,19}")) {
            try {
                long parsed = Long.parseLong(value);
                if (parsed >= minimum) return parsed;
            } catch (NumberFormatException ignored) {
                // long 범위를 벗어난 숫자는 입력 오류다.
            }
        }
        throw bad(field, "올바른 숫자를 전달해 주세요.");
    }

    private static int page(MultiValueMap<String, String> query, String field, int fallback, int maximum) {
        String value = parameter(query, field);
        if (value == null) return fallback;
        long parsed = number(value, field, 1);
        if (parsed > maximum) throw bad(field, "허용 범위를 초과했습니다.");
        return (int) parsed;
    }

    private static <T extends Enum<T>> T optionalEnum(MultiValueMap<String, String> query, Class<T> type, String field, T fallback) {
        String value = parameter(query, field);
        return value == null ? fallback : value(type, value, field);
    }

    private static <T extends Enum<T>> T value(Class<T> type, String value, String field) {
        if (value != null) {
            try {
                return Enum.valueOf(type, value);
            } catch (IllegalArgumentException ignored) {
                // 허용되지 않은 값을 응답에 노출하지 않는다.
            }
        }
        throw bad(field, "지원하는 값을 전달해 주세요.");
    }

    private static <T extends Enum<T>> T action(Class<T> type, JsonNode node) {
        if (node != null && node.isString()) {
            try {
                return Enum.valueOf(type, node.stringValue());
            } catch (IllegalArgumentException ignored) {
                // 지원하지 않는 명령은 공통 업무 코드로 처리한다.
            }
        }
        throw invalidAction();
    }

    private static AdminQuestionValidationException bad(String field, String message) {
        return new AdminQuestionValidationException(field, message);
    }

    private static CustomException invalidAction() {
        return new CustomException(ErrorCode.ADMIN_INVALID_ACTION);
    }

    private static CustomException invalidSelection() {
        return new CustomException(ErrorCode.ADMIN_INVALID_REPORT_SELECTION);
    }
}
