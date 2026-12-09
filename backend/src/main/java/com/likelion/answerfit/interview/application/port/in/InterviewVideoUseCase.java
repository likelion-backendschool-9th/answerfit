package com.likelion.answerfit.interview.application.port.in;
import java.io.IOException;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.storage.domain.Download;
public interface InterviewVideoUseCase {
    /** audio는 답변을 글자로 바꿀 때 쓰는 음성이다. 없으면 null이다. */
    void upload(long memberId, long sessionId, long questionId, Upload upload, Upload audio) throws IOException;
    Download download(long memberId, long sessionId, long questionId) throws IOException;
    void discard(long memberId, long sessionId) throws IOException;
    void cleanupExpired();
}
