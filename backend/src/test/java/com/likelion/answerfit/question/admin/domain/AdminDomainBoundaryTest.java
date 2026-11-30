package com.likelion.answerfit.question.admin.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class AdminDomainBoundaryTest {
    @Test
    void 도메인은_자바와_자체_도메인만_import한다() throws Exception {
        var relative = Path.of("src/main/java/com/likelion/answerfit/question/admin/domain");
        var root = Files.isDirectory(relative) ? relative : Path.of("backend").resolve(relative);
        assertThat(Files.isDirectory(root)).as("관리자 도메인 소스 디렉터리: %s", root.toAbsolutePath()).isTrue();
        var imports = Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?([\\w.]+)(?:\\.\\*)?\\s*;");
        try (var files = Files.walk(root)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                var matcher = imports.matcher(Files.readString(file));
                while (matcher.find()) {
                    String dependency = matcher.group(1);
                    assertThat(dependency).as("%s의 도메인 의존성", file)
                            .satisfiesAnyOf(
                                    value -> assertThat(value).startsWith("java."),
                                    value -> assertThat(value).startsWith("com.likelion.answerfit.question.admin.domain."));
                }
            }
        }
    }
}
