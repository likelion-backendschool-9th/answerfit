package com.likelion.answerfit.audit;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.IllegalTransactionStateException;

import com.likelion.answerfit.audit.application.port.in.AdminAction;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction;

/** 이력은 조치와 같은 트랜잭션에서만 남긴다. 테스트 트랜잭션 없이 부른다 */
@SpringBootTest
class RecordAdminActionTransactionTest {

    @Autowired private RecordAdminAction recorder;

    @Test
    void 트랜잭션_밖에서는_남길_수_없다() {
        assertThatThrownBy(() -> recorder.record(new RecordAdminAction.Entry(1L, AdminAction.NOTICE_DELETE, "1", null, null, null)))
                .isInstanceOf(IllegalTransactionStateException.class);
    }
}
