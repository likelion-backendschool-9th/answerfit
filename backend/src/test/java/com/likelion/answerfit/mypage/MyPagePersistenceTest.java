package com.likelion.answerfit.mypage;

import com.likelion.answerfit.mypage.adapter.out.persistence.MyPagePersistenceAdapter;
import com.likelion.answerfit.interview.entity.*;
import com.likelion.answerfit.question.entity.*;
import com.likelion.answerfit.document.entity.DocumentGroup;
import com.likelion.answerfit.evaluation.entity.AnswerEvaluation;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import static org.assertj.core.api.Assertions.assertThat;

@DataJpaTest(properties = "spring.datasource.url=jdbc:h2:mem:mypage;MODE=PostgreSQL;DB_CLOSE_DELAY=-1")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Sql("/sql/evaluation-h2.sql")
@Import(MyPagePersistenceAdapter.class)
class MyPagePersistenceTest {
    @Autowired EntityManager em;
    @Autowired MyPagePersistenceAdapter data;
    private InterviewSession session(long owner, boolean complete) {
        var session = InterviewSession.builder().runMode(RunMode.REAL).companyType(CompanyType.PRIVATE).build();
        em.persist(session);
        var group = DocumentGroup.builder().userId(owner).name("지원서").build();
        em.persist(group);
        var cs = Interview.builder().session(session).usersId(owner).sectionOrder((short)1)
            .interviewType(InterviewType.CS).questionCount((short)3).documentGroupId(group.getId()).build();
        var personality = Interview.builder().session(session).usersId(owner).sectionOrder((short)2)
            .interviewType(InterviewType.PERSONALITY).questionCount((short)3).build();
        em.persist(cs); em.persist(personality);
        if (complete) {
            cs.recordResult(null, null, null, BigDecimal.valueOf(90));
            personality.recordResult(null, null, null, BigDecimal.valueOf(50));
            session.startAnalyzing(); session.complete(BigDecimal.valueOf(70));
        }
        return session;
    }

    @Test
    void 복합회차는_하나로_묶고_완료한_내기록만_읽는다() {
        var mine = session(1, true);
        session(1, false); session(2, true);
        var deleted = session(1, true); deleted.delete();
        em.flush(); em.clear();
        var records = data.records(1);
        assertThat(records).hasSize(1);
        assertThat(records.getFirst().id()).isEqualTo(mine.getId().toString());
        assertThat(records.getFirst().count()).isEqualTo(6);
        assertThat(records.getFirst().score()).isEqualTo(70);
        assertThat(records.getFirst().sections()).extracting(section -> section.score()).containsExactly(90L, 50L);
        assertThat(records.getFirst().groupName()).isEqualTo("지원서");
        assertThat(records.getFirst().deleteAfter()).isNull();
        assertThat(data.records(3)).isEmpty();
    }

    @Test
    void 내질문과_공개된_좋아요질문을_분리한다() {
        var category = Category.builder().major(QuestionMajor.CS).name("DB").build(); em.persist(category);
        var pending = Question.createByUser(QuestionMajor.CS, category, "승인 전 내 질문", 1L); em.persist(pending);
        var otherPending = Question.createByUser(QuestionMajor.CS, category, "남의 질문", 2L); em.persist(otherPending);
        var approved = Question.createByAdmin(QuestionMajor.CS, category, "공개 질문", "답변", "힌트", 99L); em.persist(approved);
        var hidden = Question.createByAdmin(QuestionMajor.CS, category, "숨김 질문", "답변", "힌트", 99L); em.persist(hidden);
        em.flush(); em.persist(QuestionLike.create(1L, approved)); em.persist(QuestionLike.create(1L, hidden)); hidden.hide();
        em.flush(); em.clear();
        assertThat(data.questions(1, false)).extracting(q -> q.text()).containsExactly("승인 전 내 질문");
        assertThat(data.questions(1, true)).extracting(q -> q.text()).containsExactly("공개 질문");
        assertThat(data.questions(2, true)).isEmpty();
    }

    @Test
    void 면접질문좋아요는_소유권을_확인하고_중복요청을_허용한다() {
        var session = session(1, true);
        var question = InterviewQuestion.createGenerated(session, InterviewType.CS, (short)1, "질문", "의도", "힌트", null);
        em.persist(question); em.flush();
        assertThat(data.likeAnswer(2, question.getId(), true)).isFalse();
        assertThat(data.likeAnswer(1, question.getId(), true)).isTrue();
        assertThat(data.likeAnswer(1, question.getId(), true)).isTrue();
        assertThat(data.answers(1)).hasSize(1);
        assertThat(data.answers(1).getFirst().score()).isNull();
        assertThat(data.answers(2)).isEmpty();
        assertThat(data.likeAnswer(1, question.getId(), false)).isTrue();
        assertThat(data.likeAnswer(1, question.getId(), false)).isTrue();
        assertThat(data.answers(1)).isEmpty();
        data.likeAnswer(1, question.getId(), true);
        session.delete(); em.flush(); em.clear();
        assertThat(data.answers(1)).isEmpty();
        assertThat(data.likeAnswer(1, question.getId(), true)).isFalse();
    }
}
