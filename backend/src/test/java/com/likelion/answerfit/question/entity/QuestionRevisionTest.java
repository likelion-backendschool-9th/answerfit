package com.likelion.answerfit.question.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class QuestionRevisionTest {
    private final Category category = Category.builder().major(QuestionMajor.CS).name("운영체제").build();

    @Test
    void 사용자_생성_수정_변경없음_삭제의_버전을_구분한다() {
        Question q = Question.createByUser(QuestionMajor.CS, category, "기존 질문", 1L);
        assertThat(q.getRevision()).isZero();
        assertThat(q.getInputRevision()).isZero();
        q.update(category, "기존 질문");
        assertThat(q.getRevision()).isZero();
        q.update(category, "새 질문");
        assertThat(q.getRevision()).isEqualTo(1);
        assertThat(q.getInputRevision()).isEqualTo(1);
        q.delete();
        assertThat(q.getRevision()).isEqualTo(2);
        assertThat(q.getInputRevision()).isEqualTo(2);
        assertThatThrownBy(q::delete).isInstanceOf(IllegalStateException.class);
        assertThat(q.getRevision()).isEqualTo(2);
    }

    @Test
    void 다른_미저장_분류로_변경해도_AI_입력_버전을_올린다() {
        Category other = Category.builder().major(QuestionMajor.CS).name("네트워크").build();
        Question q = Question.createByUser(QuestionMajor.CS, category, "기존 질문", 1L);
        q.update(other, "기존 질문");
        assertThat(q.getRevision()).isEqualTo(1);
        assertThat(q.getInputRevision()).isEqualTo(1);
    }

    @Test
    void 반려_재제출에서_입력이_같으면_검토_버전만_증가한다() {
        Question q = Question.createByUser(QuestionMajor.CS, category, "기존 질문", 1L);
        q.reject(2L);
        assertThat(q.getRevision()).isEqualTo(1);
        q.update(category, "기존 질문");
        assertThat(q.getRevision()).isEqualTo(2);
        assertThat(q.getInputRevision()).isZero();
    }
    @Test
    void 승인과_AI상태_숨김은_입력과_편집_버전을_구분한다() {
        Question q = Question.createByUser(QuestionMajor.CS, category, "기존 질문", 1L);
        q.approve(2L);
        assertThat(q.getRevision()).isEqualTo(1);
        assertThat(q.getInputRevision()).isEqualTo(1);
        q.failModelAnswer();
        assertThat(q.getRevision()).isEqualTo(2);
        assertThat(q.getInputRevision()).isEqualTo(1);
        q.retryModelAnswer();
        assertThat(q.getRevision()).isEqualTo(3);
        assertThat(q.getInputRevision()).isEqualTo(2);
        q.completeModelAnswer("답안");
        q.hide();
        assertThat(q.getRevision()).isEqualTo(5);
        assertThat(q.getInputRevision()).isEqualTo(2);
    }

}
