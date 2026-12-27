package com.studyroom.auth;

import static org.assertj.core.api.Assertions.*;
import com.studyroom.member.Member;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.*;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class AccountAdminTest {
    static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    static { DB.start(); }
    @DynamicPropertySource static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", DB::getJdbcUrl); r.add("spring.datasource.username", DB::getUsername); r.add("spring.datasource.password", DB::getPassword);
    }
    @AfterAll static void stop() { DB.stop(); }
    @Autowired AccountAdminService admin;
    @Autowired AuthService auth;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    static final String PASSWORD = "Test-admin-pass-2026!";
    @BeforeEach void clean() { jdbc.execute("truncate table members, audit_logs restart identity cascade"); }
    void signup(String email) { auth.signup(new AuthInputs.Signup("가상회원", email, PASSWORD, PASSWORD)); }

    @Test void bootstrapIsExplicitOneTimeAndRecordsSystemAudit() {
        assertThat(jdbc.queryForObject("select count(*) from members", Long.class)).isZero();
        var created = admin.bootstrap("first@example.test", "최초운영자", PASSWORD);
        assertThat(created.role()).isEqualTo(Member.Role.ADMIN);
        assertThatThrownBy(() -> admin.bootstrap("second@example.test", "다른운영자", PASSWORD)).isInstanceOf(AuthFailure.class);
        assertThat(jdbc.queryForObject("select count(*) from members", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select actor_type from audit_logs", String.class)).isEqualTo("SYSTEM");
        assertThat(jdbc.queryForObject("select changes::text from audit_logs", String.class)).doesNotContain(PASSWORD, "email", "password");
    }
    @Test void bootstrapAppliesNewPolicyWithoutCreatingWeakAccountOrAudit() {
        assertThatThrownBy(() -> admin.bootstrap("weak@example.test", "가상운영자", "abcdefghijkl"))
                .isInstanceOf(AuthFailure.class);
        assertThat(jdbc.queryForObject("select count(*) from members", Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from audit_logs", Long.class)).isZero();
        var created = admin.bootstrap("short@example.test", "가상운영자", "Abcdef12");
        assertThat(created.role()).isEqualTo(Member.Role.ADMIN);
        assertThat(jdbc.queryForObject("select count(*) from members", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from audit_logs", Long.class)).isEqualTo(1L);
    }
    @Test void existingLowComplexityAdminCanAuthenticateRoleChange() {
        String legacy = "legacy-lowercase-password";
        jdbc.update("insert into members(email,password_hash,name,role) values (?,?,?,?)",
                "legacy@example.test", encoder.encode(legacy), "기존가상운영자", "ADMIN");
        signup("target@example.test");
        admin.changeRole("legacy@example.test", legacy, "target@example.test", Member.Role.ADMIN);
        assertThat(jdbc.queryForObject("select role from members where email='target@example.test'", String.class)).isEqualTo("ADMIN");
        assertThat(jdbc.queryForObject("select count(*) from members where role='ADMIN'", Long.class)).isEqualTo(2L);
    }
    @Test void bootstrapDoesNotPromoteAnExistingUser() {
        signup("existing@example.test");
        assertThatThrownBy(() -> admin.bootstrap("existing@example.test", "운영자", PASSWORD)).isInstanceOf(AuthFailure.class);
        assertThat(jdbc.queryForObject("select role from members", String.class)).isEqualTo("USER");
        assertThat(jdbc.queryForObject("select count(*) from audit_logs", Long.class)).isZero();
    }
    @Test void roleCommandRequiresAuthenticatedAdminAndProtectsLastAdmin() {
        admin.bootstrap("first@example.test", "최초운영자", PASSWORD); signup("user@example.test");
        assertThatThrownBy(() -> admin.changeRole("user@example.test", PASSWORD, "first@example.test", Member.Role.USER)).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> admin.changeRole("first@example.test", "wrong-password", "user@example.test", Member.Role.ADMIN)).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> admin.changeRole("first@example.test", PASSWORD, "first@example.test", Member.Role.USER)).isInstanceOf(AuthFailure.class);
        admin.changeRole("first@example.test", PASSWORD, "user@example.test", Member.Role.ADMIN);
        assertThat(jdbc.queryForObject("select security_version from members where email='user@example.test'", Long.class)).isEqualTo(1L);
        admin.changeRole("first@example.test", PASSWORD, "user@example.test", Member.Role.ADMIN);
        assertThat(jdbc.queryForObject("select count(*) from audit_logs", Long.class)).isEqualTo(2L); // 같은권한은 변경아님
        admin.changeRole("user@example.test", PASSWORD, "first@example.test", Member.Role.USER);
        assertThat(jdbc.queryForObject("select count(*) from members where role='ADMIN'", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from audit_logs where actor_type='MEMBER'", Long.class)).isEqualTo(2L);
    }
    @Test void concurrentDemotionCannotRemoveBothAdmins() throws Exception {
        admin.bootstrap("first@example.test", "최초운영자", PASSWORD); signup("second@example.test");
        admin.changeRole("first@example.test", PASSWORD, "second@example.test", Member.Role.ADMIN);
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> a=() -> { gate.await(); try { admin.changeRole("first@example.test", PASSWORD, "first@example.test", Member.Role.USER); return true; } catch (AuthFailure e) { return false; } };
            Callable<Boolean> b=() -> { gate.await(); try { admin.changeRole("second@example.test", PASSWORD, "second@example.test", Member.Role.USER); return true; } catch (AuthFailure e) { return false; } };
            var x=pool.submit(a); var y=pool.submit(b); gate.countDown();
            assertThat(java.util.List.of(x.get(), y.get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(jdbc.queryForObject("select count(*) from members where role='ADMIN'", Long.class)).isEqualTo(1L);
    }
    @Test void concurrentBootstrapCreatesOnlyOneAdmin() throws Exception {
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            java.util.function.Function<String, Callable<Boolean>> work = email -> () -> {
                gate.await();
                try { admin.bootstrap(email, "가상운영자", PASSWORD); return true; }
                catch (AuthFailure e) { return false; }
            };
            var a=pool.submit(work.apply("first@example.test")); var b=pool.submit(work.apply("second@example.test"));
            gate.countDown();
            assertThat(java.util.List.of(a.get(), b.get())).containsExactlyInAnyOrder(true, false);
        }
        assertThat(jdbc.queryForObject("select count(*) from members where role='ADMIN'", Long.class)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from audit_logs", Long.class)).isEqualTo(1L);
    }
    @Test void auditFailureRollsBackRoleAndSecurityVersion() {
        admin.bootstrap("first@example.test", "최초운영자", PASSWORD); signup("user@example.test");
        jdbc.execute("alter table audit_logs add constraint test_audit_reject check (action <> 'ROLE_CHANGED')");
        try {
            assertThatThrownBy(() -> admin.changeRole("first@example.test", PASSWORD, "user@example.test", Member.Role.ADMIN)).isInstanceOf(RuntimeException.class);
            assertThat(jdbc.queryForObject("select role from members where email='user@example.test'", String.class)).isEqualTo("USER");
            assertThat(jdbc.queryForObject("select security_version from members where email='user@example.test'", Long.class)).isZero();
        } finally { jdbc.execute("alter table audit_logs drop constraint test_audit_reject"); }
    }
}
