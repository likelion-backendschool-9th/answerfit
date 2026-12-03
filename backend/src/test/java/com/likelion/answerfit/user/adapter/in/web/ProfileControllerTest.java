package com.likelion.answerfit.user.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static com.likelion.answerfit.user.domain.model.ProfilePhoto.versionOf;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.likelion.answerfit.user.adapter.out.persistence.repository.UserProfileImageJpaRepository;
import com.likelion.answerfit.user.application.port.out.PasswordHashPort;
import com.likelion.answerfit.user.application.port.out.SocialAccountPort;
import com.likelion.answerfit.user.application.port.out.UserPort;
import com.likelion.answerfit.user.domain.model.SocialAccount;
import com.likelion.answerfit.user.domain.model.SocialProvider;
import com.likelion.answerfit.user.domain.model.User;

import jakarta.persistence.EntityManager;

// 권한 확인 테스트 포함: 지우지 않는다 (docs/testing.md)
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class ProfileControllerTest {

    @Autowired private MockMvc mvc;
    @Autowired private UserPort users;
    @Autowired private SocialAccountPort socialAccounts;
    @Autowired private PasswordHashPort passwords;
    @Autowired private UserProfileImageJpaRepository images;
    @Autowired private EntityManager entityManager;

    private User local(String email, String nickname) {
        return users.save(User.createLocal(email, passwords.hash("password1"), nickname));
    }

    private User social(String email, String nickname) {
        User user = users.save(User.createSocial(email, nickname));
        socialAccounts.save(SocialAccount.link(user.getId(), SocialProvider.KAKAO, "777", email));
        return user;
    }

    private static RequestPostProcessor as(User user) {
        return jwt().jwt(token -> token.subject(user.getId().toString()));
    }

    private User reload(User user) {
        entityManager.flush();
        entityManager.clear();
        return users.findActiveById(user.getId()).orElseThrow();
    }

    @Test
    void 프로필은_비밀번호_여부와_세_제공자의_연결_상태를_준다() throws Exception {
        User member = social("jiwoo@kakao.com", "지우");

        mvc.perform(get("/api/v1/members/me/profile").with(as(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.nickname").value("지우"))
                .andExpect(jsonPath("$.data.email").value("jiwoo@kakao.com"))
                .andExpect(jsonPath("$.data.hasPassword").value(false))
                .andExpect(jsonPath("$.data.links[*].provider").value(org.hamcrest.Matchers.contains("google", "github", "kakao")))
                .andExpect(jsonPath("$.data.links[?(@.provider == 'kakao')].account").value("jiwoo@kakao.com"))
                .andExpect(jsonPath("$.data.links[?(@.provider == 'kakao')].label").value("카카오"))
                .andExpect(jsonPath("$.data.links[?(@.provider == 'google')].account").value(org.hamcrest.Matchers.contains((Object) null)))
                .andExpect(jsonPath("$.data.links[?(@.provider == 'github')].label").value("GitHub"));

        mvc.perform(get("/api/v1/members/me/profile").with(as(local("local@example.com", "로컬"))))
                .andExpect(jsonPath("$.data.hasPassword").value(true));
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        mvc.perform(get("/api/v1/members/me/profile")).andExpect(status().isUnauthorized());
        mvc.perform(put("/api/v1/members/me/password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"current\":\"password1\",\"next\":\"password2\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void 닉네임과_사진을_바꾸면_예전_사진을_지우고_기본_사진으로_되돌릴_수_있다() throws Exception {
        User member = local("jiwoo@example.com", "지우");

        mvc.perform(profileForm(member, "새지우").file(photo())).andExpect(status().isOk()).andExpect(jsonPath("$.success").value(true));
        String first = reload(member).getProfileImageKey();
        assertThat(reload(member).getNickname()).isEqualTo("새지우");
        assertThat(first).isNotNull();

        mvc.perform(profileForm(member, "새지우").file(photo())).andExpect(status().isOk());
        String second = reload(member).getProfileImageKey();
        assertThat(second).isNotEqualTo(first);
        assertThat(images.existsById(first)).isFalse();

        mvc.perform(profileForm(member, "새지우").param("useDefaultPhoto", "true")).andExpect(status().isOk());
        assertThat(reload(member).getProfileImageKey()).isNull();
        assertThat(images.existsById(second)).isFalse();
    }

    @Test
    void 사진_없이_닉네임만_바꾸면_사진은_그대로다() throws Exception {
        User member = local("jiwoo@example.com", "지우");
        mvc.perform(profileForm(member, "지우").file(photo())).andExpect(status().isOk());
        String key = reload(member).getProfileImageKey();

        mvc.perform(profileForm(member, "다른지우")).andExpect(status().isOk());

        assertThat(reload(member).getProfileImageKey()).isEqualTo(key);
        assertThat(images.existsById(key)).isTrue();
    }

    @Test
    void 다른_회원의_닉네임은_409이고_규칙에_맞지_않으면_400() throws Exception {
        User member = local("jiwoo@example.com", "지우");
        local("other@example.com", "재현");

        mvc.perform(profileForm(member, "재현"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-105"));
        mvc.perform(profileForm(member, "지"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"));
        assertThat(reload(member).getNickname()).isEqualTo("지우");
    }

    @Test
    void 현재_비밀번호를_확인하고_새_비밀번호로_바꾼다() throws Exception {
        User member = local("jiwoo@example.com", "지우");

        mvc.perform(password(member, "wrong1234", "password2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-112"));
        mvc.perform(password(member, "password1", "password1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"));
        mvc.perform(password(member, "password1", "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"));
        assertThat(passwords.matches("password1", reload(member).getPasswordHash())).isTrue();

        mvc.perform(password(member, "password1", "password2")).andExpect(status().isOk());
        assertThat(passwords.matches("password2", reload(member).getPasswordHash())).isTrue();
    }

    @Test
    void 현재_비밀번호_뒤에_글자를_붙인_73바이트는_틀린_비밀번호다() throws Exception {
        // BCrypt는 72바이트 뒤를 잘라 비교하므로, 막지 않으면 이 요청이 통과한다
        String current = "a1" + "b".repeat(70);
        User member = users.save(User.createLocal("long@example.com", passwords.hash(current), "긴비번"));

        mvc.perform(password(member, current + "c", "password2"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-112"));
        mvc.perform(password(member, current, "password2")).andExpect(status().isOk());
    }

    @Test
    void 소셜_전용_회원은_비밀번호를_바꿀_수_없다() throws Exception {
        mvc.perform(password(social("jiwoo@kakao.com", "지우"), "password1", "password2"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-113"));
    }

    private MockMultipartHttpServletRequestBuilder profileForm(User member, String nickname) {
        MockMultipartHttpServletRequestBuilder request = multipart(HttpMethod.PUT, "/api/v1/members/me/profile");
        request.param("nickname", nickname).with(as(member));
        return request;
    }

    private org.springframework.test.web.servlet.RequestBuilder password(User member, String current, String next) {
        return put("/api/v1/members/me/password").with(as(member)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"current\":\"" + current + "\",\"next\":\"" + next + "\"}");
    }

    private static MockMultipartFile photo() throws IOException {
        return photo(0);
    }

    private static MockMultipartFile photo(int rgb) throws IOException {
        var image = new ByteArrayOutputStream();
        var pixels = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        pixels.setRGB(0, 0, rgb);
        ImageIO.write(pixels, "png", image);
        return new MockMultipartFile("photo", "profile.png", "image/png", image.toByteArray());
    }

    @Test
    void 저장한_사진을_본인만_조회하고_버전과_비공개_헤더를_반환한다() throws Exception {
        User owner = local("photo-owner@example.test", "사진회원");
        User other = local("photo-other@example.test", "다른회원");
        MockMultipartFile image = photo();
        mvc.perform(profileForm(owner, "사진회원").file(image)).andExpect(status().isOk());
        String key = reload(owner).getProfileImageKey();
        String version = versionOf(key);
        assertThat(version).isNotEqualTo(key);
        mvc.perform(get("/api/v1/members/me/profile").with(as(owner)))
                .andExpect(jsonPath("$.data.photoVersion").value(version));
        mvc.perform(get("/api/v1/members/me/profile/photo").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(content().bytes(image.getBytes()))
                .andExpect(content().contentType("image/png"))
                .andExpect(header().string("Cache-Control", allOf(containsString("private"), containsString("no-store"))))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
        MockMultipartFile otherImage = photo(0xffffff);
        mvc.perform(profileForm(other, "다른회원").file(otherImage)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/members/me/profile/photo").param("imageKey", key).param("v", version).with(as(other)))
                .andExpect(status().isOk()).andExpect(content().bytes(otherImage.getBytes()))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        mvc.perform(get("/api/v1/members/me/profile/photo").param("v", version).with(as(owner)))
                .andExpect(status().isOk()).andExpect(content().bytes(image.getBytes()))
                .andExpect(header().string("Cache-Control", allOf(containsString("private"), containsString("max-age=300"), containsString("immutable"))));
        mvc.perform(get("/api/v1/members/me/profile/photo")).andExpect(status().isUnauthorized());
    }

    @Test
    void 사진_교체와_기본사진_복귀를_조회에도_반영한다() throws Exception {
        User owner = local("photo-replace@example.test", "교체회원");
        mvc.perform(profileForm(owner, "교체회원").file(photo())).andExpect(status().isOk());
        String first = versionOf(reload(owner).getProfileImageKey());
        MockMultipartFile replacement = photo(0xffffff);
        mvc.perform(profileForm(owner, "교체회원").file(replacement)).andExpect(status().isOk());
        String second = versionOf(reload(owner).getProfileImageKey());
        assertThat(second).isNotEqualTo(first);
        mvc.perform(get("/api/v1/members/me/profile/photo").param("v", second).with(as(owner)))
                .andExpect(status().isOk()).andExpect(content().bytes(replacement.getBytes()));
        mvc.perform(get("/api/v1/members/me/profile/photo").param("v", first).with(as(owner)))
                .andExpect(header().string("Cache-Control", containsString("no-store")));
        mvc.perform(get("/api/v1/members/me/profile").with(as(owner)))
                .andExpect(jsonPath("$.data.photoVersion").value(second));
        mvc.perform(profileForm(owner, "교체회원").param("useDefaultPhoto", "true")).andExpect(status().isOk());
        reload(owner);
        mvc.perform(get("/api/v1/members/me/profile/photo").with(as(owner))).andExpect(status().isNoContent());
        mvc.perform(get("/api/v1/members/me/profile").with(as(owner)))
                .andExpect(jsonPath("$.data.photoVersion").isEmpty());
    }

    @Test
    void JPG도_원본으로_조회하고_원본이_없으면_빈_응답이다() throws Exception {
        User owner = local("photo-jpeg@example.test", "사진회원");
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), "jpeg", output);
        byte[] jpeg = output.toByteArray();
        mvc.perform(profileForm(owner, "사진회원").file(new MockMultipartFile("photo", "profile.jpg", "image/jpeg", jpeg)))
                .andExpect(status().isOk());
        String key = reload(owner).getProfileImageKey();
        mvc.perform(get("/api/v1/members/me/profile/photo").with(as(owner)))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(jpeg));
        images.deleteById(key);
        entityManager.flush();
        entityManager.clear();
        mvc.perform(get("/api/v1/members/me/profile/photo").with(as(owner))).andExpect(status().isNoContent());
    }

    @Test
    void 정지와_탈퇴_회원은_저장한_사진을_조회하지_못한다() throws Exception {
        User suspended = local("photo-suspended@example.test", "정지회원");
        mvc.perform(profileForm(suspended, "정지회원").file(photo())).andExpect(status().isOk());
        suspended = reload(suspended);
        suspended.suspend("테스트 정지");
        users.save(suspended);
        suspended = reload(suspended);
        mvc.perform(get("/api/v1/members/me/profile/photo").with(as(suspended))).andExpect(status().isForbidden());
        User withdrawn = local("photo-withdrawn@example.test", "탈퇴회원");
        mvc.perform(profileForm(withdrawn, "탈퇴회원").file(photo())).andExpect(status().isOk());
        withdrawn = reload(withdrawn);
        withdrawn.withdraw();
        users.save(withdrawn);
        entityManager.flush();
        entityManager.clear();
        mvc.perform(get("/api/v1/members/me/profile/photo").with(as(withdrawn))).andExpect(status().isUnauthorized());
    }
}
