package com.likelion.answerfit.document.application.service;
import com.likelion.answerfit.document.application.port.out.DocumentGroupPort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.UserStatus;
import com.likelion.answerfit.global.exception.CustomException;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class DocumentGroupServiceTest {
    @Test void 이름의_빈값과_30자_경계를_검사한다() {
        var groups = mock(DocumentGroupPort.class);
        var members = mock(MemberUseCase.class);
        when(members.getMe(1L)).thenReturn(new MemberView(1L, "a@example.test", "회원", Role.USER, UserStatus.ACTIVE, null, null, null));
        var service = new DocumentGroupService(groups, members);
        for (String invalid : new String[]{null, "   ", "가".repeat(31)})
            assertThatThrownBy(() -> service.rename(1, 2, invalid)).isInstanceOf(CustomException.class);
        verifyNoInteractions(groups);
        String maximum = "가".repeat(30);
        when(groups.rename(1, 2, maximum)).thenReturn(true);
        service.rename(1, 2, " " + maximum + " ");
        verify(groups).rename(1, 2, maximum);
    }
}
