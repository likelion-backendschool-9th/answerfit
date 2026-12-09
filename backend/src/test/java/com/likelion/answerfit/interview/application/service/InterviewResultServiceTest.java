package com.likelion.answerfit.interview.application.service;
import com.likelion.answerfit.interview.application.port.out.InterviewResultPort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.UserStatus;
import com.likelion.answerfit.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class InterviewResultServiceTest {
    @Test void 제목의_빈값과_40자_경계를_검사한다() {
        var results = mock(InterviewResultPort.class);
        var members = mock(MemberUseCase.class);
        when(members.getMe(1L)).thenReturn(new MemberView(1L, "a@example.test", "회원", Role.USER, UserStatus.ACTIVE, null, null, null));
        var service = new InterviewResultService(results, members);
        for (String invalid : new String[]{null, "   ", "가".repeat(41)})
            assertThatThrownBy(() -> service.rename(1, 2, invalid)).isInstanceOf(CustomException.class);
        verifyNoInteractions(results);
        String maximum = "가".repeat(40);
        when(results.rename(1, 2, maximum)).thenReturn(true);
        service.rename(1, 2, maximum);
        verify(results).rename(1, 2, maximum);
    }
}
