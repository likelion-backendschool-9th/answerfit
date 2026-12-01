package com.likelion.answerfit.user.adapter.out.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class BcryptPasswordHashAdapterTest {

    private final BcryptPasswordHashAdapter passwords = new BcryptPasswordHashAdapter();

    @Test
    void 비밀번호_72바이트까지_해시하고_맞추며_뒤에_글자를_붙인_73바이트는_틀리다() {
        String english = "a1" + "b".repeat(70);
        String korean = "가".repeat(24);

        assertThat(passwords.matches(english, passwords.hash(english))).isTrue();
        assertThat(passwords.matches(korean, passwords.hash(korean))).isTrue();
        assertThat(passwords.matches(english + "c", passwords.hash(english))).isFalse();
        assertThat(passwords.matches(korean + "나", passwords.hash(korean))).isFalse();
    }

    @Test
    void 비밀번호_73바이트는_해시하지_않는다() {
        assertThatThrownBy(() -> passwords.hash("가".repeat(24) + "a")).isInstanceOf(IllegalArgumentException.class);
    }
}
