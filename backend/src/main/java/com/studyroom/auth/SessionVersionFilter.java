package com.studyroom.auth;

import com.studyroom.member.MemberRepository;
import com.studyroom.common.error.ProblemWriter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

public class SessionVersionFilter extends OncePerRequestFilter {
    private final MemberRepository members;
    private final ObjectMapper mapper;
    private final SessionCookies cookies;
    public SessionVersionFilter(MemberRepository members, ObjectMapper mapper, SessionCookies cookies) {
        this.members = members; this.mapper = mapper; this.cookies = cookies;
    }
    @Override protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof SessionMember session) {
            boolean current;
            try {
                current = members.findById(session.memberId())
                        .filter(m -> m.getSecurityVersion() == session.securityVersion() && m.getRole() == session.role()).isPresent();
            } catch (DataAccessException | CannotCreateTransactionException e) {
                ProblemWriter.write(mapper, req, res, HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_TEMPORARILY_UNAVAILABLE", "잠시 후 다시 시도해 주세요.", List.of(), 0);
                return;
            }
            if (!current) {
                var httpSession = req.getSession(false);
                if (httpSession != null) httpSession.invalidate();
                SecurityContextHolder.clearContext();
                cookies.clear(req, res);
                ProblemWriter.write(mapper, req, res, HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "다시 로그인해 주세요.", List.of(), 0);
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
