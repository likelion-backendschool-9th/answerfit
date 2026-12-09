package com.likelion.answerfit.learning.application.port.in;

import com.likelion.answerfit.learning.domain.model.Learning;

public interface LearningUseCase {
    Learning get(long memberId);
}
