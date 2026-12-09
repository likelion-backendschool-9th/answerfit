package com.likelion.answerfit.stats.application.port.out;

import java.time.Instant;
import java.util.List;

import com.likelion.answerfit.stats.application.port.in.QuestionStatsUseCase.Kind;

public interface QuestionStatsReadPort {

    /** from 이후에 낸 그 유형의 메인 질문. 회원이 지운 회차도 넣는다 */
    List<Asked> mainQuestionsSince(Kind kind, Instant from);

    /**
     * bankQuestionId·code·content는 문제은행 질문일 때만 있다. content는 지금 질문 내용이고 질문이 없으면 출제 때 내용이다.
     * rubricMeta는 interview_questions.rubric_meta 그대로다. score는 평가를 마쳤을 때만 있다
     */
    record Asked(Long bankQuestionId, String code, String content, String rubricMeta, boolean answered, String precheck,
            Integer score) {
    }
}
