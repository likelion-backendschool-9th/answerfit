package com.likelion.answerfit.experience.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.likelion.answerfit.auth.adapter.out.token.JwtConfig;
import com.likelion.answerfit.experience.application.exception.ExperienceNotFoundException;
import com.likelion.answerfit.experience.application.port.in.ExperienceCommand;
import com.likelion.answerfit.experience.application.port.in.ExperienceUseCase;
import com.likelion.answerfit.experience.domain.exception.InvalidExperienceException;
import com.likelion.answerfit.experience.domain.model.ActivityType;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.experience.domain.model.Experience.Profile;
import com.likelion.answerfit.experience.domain.model.ExperienceDetail;
import com.likelion.answerfit.global.config.SecurityConfig;
import com.likelion.answerfit.auth.adapter.in.security.ActiveMemberJwtAuthenticationConverter;
import com.likelion.answerfit.question.auth.QuestionJwtAuthenticationConverter;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.RecordMemberActivity;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@WebMvcTest(ExperienceController.class)
@Import({SecurityConfig.class, JwtConfig.class})
class ExperienceControllerTest {

    private static final String PATH = "/api/v1/experiences";
    private static final String BODY = """
            {"title":"공모전","type":"CONTEST","startedOn":"2025-03-04","endedOn":null,"organization":"학교","role":"팀장",
             "stories":[{"id":null,"keywords":["협업"],"content":"역할 분담","result":"장려상"}]}
            """;

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private ExperienceUseCase experiences;

    @MockitoBean
    private QuestionJwtAuthenticationConverter questionJwtAuthenticationConverter;


    @MockitoBean

    private ActiveMemberJwtAuthenticationConverter activeMemberJwtAuthenticationConverter;



    @MockitoBean


    private MemberUseCase memberUseCase;

    @MockitoBean
    private RecordMemberActivity recordMemberActivity;

    private static Experience saved() {
        return Experience.restore(1L, 7L, new Profile("공모전", ActivityType.CONTEST, LocalDate.of(2025, 3, 4), null, "학교", "팀장"),
                List.of(ExperienceDetail.restore(10L, List.of("협업"), "역할 분담", "장려상")));
    }

    private static MockHttpServletRequestBuilder asMe(MockHttpServletRequestBuilder request) {
        return request.with(jwt().jwt(token -> token.subject("7")));
    }

    private static MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return asMe(request).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void 목록은_토큰의_회원_경험을_화면_필드_이름으로_준다() throws Exception {
        when(experiences.list(7L)).thenReturn(List.of(saved()));

        mvc.perform(asMe(get(PATH)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].type").value("CONTEST"))
                .andExpect(jsonPath("$.data[0].startedOn").value("2025-03-04"))
                .andExpect(jsonPath("$.data[0].endedOn").isEmpty())
                .andExpect(jsonPath("$.data[0].organization").value("학교"))
                .andExpect(jsonPath("$.data[0].stories[0].id").value(10))
                .andExpect(jsonPath("$.data[0].stories[0].keywords[0]").value("협업"))
                .andExpect(jsonPath("$.data[0].stories[0].result").value("장려상"));
    }

    @Test
    void 만들면_201과_서버_ID가_붙은_경험을_준다() throws Exception {
        when(experiences.create(eq(7L), any(), any())).thenReturn(saved());

        mvc.perform(json(post(PATH), BODY).header("Idempotency-Key", "key-1"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.stories[0].id").value(10));

        ArgumentCaptor<ExperienceCommand> command = ArgumentCaptor.forClass(ExperienceCommand.class);
        verify(experiences).create(eq(7L), command.capture(), eq("key-1"));
        assertThat(command.getValue().details()).containsExactly(new ExperienceCommand.Detail(null, List.of("협업"), "역할 분담", "장려상"));
    }

    @Test
    void 고치고_지운다() throws Exception {
        when(experiences.update(eq(7L), eq(1L), any())).thenReturn(saved());

        mvc.perform(json(put(PATH + "/1"), BODY)).andExpect(status().isOk()).andExpect(jsonPath("$.data.id").value(1));
        mvc.perform(asMe(delete(PATH + "/1"))).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());

        verify(experiences).delete(7L, 1L);
    }

    @Test
    void 없거나_남의_경험은_404다() throws Exception {
        doThrow(new ExperienceNotFoundException()).when(experiences).delete(7L, 2L);

        mvc.perform(asMe(delete(PATH + "/2")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-BUSINESS-201"));
    }

    @Test
    void 형식이_틀리면_400이고_유스케이스를_부르지_않는다() throws Exception {
        mvc.perform(json(post(PATH), "{\"title\":\" \",\"stories\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"))
                .andExpect(jsonPath("$.error.validationErrors.title").exists())
                .andExpect(jsonPath("$.error.validationErrors.stories").exists());
        mvc.perform(json(post(PATH), BODY.replace("2025-03-04", "2025-03")))
                .andExpect(status().isBadRequest());
        mvc.perform(json(post(PATH), BODY.replace("CONTEST", "WRONG")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(experiences);
    }

    @Test
    void 도메인_규칙을_어기면_400이고_이유를_detail에_담는다() throws Exception {
        when(experiences.create(eq(7L), any(), any())).thenThrow(new InvalidExperienceException("종료일은 시작일 이후여야 합니다."));

        mvc.perform(json(post(PATH), BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.errorCode").value("BACKEND-GLOBAL-101"))
                .andExpect(jsonPath("$.error.detail").value("종료일은 시작일 이후여야 합니다."));
    }

    @Test
    void 토큰이_없거나_틀리면_401이다() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).header("Authorization", "Bearer forged")).andExpect(status().isUnauthorized());
        mvc.perform(post(PATH).contentType(MediaType.APPLICATION_JSON).content(BODY)).andExpect(status().isUnauthorized());

        verifyNoInteractions(experiences);
    }
}
