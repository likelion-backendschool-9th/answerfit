package com.likelion.answerfit.mypage;

import com.likelion.answerfit.mypage.adapter.out.persistence.MyPagePersistenceAdapter;
import com.likelion.answerfit.document.adapter.out.persistence.DocumentGroupPersistenceAdapter;
import com.likelion.answerfit.interview.adapter.out.persistence.InterviewResultPersistenceAdapter;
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
@Sql("/sql/answer-evaluation-h2.sql")
@Import({MyPagePersistenceAdapter.class, DocumentGroupPersistenceAdapter.class, InterviewResultPersistenceAdapter.class})
class MyPagePersistenceTest {
    @Autowired EntityManager em;
    @Autowired MyPagePersistenceAdapter data;
    @Autowired DocumentGroupPersistenceAdapter groups;
    @Autowired InterviewResultPersistenceAdapter results;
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

    @Test
    void 서류그룹의_수정삭제는_본인만_가능하고_면접기록은_남는다() {
        var session = session(1, true);
        var group = em.createQuery("select g from DocumentGroup g where g.userId = 1", DocumentGroup.class).getSingleResult();
        var text = com.likelion.answerfit.document.entity.Document.createFromText(1L, group,
            com.likelion.answerfit.document.entity.DocType.COVER_LETTER, "자기소개", "본문");
        em.persist(text); em.flush();
        assertThat(groups.list(1)).hasSize(1);
        assertThat(groups.list(1).getFirst().files()).hasSize(1);
        assertThat(groups.list(2)).isEmpty();
        assertThat(groups.rename(2, group.getId(), "남의 이름")).isFalse();
        assertThat(groups.delete(2, group.getId())).isFalse();
        assertThat(groups.rename(1, group.getId(), "새 이름")).isTrue();
        assertThat(groups.list(1).getFirst().name()).isEqualTo("새 이름");
        assertThat(groups.delete(1, group.getId())).isTrue();
        em.flush(); em.clear();
        assertThat(groups.list(1)).isEmpty();
        assertThat(data.records(1)).hasSize(1);
        assertThat(em.find(com.likelion.answerfit.document.entity.Document.class, text.getId())).isNull();
    }

    @Test
    void 결과는_저장된_평가와_꼬리질문을_반환하고_미측정은_null이다() {
        var session = session(1, true);
        var main = InterviewQuestion.createGenerated(session, InterviewType.CS, (short)1, "메인 질문", "의도", "힌트", null);
        em.persist(main);
        var follow = InterviewQuestion.createFollowUp(main, (short)2, "꼬리 질문", "의도", "힌트"); em.persist(follow);
        main.recordAnswer("실제 답변", null, null, (short)90, null);
        var first = new AnswerEvaluation(main); em.persist(first); first.start();
        first.complete((short)90, (short)70, (short)80, "실제 피드백", List.of("학습키워드"), "실제 팁", "시선 미측정",
            List.of("누락"), List.of("포함"), "test", "v1");
        em.flush();
        assertThat(results.get(1, session.getId()).orElseThrow().state()).isEqualTo("done");
        assertThat(results.progress(1, session.getId()).orElseThrow().percent()).isEqualTo(100);
        var second = new AnswerEvaluation(follow); em.persist(second); second.start();
        second.complete((short)70, (short)70, (short)70, "꼬리 피드백", List.of(), "팁", "미측정", List.of(), List.of(), "test", "v1");
        em.flush(); em.clear();
        assertThat(results.get(2, session.getId())).isEmpty();
        var result = results.get(1, session.getId()).orElseThrow();
        assertThat(result.state()).isEqualTo("done");
        assertThat(results.progress(1, session.getId()).orElseThrow().percent()).isEqualTo(100);
        assertThat(results.progress(2, session.getId())).isEmpty();
        assertThat(result.result().items()).extracting(i -> i.label()).containsExactly("Q1", "Q1-1");
        assertThat(result.result().items().getFirst().transcript()).isEqualTo("실제 답변");
        assertThat(result.result().items().getFirst().gaze()).isNull();
        assertThat(result.result().items().get(1).seconds()).isNull();
        assertThat(results.rename(2, session.getId(), "남의 제목")).isFalse();
        assertThat(results.rename(1, session.getId(), "새 제목")).isTrue();
        assertThat(results.get(1, session.getId()).orElseThrow().result().title()).isEqualTo("새 제목");
    }
    @Test
    void 완료회차는_실패하거나_없는_평가도_결과와_진행률을_반환한다() {
        var session = session(1, true);
        var failed = InterviewQuestion.createGenerated(session, InterviewType.CS, (short) 1, "실패 질문", "의도", "힌트", null);
        var missing = InterviewQuestion.createGenerated(session, InterviewType.CS, (short) 2, "평가 없는 질문", "의도", "힌트", null);
        em.persist(failed);
        em.persist(missing);
        failed.recordAnswer("남겨둔 답변", null, null, (short) 90, null);
        var evaluation = new AnswerEvaluation(failed);
        em.persist(evaluation);
        evaluation.start();
        evaluation.fail("비공개 제공자 오류");
        em.flush();
        em.clear();
        var view = results.get(1, session.getId()).orElseThrow();
        assertThat(view.state()).isEqualTo("done");
        assertThat(view.result().items()).hasSize(2);
        assertThat(view.result().items()).allSatisfy(item -> {
            assertThat(item.score()).isNull();
            assertThat(item.accuracy()).isNull();
            assertThat(item.comment()).isEqualTo("평가하지 못했어요.");
            assertThat(item.keywords()).isEmpty();
        });
        assertThat(view.result().items().getFirst().transcript()).isEqualTo("남겨둔 답변");
        assertThat(results.progress(1, session.getId()).orElseThrow().percent()).isEqualTo(100);
        assertThat(results.get(2, session.getId())).isEmpty();
    }
    @Test
    void 완료됐어도_질문이_없는_회차는_빈_결과로_보내지_않는다() {
        var session = session(1, true);
        em.flush();
        assertThat(results.get(1, session.getId())).isEmpty();
        assertThat(results.progress(1, session.getId()).orElseThrow().percent()).isEqualTo(100);
    }
    @Test
    void 분석중인_회차는_평가가_실패해도_완료로_만들지_않는다() {
        var session = session(1, false);
        session.startAnalyzing();
        var question = InterviewQuestion.createGenerated(session, InterviewType.CS, (short) 1, "질문", "의도", "힌트", null);
        em.persist(question);
        var evaluation = new AnswerEvaluation(question);
        em.persist(evaluation);
        evaluation.start();
        evaluation.fail("비공개 오류");
        em.flush();
        assertThat(results.get(1, session.getId()).orElseThrow().state()).isEqualTo("analyzing");
        assertThat(results.progress(1, session.getId()).orElseThrow().percent()).isLessThan(100);
    }
    @Test
    void 최신평가의_DONE_상태여도_점수가_null인_결과를_반환한다() {
        var session = session(1, true);
        var question = InterviewQuestion.createGenerated(session, InterviewType.CS, (short) 1, "질문", "의도", "힌트", null);
        em.persist(question);
        var evaluation = new AnswerEvaluation(question);
        em.persist(evaluation);
        evaluation.start();
        evaluation.complete(null, null, null, "점수 없는 판정", List.of(), "", "", List.of(), List.of(), "test", "v1");
        em.flush();
        var item = results.get(1, session.getId()).orElseThrow().result().items().getFirst();
        assertThat(item.score()).isNull();
        assertThat(item.accuracy()).isNull();
        assertThat(item.comment()).isEqualTo("점수 없는 판정");
    }

