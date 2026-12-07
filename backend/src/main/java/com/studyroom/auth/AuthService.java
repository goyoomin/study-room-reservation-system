package com.studyroom.auth;

import com.studyroom.member.*;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {
    private final MemberRepository members;
    private final PasswordEncoder passwords;
    private final AuthInputs inputs;
    private final String dummyHash;
    public AuthService(MemberRepository members, PasswordEncoder passwords, AuthInputs inputs) {
        this.members = members; this.passwords = passwords; this.inputs = inputs;
        dummyHash = passwords.encode(java.util.UUID.randomUUID().toString());
    }
    @Transactional
    public MemberResponse signup(AuthInputs.Signup request) {
        String email = normalizeEmail(request.email());
        String name = inputs.name(request.name());
        inputs.signupPassword(request.password(), request.passwordConfirmation());
        try {
            var member = Member.create(email, name, passwords.encode(request.password()), Member.Role.USER, Instant.now());
            return MemberResponse.from(members.saveAndFlush(member));
        } catch (DataIntegrityViolationException error) {
            // 가입 필드/역할은 이미 검증했다. 이메일 UNIQUE 경쟁은 DB에서 최종 판정한다.
            if (hasSqlState(error, "23505")) {
                throw new AuthFailure(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS", "이미 사용 중인 이메일입니다.");
            }
            throw error;
        }
    }
    public Member authenticate(String normalizedEmail, String password) {
        var member = members.findByEmail(normalizedEmail);
        String hash = member.map(Member::getPasswordHash).orElse(dummyHash);
        boolean matches = passwords.matches(password, hash);
        if (member.isEmpty() || !matches) throw AuthFailure.invalidCredentials();
        return member.get();
    }
    public String normalizeEmail(String raw) {
        return inputs.email(members.normalizeEmail(inputs.email(raw)));
    }
    public MemberResponse me(SessionMember principal) {
        return members.findById(principal.memberId()).map(MemberResponse::from)
                .orElseThrow(() -> new AuthFailure(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "로그인이 필요합니다."));
    }
    private static boolean hasSqlState(Throwable error, String state) {
        for (Throwable e = error; e != null; e = e.getCause())
            if (e instanceof java.sql.SQLException sql && state.equals(sql.getSQLState())) return true;
        return false;
    }
}
