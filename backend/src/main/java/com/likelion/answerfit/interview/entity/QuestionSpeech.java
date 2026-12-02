package com.likelion.answerfit.interview.entity;

import java.time.Instant;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.springframework.util.Assert;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 질문을 읽은 음성(MP3). 같은 문장과 목소리면 다시 쓴다. 키는 목소리와 문장의 SHA-256이다. */
@Entity
@Table(name = "question_speeches")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class QuestionSpeech {

    // 질문 하나를 읽은 음성은 수십 KB다. 넉넉히 1MiB까지 둔다.
    public static final int MAX_BYTES = 1024 * 1024;

    @Id
    @Column(name = "speech_key", length = 64)
    private String speechKey;

    @Column(name = "voice", nullable = false, length = 50)
    private String voice;

    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "audio", nullable = false, length = MAX_BYTES)
    private byte[] audio;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public QuestionSpeech(String speechKey, String voice, byte[] audio) {
        Assert.hasText(speechKey, "음성 키는 필수입니다.");
        Assert.hasText(voice, "목소리는 필수입니다.");
        Assert.isTrue(audio != null && audio.length > 0 && audio.length <= MAX_BYTES, "음성은 1바이트 이상 1MiB 이하입니다.");
        this.speechKey = speechKey;
        this.voice = voice;
        this.audio = audio.clone();
    }

    public byte[] getAudio() {
        return audio.clone();
    }
}
