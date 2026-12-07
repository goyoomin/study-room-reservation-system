package com.studyroom.auth;

import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class SessionCookies {
    private final boolean secure;
    public SessionCookies(@Value("${server.servlet.session.cookie.secure:false}") boolean secure) { this.secure = secure; }
    public void clear(HttpServletRequest request, HttpServletResponse response) {
        String path = request.getContextPath().isEmpty() ? "/" : request.getContextPath();
        response.addHeader("Set-Cookie", ResponseCookie.from("JSESSIONID", "").path(path).maxAge(0)
                .httpOnly(true).secure(secure || request.isSecure()).sameSite("Lax").build().toString());
    }
}
