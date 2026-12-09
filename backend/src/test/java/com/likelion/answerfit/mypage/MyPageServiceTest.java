package com.likelion.answerfit.mypage;

import com.likelion.answerfit.mypage.application.service.MyPageService;
import com.likelion.answerfit.mypage.application.port.out.MyPagePort;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;
import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.domain.model.Role;
import com.likelion.answerfit.user.domain.model.UserStatus;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.mypage.domain.model.MyPageData.InterviewRecord;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class MyPageServiceTest {
    private final MyPagePort data = mock(MyPagePort.class);
    private final MemberUseCase members = mock(MemberUseCase.class);
    private final MyPageService service = new MyPageService(data, members);

    @Test
    void 탈퇴회원은_데이터를_조회하지_않는다() {
        when(members.getMe(1L)).thenThrow(new CustomException(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> service.records(1)).isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.UNAUTHORIZED);
        verifyNoInteractions(data);
    }

    @Test
    void 정지회원은_데이터를_조회하지_않는다() {
        when(members.getMe(1L)).thenReturn(new MemberView(1L, "a@b.com", "사용자", Role.USER,
                UserStatus.SUSPENDED, "사유", null, null));
        assertThatThrownBy(() -> service.records(1)).isInstanceOf(CustomException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.SUSPENDED);
        verifyNoInteractions(data);
    }

    @Test
    void 기록_검색은_제목에서_비슷한_말까지_찾는다() {
        when(members.getMe(1L)).thenReturn(new MemberView(1L, "a@b.com", "사용자", Role.USER,
                UserStatus.ACTIVE, null, null, null));
        when(data.records(1L)).thenReturn(List.of(record("1", "운영체제 면접"), record("2", "자기소개 연습")));

        var hits = service.searchRecords(1, "OS");

        assertThat(hits.ids()).containsExactly("1");
        assertThat(hits.interpretedKeyword()).isEqualTo("운영체제");
    }

    @Test
    void 정지회원은_기록을_검색하지_않는다() {
        when(members.getMe(1L)).thenReturn(new MemberView(1L, "a@b.com", "사용자", Role.USER,
                UserStatus.SUSPENDED, "사유", null, null));
        assertThatThrownBy(() -> service.searchRecords(1, "OS")).isInstanceOf(CustomException.class);
        verifyNoInteractions(data);
    }

    private static InterviewRecord record(String id, String title) {
        return new InterviewRecord(id, title, "CS", List.of(), "VOICE", 1, 0, null, null, Instant.EPOCH, null);
    }
}
