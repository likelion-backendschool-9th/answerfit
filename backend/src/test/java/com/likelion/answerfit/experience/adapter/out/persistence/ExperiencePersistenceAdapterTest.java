package com.likelion.answerfit.experience.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.likelion.answerfit.experience.domain.model.ActivityType;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.experience.domain.model.Experience.Profile;
import com.likelion.answerfit.experience.domain.model.ExperienceDetail;
import jakarta.persistence.EntityManager;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;

@DataJpaTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@Import(ExperiencePersistenceAdapter.class)
class ExperiencePersistenceAdapterTest {

    private static final Long ME = 7L;

    @Autowired
    private ExperiencePersistenceAdapter adapter;

    @Autowired
    private EntityManager entityManager;

    private static Profile profile(String title) {
        return new Profile(title, ActivityType.CONTEST, LocalDate.of(2025, 3, 4), null, "학교", "팀장");
    }

    private static ExperienceDetail detail(Long id, String content, String... keywords) {
        return ExperienceDetail.of(id, List.of(keywords), content, "");
    }

    private Experience saveNew(Long userId, String title, ExperienceDetail... details) {
        Experience saved = adapter.create(Experience.create(userId, profile(title), List.of(details)), null);
        entityManager.clear();
        return saved;
    }

    private long detailRows() {
        return entityManager.createQuery("select count(d) from ExperienceDetailJpaEntity d", Long.class).getSingleResult();
    }

    @Test
    void 저장하면_경험과_역량_행에_ID가_붙고_키워드_배열과_값이_그대로_읽힌다() {
        Experience saved = saveNew(ME, "공모전", detail(null, "역할 분담", "협업", "리더십"), detail(null, "회귀 분석", "분석력"));

        Experience found = adapter.findByIdAndUserId(saved.getId(), ME).orElseThrow();

        assertThat(found.getProfile()).isEqualTo(profile("공모전"));
        assertThat(found.getDetails()).extracting(ExperienceDetail::getId).doesNotContainNull().isEqualTo(saved.getDetails().stream().map(ExperienceDetail::getId).toList());
        assertThat(found.getDetails().get(0).getKeywords()).containsExactly("협업", "리더십");
    }

    @Test
    void 목록은_내_경험만_만든_순서로_준다() {
        saveNew(ME, "첫째", detail(null, ""));
        saveNew(8L, "남의 경험", detail(null, ""));
        saveNew(ME, "둘째", detail(null, ""));

        assertThat(adapter.findAllByUserId(ME)).extracting(experience -> experience.getProfile().title()).containsExactly("첫째", "둘째");
    }

    @Test
    void 남의_경험은_ID로도_찾을_수_없다() {
        Experience saved = saveNew(8L, "남의 경험", detail(null, ""));

        assertThat(adapter.findByIdAndUserId(saved.getId(), ME)).isEmpty();
    }

    @Test
    void 고치면_ID가_있는_행은_고치고_새_행은_더하고_빠진_행은_DB에서도_지운다() {
        Experience saved = saveNew(ME, "공모전", detail(null, "역할 분담", "협업"), detail(null, "회귀 분석", "분석력"));
        Long kept = saved.getDetails().get(1).getId();

        Experience experience = adapter.findByIdAndUserId(saved.getId(), ME).orElseThrow();
        experience.update(profile("공모전 본선"), List.of(detail(kept, "회귀 분석 고침", "분석력", "협업"), detail(null, "발표", "소통")));
        Experience updated = adapter.update(experience);
        entityManager.clear();

        Experience found = adapter.findByIdAndUserId(saved.getId(), ME).orElseThrow();
        assertThat(found.getProfile().title()).isEqualTo("공모전 본선");
        assertThat(found.getDetails()).extracting(ExperienceDetail::getContent).containsExactly("회귀 분석 고침", "발표");
        assertThat(found.getDetails().get(0).getId()).isEqualTo(kept);
        assertThat(found.getDetails().get(0).getKeywords()).containsExactly("분석력", "협업");
        assertThat(updated.getDetails()).extracting(ExperienceDetail::getId).doesNotContainNull();
        assertThat(detailRows()).isEqualTo(2);
    }

    @Test
    void 키는_회원마다_하나만_쓸_수_있고_그_키로_찾는다() {
        Experience mine = adapter.create(Experience.create(ME, profile("공모전"), List.of(detail(null, ""))), "key-1");
        adapter.create(Experience.create(8L, profile("남의 경험"), List.of(detail(null, ""))), "key-1");
        saveNew(ME, "키 없음 1", detail(null, ""));
        saveNew(ME, "키 없음 2", detail(null, ""));

        assertThat(adapter.findByIdempotencyKey(ME, "key-1").orElseThrow().getId()).isEqualTo(mine.getId());
        assertThat(adapter.findByIdempotencyKey(ME, "key-2")).isEmpty();
        assertThatThrownBy(() -> adapter.create(Experience.create(ME, profile("또"), List.of(detail(null, ""))), "key-1"))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 지우면_역량_행도_함께_지운다() {
        Experience saved = saveNew(ME, "공모전", detail(null, ""), detail(null, ""));

        adapter.delete(saved);
        entityManager.flush();
        entityManager.clear();

        assertThat(adapter.findByIdAndUserId(saved.getId(), ME)).isEmpty();
        assertThat(detailRows()).isZero();
    }
    @Test
    void 최근_열_개의_경험과_그_상세만_DB에서_읽는다() {
        for (int i = 0; i < 11; i++) saveNew(ME, "경험" + i, detail(null, "내용" + i));
        saveNew(8L, "다른 회원 경험", detail(null, "비공개"));
        entityManager.flush();
        entityManager.clear();
        var stats = entityManager.unwrap(org.hibernate.Session.class).getSessionFactory().getStatistics();
        stats.clear();
        var recent = adapter.findRecentByUserId(ME, 10);
        assertThat(recent).extracting(experience -> experience.getProfile().title())
                .containsExactly("경험10", "경험9", "경험8", "경험7", "경험6", "경험5", "경험4", "경험3", "경험2", "경험1");
        assertThat(stats.getEntityStatistics("com.likelion.answerfit.experience.adapter.out.persistence.entity.ExperienceJpaEntity").getLoadCount()).isEqualTo(10);
        assertThat(stats.getEntityStatistics("com.likelion.answerfit.experience.adapter.out.persistence.entity.ExperienceDetailJpaEntity").getLoadCount()).isEqualTo(10);
        assertThat(adapter.findRecentByUserId(999L, 10)).isEmpty();
    }

}
