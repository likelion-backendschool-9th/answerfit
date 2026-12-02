package com.likelion.answerfit.user.application.port.in;

/**
 * 프로필 수정. photo가 있으면 그 사진으로 바꾸고, useDefaultPhoto면 기본 사진으로 되돌린다.
 * 둘 다 아니면 사진은 그대로 둔다
 */
public record UpdateProfileCommand(String nickname, byte[] photo, boolean useDefaultPhoto) {
}
