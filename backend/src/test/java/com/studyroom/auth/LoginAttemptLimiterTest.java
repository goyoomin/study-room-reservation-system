package com.studyroom.auth;

import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class LoginAttemptLimiterTest {
    static class TestClock extends Clock {
        Instant now = Instant.parse("2026-12-07T00:00:00Z");
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }
    @Test void fixedWindowExpiresAndSuccessResetsFailures() {
        var clock = new TestClock(); var limit = new LoginAttemptLimiter(clock, 2);
        for (int i=0;i<5;i++) assertThatThrownBy(() -> limit.execute("ip", "a", () -> { throw AuthFailure.invalidCredentials(); })).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> limit.execute("ip", "a", () -> "ok")).isInstanceOfSatisfying(AuthFailure.class, e -> assertThat(e.code()).isEqualTo("RATE_LIMIT_EXCEEDED"));
        assertThat(limit.execute("other-ip", "a", () -> "ok")).isEqualTo("ok");
        clock.now = clock.now.plusSeconds(300);
        assertThat(limit.execute("ip", "a", () -> "ok")).isEqualTo("ok");
        for (int i=0;i<4;i++) assertThatThrownBy(() -> limit.execute("ip", "a", () -> { throw AuthFailure.invalidCredentials(); })).isInstanceOf(AuthFailure.class);
        assertThat(limit.execute("ip", "a", () -> "ok")).isEqualTo("ok");
    }
    @Test void boundedStorageRejectsNewKeysUntilExpiredEntriesCanBeReclaimed() {
        var clock = new TestClock(); var limit = new LoginAttemptLimiter(clock, 1);
        assertThatThrownBy(() -> limit.execute("ip", "a", () -> { throw AuthFailure.invalidCredentials(); })).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> limit.execute("ip", "b", () -> "ok")).isInstanceOfSatisfying(AuthFailure.class, e -> assertThat(e.status().value()).isEqualTo(429));
        clock.now = clock.now.plusSeconds(300);
        assertThat(limit.execute("ip", "b", () -> "ok")).isEqualTo("ok");
    }
    @Test void concurrentAttemptsForSameKeyOnlyVerifyFivePasswords() throws Exception {
        var limit = new LoginAttemptLimiter(Clock.systemUTC(), 100);
        var start = new CountDownLatch(1); var verified = new AtomicInteger();
        try (var pool = Executors.newFixedThreadPool(10)) {
            var jobs = new java.util.ArrayList<Future<?>>();
            for (int i=0;i<10;i++) jobs.add(pool.submit(() -> {
                start.await();
                try { limit.execute("ip", "a", () -> { verified.incrementAndGet(); throw AuthFailure.invalidCredentials(); }); }
                catch (AuthFailure e) { assertThat(e.status().value()).isIn(401, 429); }
                return null;
            }));
            start.countDown(); for (var job: jobs) job.get(5, TimeUnit.SECONDS);
        }
        assertThat(verified.get()).isEqualTo(5);
    }
    @Test void differentKeysAreNotSerializedBehindPasswordVerification() throws Exception {
        var limit = new LoginAttemptLimiter(Clock.systemUTC(), 100);
        var both = new CountDownLatch(2);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Callable<String> a = () -> limit.execute("ip", Thread.currentThread().getName(), () -> {
                both.countDown();
                try { if (!both.await(2, TimeUnit.SECONDS)) throw new AssertionError("다른 계정이 전역 잠금에 차단됨"); }
                catch (InterruptedException e) { throw new RuntimeException(e); }
                return "ok";
            });
            var x=pool.submit(a); var y=pool.submit(a);
            assertThat(x.get()).isEqualTo("ok"); assertThat(y.get()).isEqualTo("ok");
        }
    }
}
