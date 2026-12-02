package com.likelion.answerfit.learning;

import com.likelion.answerfit.learning.application.service.LearningService;
import com.likelion.answerfit.learning.application.port.out.LearningPort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.UserStatus;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class LearningServiceTest {
    private final LearningPort data = mock(LearningPort.class);
    private final MemberUseCase members = mock(MemberUseCase.class);
    private final LearningService service = new LearningService(data, members);

    @Test
    void 탈퇴회원은_데이터를_조회하지_않는다() {
        when(members.getMe(1L)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> service.get(1)).isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.UNAUTHORIZED);
        verifyNoInteractions(data);
    }

    @Test
    void 정지회원은_데이터를_조회하지_않는다() {
        when(members.getMe(1L)).thenReturn(new MemberView(1L, "a@b.com", "사용자", Role.USER,
                UserStatus.SUSPENDED, "사유", null, null));
        assertThatThrownBy(() -> service.get(1)).isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.SUSPENDED);
        verifyNoInteractions(data);
    }
}
