package com.likelion.answerfit.document.application.port.in;
import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.storage.domain.Download;
public interface DocumentFilesUseCase {
    record Input(String title, String type, String source, String text, String url, Upload upload) {}
    long register(long memberId, String name, LocalDate interviewDate, List<Input> documents) throws IOException;
    Download download(long memberId, long id) throws IOException;
    void cleanupDeleted();
}
