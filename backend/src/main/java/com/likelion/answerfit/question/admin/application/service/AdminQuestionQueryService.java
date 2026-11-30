package com.likelion.answerfit.question.admin.application.service;

import java.util.Objects;

import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionActor;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries;
import com.likelion.answerfit.question.admin.application.port.out.AdminQuestionReadPort;

public final class AdminQuestionQueryService implements AdminQuestionQueries {

    private final AdminQuestionReadPort read;

    public AdminQuestionQueryService(AdminQuestionReadPort read) {
        this.read = read;
    }

    @Override
    public Questions questions(AdminQuestionActor actor, QuestionFilter filter) {
        Objects.requireNonNull(actor);
        return read.questions(filter);
    }

    @Override
    public Reports reports(AdminQuestionActor actor, ReportFilter filter) {
        Objects.requireNonNull(actor);
        return read.reports(filter);
    }
}
