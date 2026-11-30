package com.likelion.answerfit.question.dto.request;

import tools.jackson.databind.JsonNode;

final class QuestionRequestJson {
    private QuestionRequestJson() {
    }

    static Long categoryId(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isIntegralNumber() && value.canConvertToLong()) {
            return value.longValue();
        }
        if (value.isString() && value.stringValue().matches("[0-9]+")) {
            return Long.valueOf(value.stringValue());
        }
        throw new IllegalArgumentException("카테고리 ID는 정수 또는 숫자 문자열이어야 합니다.");
    }

    static String content(JsonNode value) {
        if (value == null || value.isNull()) {
            return null;
        }
        if (value.isString()) {
            return value.stringValue();
        }
        throw new IllegalArgumentException("질문 내용은 문자열이어야 합니다.");
    }
}
