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
        Experience created = service.create(ME, command("공모전", detail(null, "역할 분담"), detail(null, "회귀 분석")));
        service.create(OTHER, command("남의 경험", detail(null, "")));

        assertThat(created.getId()).isNotNull();
        assertThat(created.getDetails()).extracting(ExperienceDetail::getId).doesNotContainNull();
        assertThat(service.list(ME)).extracting(experience -> experience.getProfile().title()).containsExactly("공모전");
    }

    @Test
    void 고치면_역량_행을_고치고_더하고_지운다() {
        Experience created = service.create(ME, command("공모전", detail(null, "역할 분담"), detail(null, "회귀 분석")));
        Long kept = created.getDetails().get(1).getId();

        Experience updated = service.update(ME, created.getId(), command("공모전 본선", detail(kept, "회귀 분석 고침"), detail(null, "발표")));

        assertThat(updated.getProfile().title()).isEqualTo("공모전 본선");
        assertThat(updated.getDetails()).extracting(ExperienceDetail::getContent).containsExactly("회귀 분석 고침", "발표");
        assertThat(updated.getDetails().get(0).getId()).isEqualTo(kept);
    }

    @Test
    void 지우면_목록에서_사라진다() {
        Experience created = service.create(ME, command("공모전", detail(null, "")));

        service.delete(ME, created.getId());

        assertThat(service.list(ME)).isEmpty();
    }

    @Test
    void 없거나_남의_경험은_읽고_고치고_지울_수_없다() {
        Experience others = service.create(OTHER, command("남의 경험", detail(null, "")));

        assertThatThrownBy(() -> service.update(ME, others.getId(), command("가로채기", detail(null, ""))))
                .isInstanceOf(ExperienceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(ME, others.getId())).isInstanceOf(ExperienceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(ME, 999L)).isInstanceOf(ExperienceNotFoundException.class);
        assertThat(service.list(OTHER)).extracting(experience -> experience.getProfile().title()).containsExactly("남의 경험");
    }

    @Test
    void 규칙을_어기면_저장하지_않는다() {
        assertThatThrownBy(() -> service.create(ME, command(" ", detail(null, "")))).isInstanceOf(InvalidExperienceException.class);
        assertThatThrownBy(() -> service.create(ME, command("공모전"))).isInstanceOf(InvalidExperienceException.class);

        assertThat(service.list(ME)).isEmpty();
    }

    /** 메모리에 두는 가짜 저장소. 저장할 때 DB처럼 ID를 붙인다 */
    private static class FakeExperiencePort implements ExperiencePort {

        private final Map<Long, Experience> store = new LinkedHashMap<>();
        private long nextId = 1;

        @Override
        public List<Experience> findAllByUserId(Long userId) {
            return store.values().stream().filter(experience -> experience.isOwnedBy(userId)).toList();
        }

        @Override
        public Optional<Experience> findByIdAndUserId(Long experienceId, Long userId) {
            return Optional.ofNullable(store.get(experienceId)).filter(experience -> experience.isOwnedBy(userId));
        }

        @Override
        public Experience save(Experience experience) {
            List<ExperienceDetail> details = new ArrayList<>();
            for (ExperienceDetail detail : experience.getDetails()) {
                Long id = detail.getId() == null ? nextId++ : detail.getId();
                details.add(ExperienceDetail.restore(id, detail.getTags(), detail.getContent(), detail.getPerformance()));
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
