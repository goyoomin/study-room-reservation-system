package com.studyroom.auth;

import org.springframework.context.annotation.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration(proxyBeanMethods = false)
public class PasswordConfiguration {
    @Bean LoginAttemptLimiter loginAttemptLimiter(
            @org.springframework.beans.factory.annotation.Value("${studyroom.auth.limiter-capacity:10000}") int capacity) {
        return new LoginAttemptLimiter(java.time.Clock.systemUTC(), capacity);
    }
    @Bean PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }
}
