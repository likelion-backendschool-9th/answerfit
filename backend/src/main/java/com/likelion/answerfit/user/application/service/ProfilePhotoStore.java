package com.likelion.answerfit.user.application.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

import javax.imageio.ImageIO;

import org.springframework.stereotype.Component;

import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.user.application.port.out.ProfileImagePort;

import lombok.RequiredArgsConstructor;

/** 프로필 사진을 검사해 저장한다. 이메일 가입과 프로필 수정이 같이 쓴다 */
@Component
@RequiredArgsConstructor
class ProfilePhotoStore {

    private static final int MAX_PHOTO_BYTES = 5 * 1024 * 1024;
    private static final int MAX_PHOTO_DIMENSION = 4096;

    private final ProfileImagePort profileImagePort;

    /** JPG·PNG만, 5MB·4096픽셀 이하, 픽셀까지 읽히는 사진만 받는다 */
    String store(byte[] contents) {
        if (contents.length > MAX_PHOTO_BYTES) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진은 5MB 이하로 올려 주세요.");
        }
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(contents))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new CustomException(ErrorCode.INVALID_INPUT, "JPG 또는 PNG 사진을 올려 주세요.");
            }
            var reader = readers.next();
            String format;
            try {
                format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!"jpeg".equals(format) && !"png".equals(format)) {
                    throw new CustomException(ErrorCode.INVALID_INPUT, "JPG 또는 PNG 사진을 올려 주세요.");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width < 1 || height < 1 || width > MAX_PHOTO_DIMENSION || height > MAX_PHOTO_DIMENSION) {
                    throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진은 가로와 세로 각각 4096픽셀 이하로 올려 주세요.");
                }
                reader.addIIOReadWarningListener((source, warning) -> {
                    throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진을 읽을 수 없습니다.");
                });
                reader.read(0);
            } finally {
                reader.dispose();
            }
            String key = UUID.randomUUID().toString();
            profileImagePort.save(key, "image/" + format, contents);
            return key;
        } catch (IOException exception) {
            throw new CustomException(ErrorCode.INVALID_INPUT, "프로필 사진을 읽을 수 없습니다.");
        }
    }
}
