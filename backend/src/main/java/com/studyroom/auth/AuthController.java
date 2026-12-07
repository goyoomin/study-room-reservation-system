package com.studyroom.auth;

import jakarta.servlet.http.*;
import java.util.List;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth")
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class AuthController {
    private final AuthService service;
    private final AuthInputs inputs;
    private final HttpSessionSecurityContextRepository contexts;
    private final HttpSessionCsrfTokenRepository csrf;
    private final SessionCookies cookies;
    private final LoginAttemptLimiter limiter;
    public AuthController(AuthService service, AuthInputs inputs, HttpSessionSecurityContextRepository contexts,
            HttpSessionCsrfTokenRepository csrf, SessionCookies cookies, LoginAttemptLimiter limiter) {
        this.service = service; this.inputs = inputs; this.contexts = contexts; this.csrf = csrf; this.cookies = cookies; this.limiter = limiter;
    }
    @GetMapping("/csrf")
    ResponseEntity<?> csrf(CsrfToken token) {
        return ok(Map.of("headerName", token.getHeaderName(), "token", token.getToken()));
    }
    @PostMapping("/signup")
    ResponseEntity<MemberResponse> signup(@RequestBody AuthInputs.Signup input) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(service.signup(input));
    }
    @PostMapping("/login")
    ResponseEntity<MemberResponse> login(@RequestBody AuthInputs.Login input, HttpServletRequest req, HttpServletResponse res) {
        inputs.password(input.password(), false);
        String email = service.normalizeEmail(input.email());
        var member = limiter.execute(req.getRemoteAddr(), email, () -> service.authenticate(email, input.password()));
        var principal = SessionMember.from(member);
        var authentication = UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + principal.role().name())));
        new ChangeSessionIdAuthenticationStrategy().onAuthentication(authentication, req, res);
        new CsrfAuthenticationStrategy(csrf).onAuthentication(authentication, req, res);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, req, res);
        return ok(MemberResponse.from(member));
    }
    @GetMapping("/me")
    ResponseEntity<MemberResponse> me(Authentication authentication) {
        return ok(service.me((SessionMember) authentication.getPrincipal()));
    }
    @PostMapping("/logout")
    ResponseEntity<Void> logout(HttpServletRequest req, HttpServletResponse res, Authentication authentication) {
        csrf.saveToken(null, req, res);
        new SecurityContextLogoutHandler().logout(req, res, authentication);
        cookies.clear(req, res);
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }
    private static <T> ResponseEntity<T> ok(T value) { return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value); }
}
