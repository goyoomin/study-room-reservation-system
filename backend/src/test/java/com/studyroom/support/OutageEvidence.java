package com.studyroom.support;

import java.io.IOException;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Set;

/** 실제 DB 중단 검사의 제한된 HTTP 진단 파일. 응답 본문은 저장하지 않는다. */
public final class OutageEvidence {
    private static final Set<String> CODES = Set.of("SERVICE_TEMPORARILY_UNAVAILABLE",
            "AUTHENTICATION_REQUIRED", "ACCESS_DENIED", "INTERNAL_SERVER_ERROR");
    private OutageEvidence() {}
    public static void record(Path report, String phase, int status, String body) throws IOException {
        if ((!"stopped".equals(phase) && !"evicted".equals(phase)) || status < 100 || status > 599) {
            throw new IllegalArgumentException("허용된 연결 상태와 HTTP 상태만 기록할 수 있습니다.");
        }
        String code = "UNAVAILABLE";
        try {
            Object value = JsonPath.read(body, "$.code");
            if (value instanceof String text && CODES.contains(text)) code = text;
        } catch (RuntimeException ignored) {
            // 파싱 예외 메시지와 입력 본문을 진단에 넣지 않는다.
        }
        Files.createDirectories(report.toAbsolutePath().getParent());
        Files.writeString(report, String.format(Locale.ROOT,
                "{\"phase\":\"%s\",\"status\":%d,\"code\":\"%s\"}%n", phase, status, code),
                StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
