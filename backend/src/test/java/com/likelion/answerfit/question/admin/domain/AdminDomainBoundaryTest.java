package com.likelion.answerfit.question.admin.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class AdminDomainBoundaryTest {
    @Test
    void 도메인은_자바와_자체_도메인만_import한다() throws Exception {
        verifyImports("domain", "domain");
    }

    @Test
    void 애플리케이션은_어댑터와_웹_저장_형식을_import하지_않는다() throws Exception {
        verifyImports("application", "application", "domain");
    }

    private void verifyImports(String layer, String... allowedLayers) throws Exception {
        String base = "com.likelion.answerfit.question.admin.";
        var relative = Path.of("src/main/java/com/likelion/answerfit/question/admin", layer);
        var root = Files.isDirectory(relative) ? relative : Path.of("backend").resolve(relative);
        assertThat(Files.isDirectory(root)).as("관리자 %s 소스 디렉터리: %s", layer, root.toAbsolutePath()).isTrue();
        var imports = Pattern.compile("(?m)^\\s*import\\s+(?:static\\s+)?([\\w.]+)(?:\\.\\*)?\\s*;");
        try (var files = Files.walk(root)) {
            for (var file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                var matcher = imports.matcher(Files.readString(file));
                while (matcher.find()) {
                    String dependency = matcher.group(1);
                    boolean allowed = dependency.startsWith("java.")
                            || java.util.Arrays.stream(allowedLayers).anyMatch(prefix -> dependency.startsWith(base + prefix + "."));
                    assertThat(allowed).as("%s의 %s 의존성 %s", file, layer, dependency).isTrue();
                }
            }
        }
    }
}
