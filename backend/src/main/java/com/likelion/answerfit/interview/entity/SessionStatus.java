package com.likelion.answerfit.interview.entity;

public enum SessionStatus {
    IN_PROGRESS,
    ANALYZING,
    // 자동 재시도 뒤에도 평가에 실패했다. 사용자가 다시 분석을 요청하면 ANALYZING으로 돌아간다.
    ANALYSIS_FAILED,
    COMPLETED,
    CANCELLED
}
