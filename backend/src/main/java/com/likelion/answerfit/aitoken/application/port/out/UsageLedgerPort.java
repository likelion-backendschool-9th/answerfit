package com.likelion.answerfit.aitoken.application.port.out;

import java.time.Instant;
import java.util.List;

import com.likelion.answerfit.aitoken.application.port.out.LlmStatusPort.TaskUsage;

/** AI 서버에서 가져온 사용량을 시간(UTC 정시) 단위로 더해 둔다 */
public interface UsageLedgerPort {

    /** hour는 정시다. 같은 시간·제공자·작업이면 더한다 */
    void add(Instant hour, List<TaskUsage> usage);

    /** [from, to) 시간의 행 */
    List<HourUsage> rows(Instant from, Instant to);

    record HourUsage(Instant hour, TaskUsage usage) {
    }
}