    @Test
    void 분석에_실패한_회차는_실패로_알린다() {
        var failed = session(1, false);
        em.persist(InterviewQuestion.createGenerated(failed, InterviewType.CS, (short) 1, "메인 질문", "의도", "힌트", null));
        failed.startAnalyzing();
        failed.failAnalysis();
        em.flush();
        assertThat(results.get(1, failed.getId()).orElseThrow().state()).isEqualTo("failed");
        assertThat(results.progress(1, failed.getId()).orElseThrow().failed()).isTrue();
        assertThat(results.progress(1, session(1, true).getId()).orElseThrow().failed()).isFalse();
    }

    @Test
    void 내질문은_카테고리ID를_유지하고_반려일을_승인일로_표시하지_않는다() {
        var category=Category.builder().major(QuestionMajor.CS).name("DB").build(); em.persist(category);
        var rejected=Question.createByUser(QuestionMajor.CS,category,"반려된 내 질문",1L);em.persist(rejected);rejected.reject(99L);
        em.flush();em.clear();
        var json=tools.jackson.databind.json.JsonMapper.builder().build().valueToTree(data.questions(1,false).getFirst());
        assertThat(json.path("categoryId").asText()).isEqualTo(category.getId().toString());
        assertThat(json.path("approvedOn").isNull()).isTrue();
        assertThat(json.path("reviewedOn").asText()).isNotEmpty();
        assertThat(data.questions(2,false)).isEmpty();
    }

    @Test
    void 타입프로젝션은_내질문과_좋아요의_열과_개인상태를_구분한다() {
        var category = Category.builder().major(QuestionMajor.CS).name("네트워크").build();
        em.persist(category);
        var question = Question.createByUser(QuestionMajor.CS, category, "프로젝션 내용", 2L);
        em.persist(question);
        question.approve(99L);
        em.persist(QuestionLike.create(1L, question));
        em.persist(QuestionLike.create(2L, question));
        em.persist(QuestionReport.builder().question(question).reporterId(1L).reasonType(ReportReasonType.WRONG_QUESTION).build());
        em.flush();
        em.clear();
        var liked = data.questions(1, true).getFirst();
        assertThat(liked.id()).isEqualTo(question.getId().toString());
        assertThat(liked.kind()).isEqualTo("cs");
        assertThat(liked.category()).isEqualTo("네트워크");
        assertThat(liked.categoryId()).isEqualTo(category.getId().toString());
        assertThat(liked.text()).isEqualTo("프로젝션 내용");
        assertThat(liked.likes()).isEqualTo(2);
        assertThat(liked.liked()).isTrue();
        assertThat(liked.mine()).isFalse();
        assertThat(liked.reported()).isTrue();
        assertThat(liked.status()).isEqualTo("approved");
        assertThat(liked.createdOn()).isNotBlank();
        assertThat(liked.approvedOn()).isEqualTo(liked.reviewedOn()).isNotBlank();
        assertThat(data.questions(1, false)).isEmpty();
        var own = data.questions(2, false).getFirst();
        assertThat(own.mine()).isTrue();
        assertThat(own.reported()).isFalse();
        assertThat(data.questions(3, true)).isEmpty();
    }
    @Test
    void 카테고리가_없는_인성질문도_프로젝션에서_null을_유지한다() {
        var question = Question.createByAdmin(QuestionMajor.PERSONALITY, null, "인성 질문", "답변", "힌트", 99L);
        em.persist(question);
        em.persist(QuestionLike.create(1L, question));
        em.flush();
        em.clear();
        var result = data.questions(1, true).getFirst();
        assertThat(result.categoryId()).isNull();
        assertThat(result.category()).isEqualTo("인성");
        assertThat(result.kind()).isEqualTo("personality");
        assertThat(result.likes()).isEqualTo(1);
    }
}
