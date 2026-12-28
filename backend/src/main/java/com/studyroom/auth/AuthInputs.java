package com.studyroom.auth;

import com.studyroom.common.text.TextNormalizer;
import jakarta.validation.Validator;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.nio.charset.StandardCharsets;
import org.springframework.stereotype.Component;

@Component
public class AuthInputs {
    public record Signup(String name, String email, String password, String passwordConfirmation) {
        @Override public String toString() { return "Signup[redacted]"; }
    }
    public record Login(String email, String password) {
        @Override public String toString() { return "Login[redacted]"; }
    }
    private record EmailInput(@Email @NotBlank String value) {}
    private final Validator validator;
    public AuthInputs(Validator validator) { this.validator = validator; }
    public String email(String raw) {
        String value = TextNormalizer.trimBoundaryWhitespace(raw);
        if (value == null || value.codePointCount(0, value.length()) > 254
                || !validator.validate(new EmailInput(value)).isEmpty()) {
            throw AuthFailure.validation("email", "254자 이하의 이메일을 입력해 주세요.");
        }
        return value;
    }
    public String name(String raw) {
        String value = TextNormalizer.trimBoundaryWhitespace(raw);
        int size = value == null ? 0 : value.codePointCount(0, value.length());
        if (size < 2 || size > 50) throw AuthFailure.validation("name", "이름은 2~50자로 입력해 주세요.");
        return value;
    }
    public void password(String value, boolean signup) {
        if (value == null || value.codePointCount(0, value.length()) < (signup ? 8 : 1)
                || value.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw AuthFailure.validation("password", signup ? "비밀번호는 8자 이상, UTF-8 72바이트 이하로 입력해 주세요."
                    : "비밀번호는 1자 이상, UTF-8 72바이트 이하로 입력해 주세요.");
        }
        if (signup && !hasThreeKinds(value)) {
            throw AuthFailure.validation("password", "영문 대문자·소문자·숫자·특수문자 중 3종류 이상을 포함해 주세요.");
        }
    }
    private static boolean hasThreeKinds(String value) {
        int kinds = 0;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c >= 'a' && c <= 'z') kinds |= 1;
            else if (c >= 'A' && c <= 'Z') kinds |= 2;
            else if (c >= '0' && c <= '9') kinds |= 4;
            else if (c >= 0x21 && c <= 0x7e) kinds |= 8;
        }
        return Integer.bitCount(kinds) >= 3;
    }
    public void signupPassword(String password, String confirmation) {
        password(password, true);
        if (!password.equals(confirmation)) throw AuthFailure.validation("passwordConfirmation", "비밀번호가 일치하지 않습니다.");
    }
}
