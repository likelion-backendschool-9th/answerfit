package com.likelion.answerfit.storage.application.port.out;
import java.io.IOException;
import java.io.InputStream;
import java.util.Optional;
import java.util.Set;
import com.likelion.answerfit.storage.domain.Upload;
public interface BlobStoragePort {
    record Blob(String key, long size, String mediaType) {}
    Blob save(Upload upload, long maximum, Set<String> allowed) throws IOException;
    Optional<Blob> find(String key) throws IOException;
    InputStream open(String key) throws IOException;
    void delete(String key) throws IOException;
}
