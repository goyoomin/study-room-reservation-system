package com.studyroom.auth;

import com.studyroom.member.*;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/** 웹에 공개하지 않는 명시적 관리 작업. 모든 운영자 변경은 같은 전역 트랜잭션 잠금을 사용한다. */
@Service
public class AccountAdminService {
    private static final long ADMIN_LOCK = 7_310_003L;
    private final MemberRepository members;
    private final PasswordEncoder passwords;
    private final AuthInputs inputs;
    private final AuthService auth;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    public AccountAdminService(MemberRepository members, PasswordEncoder passwords, AuthInputs inputs,
            AuthService auth, JdbcTemplate jdbc, ObjectMapper mapper) {
        this.members=members; this.passwords=passwords; this.inputs=inputs; this.auth=auth; this.jdbc=jdbc; this.mapper=mapper;
    }
    @Transactional
    public MemberResponse bootstrap(String rawEmail, String rawName, String password) {
        String email = auth.normalizeEmail(rawEmail);
        String name = inputs.name(rawName); inputs.password(password, true);
        lock();
        if (members.countByRole(Member.Role.ADMIN) != 0 || members.findByEmail(email).isPresent())
            throw conflict("최초 운영자 생성 조건을 충족하지 않습니다.");
        var member = members.saveAndFlush(Member.create(email, name, passwords.encode(password), Member.Role.ADMIN, Instant.now()));
        audit(null, "ADMIN_BOOTSTRAPPED", member, Map.of("role", "ADMIN", "securityVersion", 0));
        return MemberResponse.from(member);
    }
    @Transactional
    public void changeRole(String operatorEmail, String operatorPassword, String targetEmail, Member.Role next) {
        inputs.password(operatorPassword, false);
        String actorEmail = auth.normalizeEmail(operatorEmail);
        String email = auth.normalizeEmail(targetEmail);
        if (next == null) throw conflict("변경할 권한을 확인해 주세요.");
        lock();
        // 전역 잠금을 획득한 뒤 현재 권한으로 인증한다. 클라이언트가 보낸 작업자 ID는 받지 않는다.
        Member actor = auth.authenticate(actorEmail, operatorPassword);
        if (actor.getRole() != Member.Role.ADMIN)
            throw new AuthFailure(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "운영자 권한이 필요합니다.");
        var found = members.findByEmail(email).orElseThrow(() -> conflict("대상 계정을 확인해 주세요."));
        var member = members.lockById(found.getId()).orElseThrow(() -> conflict("대상 계정을 확인해 주세요."));
        if (member.getRole() == next) return;
        if (member.getRole() == Member.Role.ADMIN && next == Member.Role.USER && members.countByRole(Member.Role.ADMIN) <= 1)
            throw conflict("마지막 운영자의 권한을 회수할 수 없습니다.");
        var previous = member.getRole();
        member.changeRole(next, Instant.now());
        members.flush();
        audit(actor.getId(), "ROLE_CHANGED", member,
                Map.of("previousRole", previous.name(), "role", next.name(), "securityVersion", member.getSecurityVersion()));
    }
    private void lock() {
        jdbc.execute("set local lock_timeout = '5s'");
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (PreparedStatement statement = connection.prepareStatement("select pg_advisory_xact_lock(?)")) {
                statement.setLong(1, ADMIN_LOCK);
                try (var result = statement.executeQuery()) { result.next(); }
            }
            return null;
        });
    }
    private void audit(Long actor, String action, Member member, Map<String, Object> changes) {
        jdbc.update("insert into audit_logs(actor_id,actor_type,action,resource_type,resource_id,changes) values (?,?,?,?,?,?::jsonb)",
                actor, actor == null ? "SYSTEM" : "MEMBER", action, "MEMBER", member.getId(), mapper.writeValueAsString(changes));
    }
    private static AuthFailure conflict(String message) { return new AuthFailure(HttpStatus.CONFLICT, "ACCOUNT_ADMIN_CONFLICT", message); }
}
