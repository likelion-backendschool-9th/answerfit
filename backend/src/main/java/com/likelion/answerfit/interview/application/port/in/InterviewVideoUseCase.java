package com.likelion.answerfit.interview.application.port.in;
import java.io.IOException;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.storage.domain.Download;
public interface InterviewVideoUseCase {
    void upload(long memberId, long sessionId, long questionId, Upload upload) throws IOException;
    Download download(long memberId, long sessionId, long questionId) throws IOException;
    void discard(long memberId, long sessionId) throws IOException;
    void cleanupExpired();
}
