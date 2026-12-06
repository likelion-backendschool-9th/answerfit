package com.likelion.answerfit.stats.application.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.stats.application.port.in.QuestionStatsUseCase;
import com.likelion.answerfit.stats.application.port.out.QuestionStatsReadPort;
import com.likelion.answerfit.stats.application.port.out.QuestionStatsReadPort.Asked;
import com.likelion.answerfit.user.domain.model.KoreanDate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Service
@Transactional(readOnly = true)
public class QuestionStatsService implements QuestionStatsUseCase {

    private final QuestionStatsReadPort reads;
    private final JsonMapper json;
    private final Clock clock;

    @Autowired
    public QuestionStatsService(QuestionStatsReadPort reads, JsonMapper json) {
        this(reads, json, Clock.systemUTC());
    }

    QuestionStatsService(QuestionStatsReadPort reads, JsonMapper json, Clock clock) {
        this.reads = reads;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public List<Row> questions(Kind kind, int days) {
        if (!UsageStatsService.RANGES.contains(days)) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "기간은 7·30·90일 중에서 골라 주세요.");
        }
        Instant from = KoreanDate.today(clock).minusDays(days - 1L).atStartOfDay(KoreanDate.ZONE).toInstant();
        Map<String, Tally> groups = new LinkedHashMap<>();
        for (Asked asked : reads.mainQuestionsSince(kind, from)) {
            String key = kind == Kind.EXPERIENCE ? unit(asked.rubricMeta()) : asked.bankQuestionId() == null ? null
                    : asked.bankQuestionId().toString();
            // 문제은행 밖의 인성 질문이나 단위가 없는 경험 질문은 묶을 곳이 없어 뺀다
            if (key == null) continue;
            groups.computeIfAbsent(key, ignored -> new Tally(asked.code(), asked.content())).add(asked);
        }
        List<Row> rows = new ArrayList<>();
        groups.forEach((key, tally) -> rows.add(tally.row(key)));
        rows.sort(Comparator.comparingLong(Row::asked).reversed().thenComparing(Row::key));
        return rows.size() > LIMIT ? rows.subList(0, LIMIT) : rows;
    }

    /** 경험 질문을 만들 때 AI가 고른 첫 평가 단위. 키는 docs/backend/evaluation/README.md */
    private String unit(String rubricMeta) {
        if (rubricMeta == null) return null;
        try {
            JsonNode ids = json.readTree(rubricMeta).path("rubricMeta").path("targetUnitIds");
            String id = ids.isArray() && !ids.isEmpty() ? ids.get(0).asString("") : "";
            return id.isBlank() ? null : id;
        } catch (RuntimeException broken) {
            return null;
        }
    }

    /** 사전 검사가 회피(모르겠습니다 등)나 관련 경험 없음으로 본 답 */
    private static final Set<String> UNANSWERABLE = Set.of("EVASIVE", "NO_EXPERIENCE");

    private static final class Tally {
        private final String code;
        private final String content;
        private long asked;
        private long answered;
        private long evasive;
        private long scored;
        private long scoreSum;

        Tally(String code, String content) {
            this.code = code;
            this.content = content;
        }

        void add(Asked row) {
            asked++;
            if (row.answered()) {
                answered++;
                // 녹음·인식 문제(STT_NOISE)와 주제 이탈(OFF_TOPIC)은 질문이 어려워 답하지 못한 것이 아니라 뺀다
                if (row.precheck() != null && UNANSWERABLE.contains(row.precheck())) evasive++;
            }
            if (row.score() != null) {
                scored++;
                scoreSum += row.score();
            }
        }

        Row row(String key) {
            return new Row(key, code, content, asked, answered, evasive, scored,
                    scored == 0 ? null : Math.round(scoreSum * 10.0 / scored) / 10.0);
        }
    }
}
