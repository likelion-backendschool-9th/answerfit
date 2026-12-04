package com.likelion.answerfit.interview.application.port.out;

import java.time.Instant;
import java.util.Optional;

import com.likelion.answerfit.interview.application.port.in.PtUseCase.PtView;

/**
 * 본인의 진행 중인 PT 회차만 다룬다. 남의 회차를 바꾸려 하면 403, 끝난 회차나 맞지 않는 단계면 409다.
 * 바꾸는 메서드는 회차 행을 잠가 같은 요청이 겹쳐도 한 번만 반영한다.
 */
public interface PtStore {

    /** serverTime은 now다. */
    Optional<PtView> find(long memberId, long sessionId, Instant now);

    /** 이 회차의 후보가 아니면 400이다. */
    void select(long memberId, long sessionId, long articleId, Instant now);

    void writeMemo(long memberId, long sessionId, String memo);

    PtView startPresentation(long memberId, long sessionId, Instant now);
}
