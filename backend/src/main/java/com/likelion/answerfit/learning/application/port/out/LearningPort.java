package com.likelion.answerfit.learning.application.port.out;

import java.time.Instant;
import java.util.List;
import com.likelion.answerfit.learning.domain.model.Learning.Attempt;

public interface LearningPort {
    List<Attempt> attempts(long memberId);
    List<Instant> completed(long memberId);
}
