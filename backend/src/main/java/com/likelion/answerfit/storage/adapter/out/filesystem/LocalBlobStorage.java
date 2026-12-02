package com.likelion.answerfit.storage.adapter.out.filesystem;
import java.io.IOException;
import java.io.InputStream;
import java.io.BufferedInputStream;
import java.nio.file.*;
import java.util.*;
import com.likelion.answerfit.storage.application.port.out.BlobStoragePort;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
@Component
public class LocalBlobStorage implements BlobStoragePort {
    private static final Map<String, String> EXTENSIONS = Map.of("application/pdf", ".pdf", "video/webm", ".webm", "video/mp4", ".mp4",
            "audio/wav", ".wav");
    private final Path root;
    public LocalBlobStorage(@Value("${answerfit.storage.directory:./.local-data/uploads}") String directory) throws IOException {
        root = Path.of(directory).toAbsolutePath().normalize(); Files.createDirectories(root);
    }
    private Path path(String key) {
        try {
            if (key == null) throw new IllegalArgumentException();
            int dot = key.lastIndexOf('.');
            if (dot < 0 || !Set.of(".pdf", ".webm", ".mp4", ".wav").contains(key.substring(dot))
                    || !UUID.fromString(key.substring(0, dot)).toString().equals(key.substring(0, dot))) throw new IllegalArgumentException();
        } catch (IllegalArgumentException invalid) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "저장 파일 키가 올바르지 않아요.");
        }
        return root.resolve(key);
    }
    public Blob save(Upload upload, long maximum, Set<String> allowed) throws IOException {
        String type = upload.mediaType() == null ? "" : upload.mediaType().split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        if (upload.size() <= 0 || upload.size() > maximum)
            throw new CustomException(ErrorCode.INVALID_INPUT, "파일이 비었거나 허용 용량을 넘었어요.");
        if (!allowed.contains(type) || !EXTENSIONS.containsKey(type))
            throw new CustomException(ErrorCode.INVALID_INPUT, "지원하지 않는 파일 형식이에요.");
        String key = UUID.randomUUID() + EXTENSIONS.get(type);
        Path target = path(key);
        try (var input = new BufferedInputStream(upload.content().open())) {
            input.mark(16); byte[] head = input.readNBytes(16); input.reset();
            boolean valid = switch (type) {
                case "application/pdf" -> head.length >= 5 && new String(head, 0, 5, java.nio.charset.StandardCharsets.US_ASCII).equals("%PDF-");
                case "video/webm" -> head.length >= 4 && head[0] == 0x1a && head[1] == 0x45 && head[2] == (byte)0xdf && head[3] == (byte)0xa3;
                case "video/mp4" -> head.length >= 8 && new String(head, 4, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("ftyp");
                case "audio/wav" -> head.length >= 12 && new String(head, 0, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("RIFF")
                        && new String(head, 8, 4, java.nio.charset.StandardCharsets.US_ASCII).equals("WAVE");
                default -> false;
            };
            if (!valid) throw new CustomException(ErrorCode.INVALID_INPUT, "파일 내용과 형식이 맞지 않아요.");
            long total = 0;
            try (var output = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                byte[] buffer = new byte[64 * 1024]; int read;
                while ((read = input.read(buffer)) != -1) {
                    total += read;
                    if (total > maximum) throw new CustomException(ErrorCode.INVALID_INPUT, "파일 허용 용량을 넘었어요.");
                    output.write(buffer, 0, read);
                }
            }
            if (total != upload.size()) throw new CustomException(ErrorCode.INVALID_INPUT, "파일이 완전히 전송되지 않았어요.");
            return new Blob(key, total, type);
        } catch (IOException | RuntimeException failure) { Files.deleteIfExists(target); throw failure; }
    }
    public Optional<Blob> find(String key) throws IOException {
        Path file = path(key);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
        String type = key.endsWith(".pdf") ? "application/pdf" : key.endsWith(".webm") ? "video/webm"
                : key.endsWith(".wav") ? "audio/wav" : "video/mp4";
        return Optional.of(new Blob(key, Files.size(file), type));
    }
    public InputStream open(String key) throws IOException { return Files.newInputStream(path(key), LinkOption.NOFOLLOW_LINKS); }
    public void delete(String key) throws IOException { Files.deleteIfExists(path(key)); }
}
