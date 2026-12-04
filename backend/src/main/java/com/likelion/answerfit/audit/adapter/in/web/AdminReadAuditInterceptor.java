package com.likelion.answerfit.audit.adapter.in.web;

import java.security.Principal;
import java.util.Map;

import org.springframework.web.servlet.HandlerInterceptor;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminRead;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/** 회원 개인정보가 담긴 관리자 목록을 GET으로 받기 전에 관리자 이력에 남긴다. docs/backend/audit/README.md */
public class AdminReadAuditInterceptor implements HandlerInterceptor {

    /** 주소와 그 목록의 조치. 통계·오류 로그·이력은 개인정보가 거의 없어 남기지 않는다 */
    static final Map<String, AdminAction> LISTS = Map.of(
            "/api/v1/admin/members", AdminAction.MEMBER_LIST_VIEW,
            "/api/v1/admin/admins", AdminAction.ADMIN_LIST_VIEW,
            "/api/v1/admin/questions", AdminAction.QUESTION_LIST_VIEW,
            "/api/v1/admin/question-reports", AdminAction.REPORT_LIST_VIEW);

    private final RecordAdminRead reads;

    public AdminReadAuditInterceptor(RecordAdminRead reads) {
        this.reads = reads;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        AdminAction action = "GET".equals(request.getMethod()) ? LISTS.get(request.getRequestURI()) : null;
        Principal principal = request.getUserPrincipal();
        // 관리자 체인을 통과한 요청만 온다. 이름은 회원 ID다
        if (action != null && principal != null && principal.getName().matches("[1-9][0-9]{0,18}")) {
            reads.recordRead(Long.parseLong(principal.getName()), action, request.getQueryString());
        }
        return true;
    }
}
