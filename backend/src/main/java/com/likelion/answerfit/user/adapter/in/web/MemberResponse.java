package com.likelion.answerfit.user.adapter.in.web;

import com.likelion.answerfit.user.application.port.in.MemberView;
import com.likelion.answerfit.user.domain.model.Role;

/** 프론트 Session 형식. role은 "member" 또는 "admin" */
public record MemberResponse(String email, String nickname, String role) {

    static MemberResponse from(MemberView member) {
        return new MemberResponse(member.email(), member.nickname(), member.role() == Role.ADMIN ? "admin" : "member");
    }
}
