package com.studyroom.auth;

import java.time.Clock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;

/** 단일 인스턴스용 고정 5분 실패 창. 다른 계정의 BCrypt 검증을 직렬화하지 않는다. */
public final class LoginAttemptLimiter {
    private record Key(String ip, String email) {}
    private static final class Entry {
        final ReentrantLock lock = new ReentrantLock();
        int borrowers;
        int failures;
        volatile long expiresAt;
    }
    private final Map<Key, Entry> entries = new HashMap<>();
    private final Clock clock;
    private final int capacity;
    public LoginAttemptLimiter(Clock clock, int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Invalid limiter capacity");
        this.clock = clock; this.capacity = capacity;
    }
    public <T> T execute(String ip, String email, Supplier<T> authenticate) {
        var key = new Key(ip, email);
        Entry entry;
        synchronized (entries) {
            entry = entries.get(key);
            if (entry == null) {
                long now = clock.millis();
                entries.entrySet().removeIf(e -> e.getValue().borrowers == 0 && e.getValue().expiresAt <= now);
                if (entries.size() >= capacity) throw limited(300);
                entry = new Entry(); entries.put(key, entry);
            }
            entry.borrowers++;
        }
        entry.lock.lock();
        try {
            long now = clock.millis();
            if (entry.expiresAt <= now) entry.failures = 0;
            if (entry.failures >= 5) throw limited(Math.max(1, (entry.expiresAt - now + 999) / 1000));
            try {
                T result = authenticate.get();
                entry.failures = 0; entry.expiresAt = 0;
                return result;
            } catch (AuthFailure error) {
                if (error.code().equals("INVALID_CREDENTIALS")) {
                    if (entry.failures == 0) entry.expiresAt = clock.millis() + 300_000;
                    entry.failures++;
                }
                throw error;
            }
        } finally {
            entry.lock.unlock();
            synchronized (entries) {
                entry.borrowers--;
                if (entry.borrowers == 0 && entry.expiresAt <= clock.millis()) entries.remove(key, entry);
            }
        }
    }
    private static AuthFailure limited(long retry) {
        return new AuthFailure(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED", "로그인 요청이 많습니다. 잠시 후 다시 시도해 주세요.", List.of(), retry);
    }
}
