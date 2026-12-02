package com.likelion.answerfit.document.application.service;

import com.likelion.answerfit.document.application.port.in.DocumentGroupUseCase;
import com.likelion.answerfit.document.application.port.out.DocumentGroupPort;
import com.likelion.answerfit.document.domain.model.DocumentGroupView;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.in.MemberUseCase;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class DocumentGroupService implements DocumentGroupUseCase {
    private final DocumentGroupPort groups;
    private final MemberUseCase members;

    private void check(long memberId) {
        if (members.getMe(memberId).isSuspended()) throw new CustomException(ErrorCode.SUSPENDED);
    }

    @Transactional(readOnly = true)
    public List<DocumentGroupView> list(long memberId) {
        check(memberId);
        return groups.list(memberId);
    }

    public void rename(long memberId, long id, String name) {
        check(memberId);
        String clean = name == null ? "" : name.trim();
        if (clean.isEmpty() || clean.codePointCount(0, clean.length()) > 30)
            throw new CustomException(ErrorCode.INVALID_INPUT, "이름은 1~30자로 입력해 주세요.");
        if (!groups.rename(memberId, id, clean)) throw new CustomException(ErrorCode.FORBIDDEN);
    }

    public void delete(long memberId, long id) {
        check(memberId);
        if (!groups.delete(memberId, id)) throw new CustomException(ErrorCode.FORBIDDEN);
    }
}
