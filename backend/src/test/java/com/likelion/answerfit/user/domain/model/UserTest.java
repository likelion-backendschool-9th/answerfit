package com.likelion.answerfit.user.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

class UserTest {

    @Test
    void 새_회원은_일반_회원이고_정상_상태다() {
        User social = User.createSocial("jiwoo@kakao.com", "지우");
        User local = User.createLocal("jiwoo@example.com", "hash", "지우");

        assertThat(social.getId()).isNull();
        assertThat(social.getPasswordHash()).isNull();
        assertThat(local.getPasswordHash()).isEqualTo("hash");
        assertThat(social.getRole()).isEqualTo(Role.USER);
        assertThat(social.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(social.isSuspended()).isFalse();
    }

    @Test
    void 이메일과_닉네임은_비울_수_없고_이메일_가입은_비밀번호가_필요하다() {
        assertThatThrownBy(() -> User.createSocial(" ", "지우")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> User.createSocial("jiwoo@kakao.com", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> User.createLocal("jiwoo@example.com", "", "지우")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 정지하면_사유를_남기고_해제하면_지운다() {
        User user = User.createSocial("jiwoo@kakao.com", "지우");

        user.suspend("반복 등록");
        assertThat(user.isSuspended()).isTrue();
        assertThat(user.getSuspendedReason()).isEqualTo("반복 등록");
        assertThat(user.getSuspendedAt()).isNotNull();
        assertThatThrownBy(() -> user.suspend("다시")).isInstanceOf(IllegalStateException.class);

        user.activate();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getSuspendedReason()).isNull();
        assertThatThrownBy(user::activate).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 기간_정지는_풀리는_날_00시부터_정지가_아니고_다시_정지할_수_있다() {
        LocalDate today = LocalDate.of(2026, 12, 1);
        User user = User.createSocial("jiwoo@kakao.com", "지우");

        user.suspend("광고 반복 등록", today.plusDays(7), today);
        assertThat(user.isSuspendedOn(today)).isTrue();
        assertThat(user.isSuspendedOn(today.plusDays(6))).isTrue();
        assertThat(user.isSuspendedOn(today.plusDays(7))).isFalse();
        assertThat(user.statusOn(today.plusDays(7))).isEqualTo(UserStatus.ACTIVE);
        assertThatThrownBy(() -> user.suspend("다시", null, today)).isInstanceOf(IllegalStateException.class);

        user.suspend("다시 광고", null, today.plusDays(8));
        assertThat(user.getSuspendedUntil()).isNull();
        assertThat(user.isSuspendedOn(today.plusYears(10))).isTrue();
    }

    @Test
    void 풀리는_날은_오늘보다_뒤여야_하고_해제하면_해제_시각을_남긴다() {
        LocalDate today = LocalDate.of(2026, 12, 1);
        User user = User.createSocial("jiwoo@kakao.com", "지우");

        assertThatThrownBy(() -> user.suspend("사유", today, today)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> user.suspend(" ", null, today)).isInstanceOf(IllegalArgumentException.class);

        user.suspend("사유", today.plusDays(1), today);
        user.activate();
        assertThat(user.getSuspendedUntil()).isNull();
        assertThat(user.getSuspensionReleasedAt()).isNotNull();
    }

    @Test
    void 탈퇴하면_개인정보를_가리고_한_번만_한다() {
        User user = User.restore(7L, "jiwoo@example.com", "hash", "지우", "photo-key", Role.USER, UserStatus.SUSPENDED,
                null, "반복 등록", null);

        user.withdraw();
        assertThat(user.isWithdrawn()).isTrue();
        assertThat(user.getDeletedAt()).isNotNull();
        assertThat(user.getEmail()).isEqualTo("withdrawn-7@deleted.invalid");
        assertThat(user.getNickname()).isEqualTo(User.WITHDRAWN_NICKNAME);
        assertThat(user.getPasswordHash()).isNull();
        assertThat(user.getProfileImageKey()).isNull();
        assertThatThrownBy(user::withdraw).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 저장되지_않은_회원은_탈퇴할_수_없다() {
        assertThatThrownBy(User.createSocial("jiwoo@kakao.com", "지우")::withdraw).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void 닉네임_규칙() {
        assertThat(Nickname.isValid("지우")).isTrue();
        assertThat(Nickname.isValid("abc123abc123")).isTrue();
        assertThat(Nickname.isValid("지")).isFalse();
        assertThat(Nickname.isValid("abc123abc1234")).isFalse();
        assertThat(Nickname.isValid("jiwoo-kim")).isFalse();
        assertThat(Nickname.isValid(null)).isFalse();
    }
}
