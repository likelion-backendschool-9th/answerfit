package com.likelion.answerfit.storage.domain;
import java.io.InputStream;
import java.io.IOException;
public record Upload(String filename, String mediaType, long size, Content content) {
    public interface Content { InputStream open() throws IOException; }
}
