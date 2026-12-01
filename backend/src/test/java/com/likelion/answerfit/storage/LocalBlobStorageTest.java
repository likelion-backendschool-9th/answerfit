package com.likelion.answerfit.storage;

import com.likelion.answerfit.storage.adapter.out.filesystem.LocalBlobStorage;
import com.likelion.answerfit.storage.domain.Upload;
import com.likelion.answerfit.global.exception.CustomException;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.assertj.core.api.Assertions.*;

class LocalBlobStorageTest {
    @TempDir Path directory;
    private Upload pdf(byte[] bytes, long declared) {
        return new Upload("../../original.pdf", "application/pdf", declared, () -> new ByteArrayInputStream(bytes));
    }
    @Test void 원래이름은_경로로_사용하지_않고_원본바이트를_보존한다() throws Exception {
        var files = new LocalBlobStorage(directory.toString());
        byte[] bytes = "%PDF-1.7\noriginal".getBytes();
        var saved = files.save(pdf(bytes, bytes.length), bytes.length, Set.of("application/pdf"));
        assertThat(saved.key()).doesNotContain("original", "/", "..");
        assertThat(files.find(saved.key())).isPresent();
        try (var input = files.open(saved.key())) { assertThat(input.readAllBytes()).isEqualTo(bytes); }
        files.delete(saved.key()); files.delete(saved.key());
        assertThat(files.find(saved.key())).isEmpty();
    }
    @Test void 빈파일_초과_위장형식_불완전전송을_거절하고_찌꺼기를_남기지_않는다() throws Exception {
        var files = new LocalBlobStorage(directory.toString());
        byte[] valid = "%PDF-1.7\n123456789".getBytes();
        for (Upload upload : new Upload[] {pdf(valid, 0), pdf(valid, 21), pdf("not-a-pdf".getBytes(), 9), pdf(valid, 10)}) {
            assertThatThrownBy(() -> files.save(upload, 20, Set.of("application/pdf"))).isInstanceOf(CustomException.class);
        }
        assertThatThrownBy(() -> files.save(pdf(valid, 10), 10, Set.of("application/pdf"))).isInstanceOf(CustomException.class);
        try (var paths = Files.list(directory)) { assertThat(paths.count()).isZero(); }
    }
    @Test void 경로탈출과_심볼릭링크를_차단한다() throws Exception {
        var files = new LocalBlobStorage(directory.toString());
        assertThatThrownBy(() -> files.open("../secret.pdf")).isInstanceOf(CustomException.class);
        String key = java.util.UUID.randomUUID() + ".pdf";
        Path target = directory.resolve("secret"); Files.writeString(target, "secret");
        Files.createSymbolicLink(directory.resolve(key), target);
        assertThat(files.find(key)).isEmpty();
        assertThatThrownBy(() -> files.open(key)).isInstanceOf(java.io.IOException.class);
    }
    @Test void PDF_5MiB와_영상_100MiB_경계에서_초과분은_입력을_열기전에_거절한다() throws Exception {
        var files = new LocalBlobStorage(directory.toString());
        for (long maximum : new long[] {5L * 1024 * 1024, 100L * 1024 * 1024}) {
            String type = maximum == 5L * 1024 * 1024 ? "application/pdf" : "video/webm";
            byte[] signature = type.equals("application/pdf") ? "%PDF-".getBytes() : new byte[] {0x1a, 0x45, (byte)0xdf, (byte)0xa3};
            var stream = new java.io.InputStream() {
                long read;
                public int read() { if (read >= maximum) return -1; int value = read < signature.length ? signature[(int)read] & 255 : 0; read++; return value; }
                public int read(byte[] buffer, int offset, int length) {
                    if (read >= maximum) return -1;
                    int count = (int)Math.min(length, maximum - read);
                    java.util.Arrays.fill(buffer, offset, offset + count, (byte)0);
                    for (int n = 0; n < count && read + n < signature.length; n++) buffer[offset + n] = signature[(int)read + n];
                    read += count; return count;
                }
            };
            var saved = files.save(new Upload("boundary", type, maximum, () -> stream), maximum, Set.of(type));
            assertThat(saved.size()).isEqualTo(maximum); files.delete(saved.key());
            assertThatThrownBy(() -> files.save(new Upload("over", type, maximum + 1, () -> { throw new AssertionError("용량 초과 파일을 읽으면 안 됨"); }), maximum, Set.of(type)))
                .isInstanceOf(CustomException.class);
        }
    }

}
