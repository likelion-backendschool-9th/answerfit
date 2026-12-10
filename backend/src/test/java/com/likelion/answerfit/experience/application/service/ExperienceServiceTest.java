package com.likelion.answerfit.experience.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.likelion.answerfit.experience.application.exception.ExperienceNotFoundException;
import com.likelion.answerfit.experience.application.port.in.ExperienceCommand;
import com.likelion.answerfit.experience.application.port.in.ExperienceCommand.Detail;
import com.likelion.answerfit.experience.application.port.out.ExperiencePort;
import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;
import com.likelion.answerfit.experience.domain.model.ActivityType;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.experience.domain.model.ExperienceDetail;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ExperienceServiceTest {

    private static final Long ME = 7L;
    private static final Long OTHER = 8L;

    private final FakeExperiencePort port = new FakeExperiencePort();
    private final ExperienceService service = new ExperienceService(port);

    private static ExperienceCommand command(String title, Detail... details) {
        return new ExperienceCommand(title, ActivityType.PROJECT, null, null, "", "", List.of(details));
    }

    private static Detail detail(Long id, String content) {
        return new Detail(id, List.of("협업"), content, "");
    }

    @Test
    void 만들면_서버가_만든_ID가_붙고_내_목록에만_보인다() {
        Experience created = service.create(ME, command("공모전", detail(null, "역할 분담"), detail(null, "회귀 분석")), null);
        service.create(OTHER, command("남의 경험", detail(null, "")), null);

        assertThat(created.getId()).isNotNull();
        assertThat(created.getDetails()).extracting(ExperienceDetail::getId).doesNotContainNull();
        assertThat(service.list(ME)).extracting(experience -> experience.getProfile().title()).containsExactly("공모전");
    }

    @Test
    void 검색은_내_경험에서_비슷한_말까지_찾아_ID만_준다() {
        Experience inContent = service.create(ME, command("공모전", detail(null, "DB 설계를 맡음")), null);
        service.create(ME, command("동아리", detail(null, "발표")), null);
        Experience inTitle = service.create(ME, command("데이터베이스 스터디", detail(null, "")), null);
        service.create(OTHER, command("남의 디비 경험", detail(null, "")), null);

        var hits = service.search(ME, "epdlxjqpdltm");

        assertThat(hits.ids()).containsExactlyInAnyOrder(inContent.getId(), inTitle.getId());
        assertThat(hits.interpretedKeyword()).isEqualTo("데이터베이스");
        assertThat(service.search(ME, " ").ids()).hasSize(3);
    }

    @Test
    void 고치면_역량_행을_고치고_더하고_지운다() {
        Experience created = service.create(ME, command("공모전", detail(null, "역할 분담"), detail(null, "회귀 분석")), null);
        Long kept = created.getDetails().get(1).getId();

        Experience updated = service.update(ME, created.getId(), command("공모전 본선", detail(kept, "회귀 분석 고침"), detail(null, "발표")));

        assertThat(updated.getProfile().title()).isEqualTo("공모전 본선");
        assertThat(updated.getDetails()).extracting(ExperienceDetail::getContent).containsExactly("회귀 분석 고침", "발표");
        assertThat(updated.getDetails().get(0).getId()).isEqualTo(kept);
    }

    @Test
    void 지우면_목록에서_사라진다() {
        Experience created = service.create(ME, command("공모전", detail(null, "")), null);

        service.delete(ME, created.getId());

        assertThat(service.list(ME)).isEmpty();
    }

    @Test
    void 없거나_남의_경험은_읽고_고치고_지울_수_없다() {
        Experience others = service.create(OTHER, command("남의 경험", detail(null, "")), null);

        assertThatThrownBy(() -> service.update(ME, others.getId(), command("가로채기", detail(null, ""))))
                .isInstanceOf(ExperienceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(ME, others.getId())).isInstanceOf(ExperienceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(ME, 999L)).isInstanceOf(ExperienceNotFoundException.class);
        assertThat(service.list(OTHER)).extracting(experience -> experience.getProfile().title()).containsExactly("남의 경험");
    }

    @Test
    void 규칙을_어기면_저장하지_않는다() {
        assertThatThrownBy(() -> service.create(ME, command(" ", detail(null, "")), null)).isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> service.create(ME, command("공모전"), null)).isInstanceOf(InvalidExperienceException.class);

        assertThat(service.list(ME)).isEmpty();
    }

    @Test
    void 같은_키로_다시_만들면_먼저_만든_경험을_그대로_돌려준다() {
        Experience first = service.create(ME, command("공모전", detail(null, "역할 분담")), "key-1");
        Experience again = service.create(ME, command("바뀐 제목", detail(null, "")), "key-1");
        service.create(ME, command("다른 경험", detail(null, "")), "key-2");
        service.create(OTHER, command("남의 경험", detail(null, "")), "key-1");

        assertThat(again.getId()).isEqualTo(first.getId());
        assertThat(service.list(ME)).extracting(experience -> experience.getProfile().title()).containsExactly("공모전", "다른 경험");
        assertThat(service.list(OTHER)).hasSize(1);
    }

    @Test
    void 키는_1자부터_64자까지다() {
        assertThatThrownBy(() -> service.create(ME, command("공모전", detail(null, "")), " ")).isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> service.create(ME, command("공모전", detail(null, "")), "k".repeat(65))).isInstanceOf(InvalidExperienceException.class);
        assertThat(service.create(ME, command("공모전", detail(null, "")), "k".repeat(64)).getId()).isNotNull();
    }

    /** 메모리에 두는 가짜 저장소. 저장할 때 DB처럼 ID를 붙인다 */
    private static class FakeExperiencePort implements ExperiencePort {

        private final Map<Long, Experience> store = new LinkedHashMap<>();
        private final Map<String, Long> keys = new HashMap<>();
        private long nextId = 1;

        @Override
        public List<Experience> findAllByUserId(Long userId) {
            return store.values().stream().filter(experience -> experience.isOwnedBy(userId)).toList();
        }

        @Override
        public List<Experience> findRecentByUserId(Long userId, int limit) {
            return findAllByUserId(userId).reversed().stream().limit(limit).toList();
        }

        @Override
        public Optional<Experience> findByIdAndUserId(Long experienceId, Long userId) {
            return Optional.ofNullable(store.get(experienceId)).filter(experience -> experience.isOwnedBy(userId));
        }

        @Override
        public Optional<Experience> findByIdempotencyKey(Long userId, String idempotencyKey) {
            return Optional.ofNullable(keys.get(userId + ":" + idempotencyKey)).map(store::get);
        }

        @Override
        public Experience create(Experience experience, String idempotencyKey) {
            Experience saved = update(experience);
            if (idempotencyKey != null) {
                keys.put(saved.getUserId() + ":" + idempotencyKey, saved.getId());
            }
            return saved;
        }

        @Override
        public Experience update(Experience experience) {
            List<ExperienceDetail> details = new ArrayList<>();
            for (ExperienceDetail detail : experience.getDetails()) {
                Long id = detail.getId() == null ? nextId++ : detail.getId();
                details.add(ExperienceDetail.restore(id, detail.getKeywords(), detail.getContent(), detail.getPerformance()));
            }
            Long id = experience.getId() == null ? nextId++ : experience.getId();
            Experience saved = Experience.restore(id, experience.getUserId(), experience.getProfile(), details);
            store.put(id, saved);
            return saved;
        }

        @Override
        public void delete(Experience experience) {
            store.remove(experience.getId());
        }
    }
}
