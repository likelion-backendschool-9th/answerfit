package com.likelion.answerfit.user.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
    void 탈퇴는_한_번만_한다() {
        User user = User.createSocial("jiwoo@kakao.com", "지우");

        user.delete();
        assertThat(user.getDeletedAt()).isNotNull();
        assertThatThrownBy(user::delete).isInstanceOf(IllegalStateException.class);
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

    @Test
    void 경로의_제공자_이름으로_찾는다() {
        assertThat(SocialProvider.fromPath("kakao")).contains(SocialProvider.KAKAO);
        assertThat(SocialProvider.fromPath("github")).contains(SocialProvider.GITHUB);
        assertThat(SocialProvider.fromPath("KAKAO")).isEmpty();
        assertThat(SocialProvider.fromPath("naver")).isEmpty();
    }
}
