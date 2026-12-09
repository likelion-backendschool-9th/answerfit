package com.likelion.answerfit.question.admin.application.port.out;

import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries.QuestionFilter;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries.Questions;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries.ReportFilter;
import com.likelion.answerfit.question.admin.application.port.in.AdminQuestionQueries.Reports;

public interface AdminQuestionReadPort {
    Questions questions(QuestionFilter filter);
    Reports reports(ReportFilter filter);
}
