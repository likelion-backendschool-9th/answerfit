package com.likelion.answerfit.interview.application.port.in;
import java.io.IOException;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.storage.domain.Download;
public interface InterviewVideoUseCase {
    void upload(long memberId, long sessionId, long questionId, Upload upload) throws IOException;
    /** 답변하는 동안 따로 녹음한 WAV. 서버가 영상 대신 글자로 바꾼다(#137). 다시 올리면 바꾼다 */
    void uploadAudio(long memberId, long sessionId, long questionId, Upload upload) throws IOException;
    Download download(long memberId, long sessionId, long questionId) throws IOException;
    void discard(long memberId, long sessionId) throws IOException;
    void cleanupExpired();
}
