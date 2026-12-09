package com.likelion.answerfit.global.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

    // ===== GLOBAL: 모든 서비스 공통 =====
    INVALID_INPUT(ErrorDomain.GLOBAL, "101", HttpStatus.BAD_REQUEST, "잘못된 입력값입니다."),
    SERVER_ERROR(ErrorDomain.GLOBAL, "102", HttpStatus.INTERNAL_SERVER_ERROR, "서버 내부 오류가 발생했습니다."),
    API_NOT_FOUND(ErrorDomain.GLOBAL, "103", HttpStatus.NOT_FOUND, "요청한 API를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(ErrorDomain.GLOBAL, "104", HttpStatus.METHOD_NOT_ALLOWED, "지원하지 않는 요청 방식입니다."),
    UNSUPPORTED_MEDIA_TYPE(ErrorDomain.GLOBAL, "105", HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 Content-Type입니다."),

    // ===== SECURITY: 인증·인가 =====
    // 1xx: 일반
    UNAUTHORIZED(ErrorDomain.SECURITY, "101", HttpStatus.UNAUTHORIZED, "인증 자격 증명이 유효하지 않습니다."),
    FORBIDDEN(ErrorDomain.SECURITY, "102", HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),

    // 2xx: 리프레시 토큰
    REFRESH_TOKEN_MISSING(ErrorDomain.SECURITY, "201", HttpStatus.UNAUTHORIZED, "리프레시 토큰이 없습니다."),
    REFRESH_TOKEN_EXPIRED(ErrorDomain.SECURITY, "202", HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다. 다시 로그인해 주세요."),
    REFRESH_TOKEN_INVALID(ErrorDomain.SECURITY, "203", HttpStatus.UNAUTHORIZED, "유효하지 않은 리프레시 토큰입니다."),

    // ===== BUSINESS =====
    // 1xx: 회원가입·로그인·계정
    LOGIN_FAILED(ErrorDomain.BUSINESS, "101", HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 일치하지 않습니다."),
    LOGIN_PROVIDER_MISMATCH(ErrorDomain.BUSINESS, "102", HttpStatus.UNAUTHORIZED, "접근하신 로그인 방식이 유효하지 않습니다."),
    USER_NOT_FOUND(ErrorDomain.BUSINESS, "103", HttpStatus.NOT_FOUND, "존재하지 않는 회원입니다."),
    DUPLICATE_EMAIL(ErrorDomain.BUSINESS, "104", HttpStatus.CONFLICT, "이미 사용 중인 이메일입니다."),
    DUPLICATE_NICKNAME(ErrorDomain.BUSINESS, "105", HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다."),
    REQUIRED_CONSENT_MISSING(ErrorDomain.BUSINESS, "106", HttpStatus.BAD_REQUEST, "필수 약관에 모두 동의해야 가입할 수 있습니다."),
    DUPLICATE_CONSENT_TYPE(ErrorDomain.BUSINESS, "107", HttpStatus.BAD_REQUEST, "같은 약관 항목이 중복으로 전달되었습니다."),
    EMAIL_NOT_VERIFIED(ErrorDomain.BUSINESS, "108", HttpStatus.FORBIDDEN, "소셜 계정의 이메일 인증을 마친 뒤 다시 시도해 주세요."),
    EMAIL_ALREADY_REGISTERED(ErrorDomain.BUSINESS, "109", HttpStatus.CONFLICT, "이메일로 가입한 계정이에요. 이메일로 로그인해 주세요."),
    SUSPENDED(ErrorDomain.BUSINESS, "110", HttpStatus.FORBIDDEN, "이용이 정지된 계정이에요."),
    WITHDRAWN(ErrorDomain.BUSINESS, "111", HttpStatus.FORBIDDEN, "탈퇴한 계정이에요."),
    PASSWORD_MISMATCH(ErrorDomain.BUSINESS, "112", HttpStatus.BAD_REQUEST, "현재 비밀번호가 맞지 않아요."),
    PASSWORD_NOT_SET(ErrorDomain.BUSINESS, "113", HttpStatus.CONFLICT, "소셜 로그인으로 가입한 계정은 비밀번호가 없어요."),
    CANNOT_SUSPEND_SELF(ErrorDomain.BUSINESS, "114", HttpStatus.CONFLICT, "자기 자신은 이용 정지할 수 없어요."),
    ALREADY_SUSPENDED(ErrorDomain.BUSINESS, "115", HttpStatus.CONFLICT, "이미 이용 정지된 회원이에요."),
    NOT_SUSPENDED(ErrorDomain.BUSINESS, "116", HttpStatus.CONFLICT, "이용 정지된 회원이 아니에요."),
    CANNOT_REVOKE_SELF(ErrorDomain.BUSINESS, "117", HttpStatus.CONFLICT, "자기 자신은 관리자에서 해제할 수 없어요."),
    ALREADY_ADMIN(ErrorDomain.BUSINESS, "118", HttpStatus.CONFLICT, "이미 관리자인 회원이에요."),
    NOT_ADMIN(ErrorDomain.BUSINESS, "119", HttpStatus.CONFLICT, "관리자가 아닌 회원이에요."),

    // 2xx: 관리자 문제은행
    ADMIN_QUESTION_NOT_FOUND(ErrorDomain.BUSINESS, "301", HttpStatus.NOT_FOUND, "질문을 찾을 수 없습니다."),
    ADMIN_REPORT_NOT_FOUND(ErrorDomain.BUSINESS, "302", HttpStatus.NOT_FOUND, "신고를 찾을 수 없습니다."),
    ADMIN_QUESTION_STATE_CHANGED(ErrorDomain.BUSINESS, "303", HttpStatus.CONFLICT, "질문의 상태가 변경되었습니다. 다시 확인해 주세요."),
    ADMIN_REPORT_ALREADY_HANDLED(ErrorDomain.BUSINESS, "304", HttpStatus.CONFLICT, "이미 처리된 신고가 있습니다. 다시 확인해 주세요."),
    ADMIN_REVISION_CONFLICT(ErrorDomain.BUSINESS, "305", HttpStatus.CONFLICT, "질문 내용이 변경되었습니다. 최신 내용을 확인해 주세요."),
    ADMIN_INVALID_CATEGORY(ErrorDomain.BUSINESS, "306", HttpStatus.BAD_REQUEST, "올바른 카테고리를 선택해 주세요."),
    ADMIN_INVALID_REPORT_SELECTION(ErrorDomain.BUSINESS, "307", HttpStatus.BAD_REQUEST, "같은 질문의 처리할 신고를 선택해 주세요."),
    ADMIN_INVALID_ACTION(ErrorDomain.BUSINESS, "308", HttpStatus.BAD_REQUEST, "올바른 작업을 선택해 주세요."),

    // 2xx: 경험
    EXPERIENCE_NOT_FOUND(ErrorDomain.BUSINESS, "201", HttpStatus.NOT_FOUND, "경험을 찾을 수 없어요."),

    // 4xx: 공지사항
    NOTICE_NOT_FOUND(ErrorDomain.BUSINESS, "401", HttpStatus.NOT_FOUND, "공지를 찾을 수 없어요."),

    // 5xx: 인앱 알림
    NOTIFICATION_NOT_FOUND(ErrorDomain.BUSINESS, "501", HttpStatus.NOT_FOUND, "알림을 찾을 수 없어요."),
    NOTIFICATION_STREAM_BUSY(ErrorDomain.BUSINESS, "502", HttpStatus.SERVICE_UNAVAILABLE, "알림 연결이 많아요. 잠시 뒤 다시 시도해 주세요."),

    // 6xx: 면접 진행·평가
    INTERVIEW_STATE_CONFLICT(ErrorDomain.BUSINESS, "601", HttpStatus.CONFLICT, "면접 상태가 바뀌었어요. 다시 확인해 주세요."),
    INTERVIEW_LIMIT_REACHED(ErrorDomain.BUSINESS, "602", HttpStatus.CONFLICT, "볼 수 있는 면접을 모두 봤어요."),

    // ===== INFRA: 외부 연동 =====
    // 1xx: 소셜 로그인 제공자(카카오·구글·GitHub). detail에 제공자 이름을 넣은 문장을 쓴다
    SOCIAL_AUTH_FAILED(ErrorDomain.INFRA, "101", HttpStatus.BAD_REQUEST, "소셜 로그인 인증에 실패했어요. 다시 시도해 주세요."),
    SOCIAL_UNAVAILABLE(ErrorDomain.INFRA, "102", HttpStatus.BAD_GATEWAY, "소셜 로그인 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요."),
    SOCIAL_NOT_CONFIGURED(ErrorDomain.INFRA, "103", HttpStatus.SERVICE_UNAVAILABLE, "소셜 로그인이 아직 설정되지 않았어요."),

    // 2xx: 문제은행 답안 생성 연동
    QUESTION_AI_NOT_CONFIGURED(ErrorDomain.INFRA, "201", HttpStatus.SERVICE_UNAVAILABLE, "문제은행 답안 생성이 아직 설정되지 않았어요."),
    QUESTION_AI_UNAVAILABLE(ErrorDomain.INFRA, "202", HttpStatus.BAD_GATEWAY, "답안 생성 서버와 연결하지 못했어요. 잠시 뒤 다시 시도해 주세요."),

    // 3xx: AI 서버 상태(AI 토큰 관리)
    AI_STATUS_UNAVAILABLE(ErrorDomain.INFRA, "301", HttpStatus.BAD_GATEWAY, "AI 서버에 닿지 못해 API 키를 확인하지 못했어요. 잠시 뒤 다시 시도해 주세요."),

    // 4xx: PT 면접 기사 검색(네이버 뉴스)
    PT_ARTICLES_UNAVAILABLE(ErrorDomain.INFRA, "401", HttpStatus.SERVICE_UNAVAILABLE, "PT 기사를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요."),
    PT_TASKS_UNAVAILABLE(ErrorDomain.INFRA, "402", HttpStatus.SERVICE_UNAVAILABLE, "PT 발표 과제를 불러오지 못했어요. 잠시 뒤 다시 시도해 주세요.");


    private final static String SERVICE_DOMAIN = "BACKEND";
    private final ErrorDomain domain;       // 도메인 (GLOBAL, SECURITY, BUSINESS, INFRA)
    private final String sequence;          // 도메인 안의 순번 (101, 102 등). 백의 자리가 대역이다 (예: BUSINESS 1xx = 계정)
    private final HttpStatus httpStatus;    // HTTP 상태 코드 (400, 401 등)
    private final String message;           // 클라이언트용 메시지

    ErrorCode(ErrorDomain domain, String sequence, HttpStatus httpStatus, String message) {
        this.domain = domain;
        this.sequence = sequence;
        this.httpStatus = httpStatus;
        this.message = message;
    }

    public String getCode() { return SERVICE_DOMAIN+"-"+domain+"-"+sequence; }
    public String getMessage() { return message; }
    public HttpStatus getHttpStatus() { return httpStatus; }

    enum ErrorDomain {
        GLOBAL,
        SECURITY,
        BUSINESS,
        INFRA
    }
}
