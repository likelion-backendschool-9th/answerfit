package com.likelion.answerfit.learning;

import com.likelion.answerfit.learning.adapter.out.persistence.LearningPersistenceAdapter;
import com.likelion.answerfit.interview.entity.*;
import com.likelion.answerfit.question.entity.*;
import com.likelion.answerfit.evaluation.entity.AnswerEvaluation;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.datasource.url=jdbc:h2:mem:learning;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Sql("/sql/answer-evaluation-h2.sql")
@Import(LearningPersistenceAdapter.class)
class LearningPersistenceTest {
    @Autowired EntityManager em;
    @Autowired LearningPersistenceAdapter learning;

    @Test
    void 완료평가만_회원별로_조회하고_삭제회차를_제외한다() {
        var category = Category.builder().major(QuestionMajor.CS).name("DB").build();
        em.persist(category);
        var bank = Question.createByAdmin(QuestionMajor.CS, category, "질문", "답변", "힌트", 99L);
        em.persist(bank);
        var session = InterviewSession.builder().runMode(RunMode.PRACTICE).companyType(CompanyType.PRIVATE).build();
        em.persist(session);
        em.persist(Interview.builder().session(session).usersId(1L).sectionOrder((short) 1).interviewType(InterviewType.CS).questionCount((short) 3).build());
        var question = InterviewQuestion.createFromBank(session, InterviewType.CS, (short) 1, bank.getId(), "질문", "힌트");
        em.persist(question);
        var evaluation = new AnswerEvaluation(question);
        em.persist(evaluation);
        session.startAnalyzing();
        session.complete(BigDecimal.valueOf(80));
        em.flush();
        assertThat(learning.attempts(1)).isEmpty();
        evaluation.start();
        evaluation.complete((short)80, (short)80, (short)80, "평가", List.of(), "팁", "평가", List.of(), List.of(), "model", "v1");
        em.flush();
        assertThat(learning.attempts(1)).hasSize(1);
        assertThat(learning.attempts(2)).isEmpty();
        assertThat(learning.completed(1)).hasSize(1);
        assertThat(learning.completed(2)).isEmpty();
        session.delete();
        em.flush();
        em.clear();
        assertThat(learning.attempts(1)).isEmpty();
        assertThat(learning.completed(1)).isEmpty();
    }
}
