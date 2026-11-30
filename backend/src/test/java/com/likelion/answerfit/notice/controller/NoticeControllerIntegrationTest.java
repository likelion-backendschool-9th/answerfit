package com.likelion.answerfit.notice.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.likelion.answerfit.notice.adapter.out.persistence.entity.Notice;
import com.likelion.answerfit.notice.adapter.out.persistence.repository.NoticeCommentRepository;
import com.likelion.answerfit.notice.adapter.out.persistence.repository.NoticeRepository;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.User;
import com.likelion.answerfit.user.application.port.out.UserPort;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class NoticeControllerIntegrationTest {
    private static final String PATH = "/api/v1/notices";

    @Autowired private MockMvc mvc;
    @Autowired private JsonMapper mapper;
    @Autowired private UserPort users;
    @Autowired private NoticeRepository notices;
    @Autowired private NoticeCommentRepository comments;
    @Autowired private EntityManager em;
    private long member;
    private long admin;

    @BeforeEach
    void setUp() {
        member = users.save(User.createSocial("notice-user@example.com", "회원")).getId();
        admin = users.save(User.createSocial("notice-admin@example.com", "관리자")).getId();
        em.createQuery("update UserJpaEntity u set u.role = :role where u.id = :id")
                .setParameter("role", Role.ADMIN).setParameter("id", admin).executeUpdate();
        em.clear();
    }

    @Test
    void 관리자가_등록_수정_삭제하고_회원은_조회와_댓글을_작성한다() throws Exception {
        var created = mvc.perform(post(PATH).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"공지 제목\",\"content\":\"공지 본문\"}"))
                .andExpect(status().isCreated()).andReturn();
        String id = mapper.readTree(created.getResponse().getContentAsByteArray()).path("data").path("id").asText();
        String detail = PATH + "/" + id;
        mvc.perform(get(PATH).with(as(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].title").value("공지 제목"));
        mvc.perform(put(detail).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"수정한 제목\",\"content\":\"수정한 본문\"}"))
                .andExpect(status().isOk());
        mvc.perform(post(detail + "/views").with(as(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));
        mvc.perform(post(detail + "/views").with(as(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(2));
        mvc.perform(post(detail + "/comments").with(as(member)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"댓글 내용\"}"))
                .andExpect(status().isCreated());
        mvc.perform(get(detail).with(as(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.notice.views").value(2))
                .andExpect(jsonPath("$.data.comments[0].author").value("회원"))
                .andExpect(jsonPath("$.data.content").value("수정한 본문"));
        mvc.perform(delete(detail).with(as(admin))).andExpect(status().isOk());
        mvc.perform(get(detail).with(as(member))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-401"));
        assertThat(comments.findByNotice_IdOrderByIdAsc(Long.parseLong(id))).isEmpty();
    }

    @Test
    void 회원은_관리_API를_직접_호출해도_차단된다() throws Exception {
        long id = notices.save(new Notice("공지", "내용")).getId();
        String input = "{\"title\":\"변경\",\"content\":\"내용\"}";
        mvc.perform(post(PATH).with(as(member)).contentType(MediaType.APPLICATION_JSON).content(input))
                .andExpect(status().isForbidden());
        mvc.perform(put(PATH + "/" + id).with(as(member)).contentType(MediaType.APPLICATION_JSON).content(input))
                .andExpect(status().isForbidden());
        mvc.perform(delete(PATH + "/" + id).with(as(member))).andExpect(status().isForbidden());
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    }

    @Test
    void 목록은_최근순으로_열_개씩_보여준다() throws Exception {
        for (int index = 1; index <= 11; index++) {
            notices.save(new Notice("공지 " + index, "본문"));
        }

        mvc.perform(get(PATH).with(as(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(10))
                .andExpect(jsonPath("$.data.items[0].title").value("공지 11"))
                .andExpect(jsonPath("$.data.pages").value(2));
        mvc.perform(get(PATH).param("page", "2").with(as(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].title").value("공지 1"));
    }

    @Test
    void 공지와_댓글_입력_오류를_한글로_반환한다() throws Exception {
        mvc.perform(post(PATH).with(as(admin)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"\",\"content\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.validationErrors.title").value("제목을 입력해 주세요."))
                .andExpect(jsonPath("$.error.validationErrors.content").value("본문을 입력해 주세요."));
        mvc.perform(post(PATH + "/1/comments").with(as(member)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.validationErrors.content").value("댓글을 입력해 주세요."));
    }

    private static RequestPostProcessor as(long id) {
        return jwt().jwt(token -> token.subject(Long.toString(id)));
    }
}
