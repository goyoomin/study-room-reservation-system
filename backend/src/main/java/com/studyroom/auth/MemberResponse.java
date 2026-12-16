package com.studyroom.auth;

import com.studyroom.member.Member;
import java.time.Instant;

public record MemberResponse(String id, String name, String email, Member.Role role, Instant createdAt, Instant updatedAt) {
    public static MemberResponse from(Member m) {
        return new MemberResponse(m.getId().toString(), m.getName(), m.getEmail(), m.getRole(), m.getCreatedAt(), m.getUpdatedAt());
    }
}
