package com.likelion.answerfit.document.application.port.out;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
public interface DocumentFilesPort {
    record Source(String type, String title, String key, String filename, String text, String url) {}
    record Deleted(long id, String key) {}
    long createGroup(long memberId, String name, LocalDate interviewDate);
    void add(long memberId, long groupId, String type, String title, Source source);
    Optional<Source> find(long memberId, long id);
    List<Deleted> deletedFiles();
    void fileDeleted(long id, String key);
}
