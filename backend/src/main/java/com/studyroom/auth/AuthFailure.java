package com.studyroom.auth;

import java.util.List;
import org.springframework.http.HttpStatus;

public final class AuthFailure extends RuntimeException {
    public record FieldError(String field, String message) {}
    private final HttpStatus status;
    private final String code;
    private final List<FieldError> fields;
    private final long retryAfter;

    public AuthFailure(HttpStatus status, String code, String message) { this(status, code, message, List.of(), 0); }
    public AuthFailure(HttpStatus status, String code, String message, List<FieldError> fields, long retryAfter) {
        super(message); this.status = status; this.code = code; this.fields = List.copyOf(fields); this.retryAfter = retryAfter;
    }
    public HttpStatus status() { return status; }
    public String code() { return code; }
    public List<FieldError> fields() { return fields; }
    public long retryAfter() { return retryAfter; }
    public static AuthFailure invalidCredentials() {
        return new AuthFailure(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "이메일 또는 비밀번호가 올바르지 않습니다.");
    }
    public static AuthFailure validation(String field, String message) {
        return new AuthFailure(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "입력값을 확인해 주세요.", List.of(new FieldError(field, message)), 0);
    }
}
