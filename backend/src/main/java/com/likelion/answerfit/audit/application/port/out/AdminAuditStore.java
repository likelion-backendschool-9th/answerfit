package com.likelion.answerfit.audit.application.port.out;

import java.time.Instant;

import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase.Page;
import com.likelion.answerfit.audit.application.port.in.AdminAuditUseCase.Query;
import com.likelion.answerfit.audit.application.port.in.RecordAdminAction.Entry;

public interface AdminAuditStore {

    void save(Entry entry, Instant at);

    /** 최신순 */
    Page search(Query query);

    /** cutoff보다 먼저 남긴 것을 지운다 */
    int deleteBefore(Instant cutoff);
}
