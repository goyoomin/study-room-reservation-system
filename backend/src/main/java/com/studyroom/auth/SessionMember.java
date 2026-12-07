package com.studyroom.auth;

import com.studyroom.member.Member;
import java.io.Serializable;
import java.security.Principal;

/** 세션에 비밀번호·이메일·JPA Entity를 보관하지 않는다. */
public record SessionMember(long memberId, Member.Role role, long securityVersion) implements Principal, Serializable {
    @Override public String getName() { return Long.toString(memberId); }
    public static SessionMember from(Member m) { return new SessionMember(m.getId(), m.getRole(), m.getSecurityVersion()); }
}
