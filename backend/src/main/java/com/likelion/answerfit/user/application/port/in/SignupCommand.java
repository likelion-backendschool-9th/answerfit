package com.likelion.answerfit.user.application.port.in;

/** 이메일 가입 요청. photo는 없으면 null이다 */
public record SignupCommand(String email, String password, String nickname, Consents consents, ProfilePhoto photo) {

    /** 필수 동의 세 가지 */
    public record Consents(boolean termsOfService, boolean privacyCollection, boolean interviewRecording) {

        public boolean allAgreed() {
            return termsOfService && privacyCollection && interviewRecording;
        }
    }

    /** 올린 사진 파일의 내용 */
    public record ProfilePhoto(byte[] contents) {
    }
}
