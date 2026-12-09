package com.likelion.answerfit.document.application.port.out;

import java.time.Instant;
import java.util.List;

public interface DocumentAnalysisPort {
    record Input(
            long id,
            long groupId,
            long memberId,
            String token,
            String type,
            String source,
            String key,
            String text,
            String url) {}

    record Competency(String name, String description, String evidence) {}

    /** competencies는 직무역량, coreValues는 핵심가치다. 직무기술서가 아니면 둘 다 비어 있다. */
    record Result(String text, List<Competency> competencies, List<Competency> coreValues) {}

    List<Input> claim(long memberId, long groupId, Instant now);

    boolean start(Input input, Instant now);

    void complete(Input input, Result result);

    void fail(Input input, String message);
}
