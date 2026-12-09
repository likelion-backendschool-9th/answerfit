package com.likelion.answerfit.document.analysis;
import com.likelion.answerfit.document.adapter.out.persistence.DocumentAnalysisPersistenceAdapter;
import com.likelion.answerfit.document.application.port.out.DocumentAnalysisPort;
import com.likelion.answerfit.document.entity.*;
import com.likelion.answerfit.global.exception.CustomException;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import static org.assertj.core.api.Assertions.*;
@DataJpaTest
@Import({DocumentAnalysisPersistenceAdapter.class, com.likelion.answerfit.document.adapter.out.persistence.DocumentGroupPersistenceAdapter.class})
class DocumentAnalysisPersistenceTest {
    @Autowired EntityManager em;
    @Autowired DocumentAnalysisPort data;
    @Autowired com.likelion.answerfit.document.application.port.out.DocumentGroupPort groups;
    private DocumentGroup group() {
        var group=DocumentGroup.builder().userId(1L).name("분석").build(); em.persist(group);
        em.persist(Document.createFromText(1L,group,DocType.JOB_DESCRIPTION,"JD","Java 개발")); em.flush(); return group;
    }
    private DocumentAnalysisPort.Result result() {
        return new DocumentAnalysisPort.Result("Java 개발", List.of(new DocumentAnalysisPort.Competency("Java","개발 역량","Java")),
            List.of(new DocumentAnalysisPort.Competency("고객 중심","고객 가치","개발")));
    }
    @Test void 본인만_요청하고_완료시_본문과_역량상태를_저장한다() {
        var group=group();
        assertThatThrownBy(() -> data.claim(2,group.getId(),Instant.now())).isInstanceOf(CustomException.class);
        var input=data.claim(1,group.getId(),Instant.now()).getFirst();
        assertThat(data.start(input,Instant.now())).isTrue(); data.complete(input,result()); data.complete(input,result()); em.flush();
        var document=em.find(Document.class,input.id());
        assertThat(document.analysisComplete()).isTrue(); assertThat(document.getAnalysisToken()).isNull();
        assertThat(em.createQuery("select c.kind from DocumentCompetency c",com.likelion.answerfit.document.entity.CompetencyKind.class)
            .getResultList()).containsExactlyInAnyOrder(com.likelion.answerfit.document.entity.CompetencyKind.JOB_SKILL,
                com.likelion.answerfit.document.entity.CompetencyKind.CORE_VALUE);
        assertThat(data.claim(1,group.getId(),Instant.now())).isEmpty();
    }
    @Test void 실패후_재시도는_기존요청의_늦은_완료를_무시한다() {
        var group=group(); var first=data.claim(1,group.getId(),Instant.now()).getFirst();
        data.fail(first,"실패"); assertThat(em.find(Document.class,first.id()).getCompetencyStatus()).isEqualTo(CompetencyStatus.FAILED);
        var retry=data.claim(1,group.getId(),Instant.now()).getFirst();
        data.complete(first,result()); assertThat(em.find(Document.class,first.id()).getAnalysisToken()).isEqualTo(retry.token());
        data.complete(retry,result()); em.flush();
        assertThat(em.createQuery("select count(c) from DocumentCompetency c",Long.class).getSingleResult()).isEqualTo(2);
    }
    @Test void 삭제한_그룹은_늦은_성공이나_실패로_되살리지_않는다() {
        var group=group(); var input=data.claim(1,group.getId(),Instant.now()).getFirst();
        group.delete(); em.flush(); data.complete(input,result()); data.fail(input,"실패");
        assertThat(em.createQuery("select count(c) from DocumentCompetency c",Long.class).getSingleResult()).isZero();
    }
    @Test void 실행중_중복을_막고_180초_중단된_작업은_재요청한다() {
        var group=group(); Instant now=Instant.parse("2026-12-01T00:00:00Z");
        var first=data.claim(1,group.getId(),now).getFirst();
        assertThatThrownBy(() -> data.claim(1,group.getId(),now.plusSeconds(179))).isInstanceOf(CustomException.class);
        var retry=data.claim(1,group.getId(),now.plusSeconds(180)).getFirst();
        assertThat(retry.token()).isNotEqualTo(first.token()); assertThat(data.start(first,now.plusSeconds(181))).isFalse();
    }
    @Test void 목록은_실제_분석시작시각을_반환하고_만료작업을_처리중으로_표시하지않는다() {
        var group = group();
        Instant expired = Instant.now().minusSeconds(181);
        data.claim(1, group.getId(), expired);
        var stale = groups.list(1).getFirst();
        assertThat(stale.analysisStartedAt()).isEqualTo(expired);
        assertThat(stale.analyzing()).isFalse();
        Instant retry = Instant.now();
        data.claim(1, group.getId(), retry);
        var active = groups.list(1).getFirst();
        assertThat(active.analysisStartedAt()).isEqualTo(retry);
        assertThat(active.analyzing()).isTrue();
    }
}
