package com.likelion.answerfit.stats.adapter.out.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import com.likelion.answerfit.stats.application.port.in.QuestionStatsUseCase.Kind;
import com.likelion.answerfit.stats.application.port.out.QuestionStatsReadPort;

/** 면접 질문·평가·문제은행 표를 읽기만 한다 */
@Component
class JdbcQuestionStatsReader implements QuestionStatsReadPort {

    private final NamedParameterJdbcTemplate jdbc;

    JdbcQuestionStatsReader(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<Asked> mainQuestionsSince(Kind kind, Instant from) {
        // shortcut: 기간 안의 메인 질문을 모두 읽어 서버에서 묶는다. 90일 출제가 수십만 건이 되면 SQL에서 묶는다
        return jdbc.query("""
                select iq.bank_question_id, b.source as bank_source, coalesce(b.content, iq.question_text) as content,
                       iq.rubric_meta, iq.answered_at, iq.answer_precheck, e.total_score
                from interview_questions iq
                left join questions b on b.id = iq.bank_question_id
                left join answer_evaluations e on e.question_id = iq.id and e.status = 'DONE'
                where iq.main_question_id is null and iq.interview_type = :kind and iq.asked_at >= :from
                """, Map.of("kind", kind.name(), "from", Timestamp.from(from)), (rs, row) -> {
            Long bankId = rs.getObject("bank_question_id", Long.class);
            String source = rs.getString("bank_source");
            return new Asked(bankId, bankId == null ? null : code(source, bankId), bankId == null ? null : rs.getString("content"),
                    rs.getString("rubric_meta"), rs.getTimestamp("answered_at") != null, rs.getString("answer_precheck"),
                    rs.getObject("total_score", Integer.class));
        });
    }

    /** 질문 관리 화면과 같은 코드다(AdminQuestionReads). 질문이 지워져 출처를 모르면 null이다 */
    private static String code(String source, long id) {
        if (source == null) return null;
        return ("ADMIN".equals(source) ? "Q-" : "U-") + String.format(Locale.ROOT, "%04d", id);
    }
}
