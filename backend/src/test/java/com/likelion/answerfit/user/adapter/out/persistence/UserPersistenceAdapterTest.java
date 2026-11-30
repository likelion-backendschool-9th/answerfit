package com.likelion.answerfit.user.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import com.likelion.answerfit.user.application.exception.DuplicateUserException;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.domain.model.UserStatus;

import jakarta.persistence.EntityManager;

@DataJpaTest
@Import({UserPersistenceAdapter.class, SocialAccountPersistenceAdapter.class})
class UserPersistenceAdapterTest {

    @Autowired
    private UserPersistenceAdapter users;

    @Autowired
    private SocialAccountPersistenceAdapter socialAccounts;

    @Autowired
    private EntityManager entityManager;

    private User saveNew(String email, String nickname) {
        User saved = users.save(User.createSocial(email, nickname));
        entityManager.clear();
        return saved;
    }

    @Test
    void 새_회원은_ID가_붙고_다시_읽으면_같은_값이다() {
        User saved = saveNew("jiwoo@kakao.com", "지우");

        assertThat(saved.getId()).isNotNull();
        User found = users.findActiveById(saved.getId()).orElseThrow();
        assertThat(found.getEmail()).isEqualTo("jiwoo@kakao.com");
        assertThat(found.getNickname()).isEqualTo("지우");
        assertThat(found.getStatus()).isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void 이메일은_대소문자를_무시하고_닉네임은_그대로_찾는다() {
        saveNew("Jiwoo@Kakao.com", "지우");

        assertThat(users.existsByEmail("jiwoo@kakao.com")).isTrue();
        assertThat(users.existsByNickname("지우")).isTrue();
        assertThat(users.existsByNickname("재현")).isFalse();
    }

    @Test
    void 도메인에서_바꾼_상태를_저장하고_탈퇴한_회원은_찾지_않는다() {
        User user = saveNew("jiwoo@kakao.com", "지우");

        user.suspend("반복 등록");
        users.save(user);
        entityManager.clear();
        assertThat(users.findActiveById(user.getId()).orElseThrow().getSuspendedReason()).isEqualTo("반복 등록");

        User found = users.findActiveById(user.getId()).orElseThrow();
        found.delete();
        users.save(found);
        entityManager.clear();
        assertThat(users.findActiveById(user.getId())).isEmpty();
    }

    @Test
    void 소셜_계정을_회원에_연결하고_제공자_회원번호로_찾는다() {
        User user = saveNew("jiwoo@kakao.com", "지우");

        socialAccounts.save(SocialAccount.link(user.getId(), SocialProvider.KAKAO, "777", "jiwoo@kakao.com"));
        entityManager.clear();

        SocialAccount found = socialAccounts.findByProviderAndProviderUserId(SocialProvider.KAKAO, "777").orElseThrow();
        assertThat(found.getUserId()).isEqualTo(user.getId());
        assertThat(found.getProviderEmail()).isEqualTo("jiwoo@kakao.com");
        assertThat(socialAccounts.findByProviderAndProviderUserId(SocialProvider.GITHUB, "777")).isEmpty();
    }

    @Test
    void 같은_제공자_회원번호는_두_번_연결할_수_없다() {
        User first = saveNew("a@kakao.com", "회원1");
        User second = saveNew("b@kakao.com", "회원2");
        socialAccounts.save(SocialAccount.link(first.getId(), SocialProvider.KAKAO, "777", null));

        // 동시 가입 재시도가 Spring 예외를 몰라도 되게 user의 예외로 바꾼다
        assertThatThrownBy(() -> socialAccounts.save(SocialAccount.link(second.getId(), SocialProvider.KAKAO, "777", null)))
                .isInstanceOf(DuplicateUserException.class);
    }
}
