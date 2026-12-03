package com.likelion.answerfit.aitoken.application.port.out;

import java.util.List;

public interface AdminRecipientsPort {

    /** 정지·탈퇴하지 않은 관리자 */
    List<Long> activeAdminIds();
}
