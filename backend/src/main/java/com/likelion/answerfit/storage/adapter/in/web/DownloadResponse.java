package com.likelion.answerfit.storage.adapter.in.web;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import com.likelion.answerfit.storage.domain.Download;
import org.springframework.core.io.AbstractResource;
import org.springframework.core.io.Resource;
import org.springframework.http.*;
public final class DownloadResponse {
    private DownloadResponse() {}
    public static ResponseEntity<Resource> of(Download download, boolean attachment) {
        Resource resource = new AbstractResource() {
            public String getDescription() { return "회원 원본 파일"; }
            public long contentLength() { return download.size(); }
            public String getFilename() { return download.filename(); }
            public InputStream getInputStream() throws IOException { return download.content().open(); }
        };
        String filename = download.filename().replace('/', '_').replace((char)92, '_').replaceAll("[\\p{Cntrl}]", "_");
        var disposition = attachment ? ContentDisposition.attachment() : ContentDisposition.inline();
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(download.mediaType()))
            .contentLength(download.size()).header(HttpHeaders.CONTENT_DISPOSITION, disposition.filename(filename, StandardCharsets.UTF_8).build().toString())
            .header(HttpHeaders.CACHE_CONTROL, "private, no-store").header("X-Content-Type-Options", "nosniff").body(resource);
    }
}
