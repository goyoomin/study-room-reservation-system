package com.studyroom.common.security;

import com.studyroom.auth.*;
import com.studyroom.common.error.ProblemWriter;
import com.studyroom.member.MemberRepository;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.*;
import tools.jackson.databind.ObjectMapper;

@Configuration(proxyBeanMethods = false)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class BootstrapSecurityConfiguration {
    @Bean HttpSessionSecurityContextRepository securityContexts() { return new HttpSessionSecurityContextRepository(); }
    @Bean HttpSessionCsrfTokenRepository csrfTokens() { return new HttpSessionCsrfTokenRepository(); }

    @Bean SecurityFilterChain securityFilterChain(HttpSecurity http, ObjectMapper mapper,
            HttpSessionSecurityContextRepository contexts, HttpSessionCsrfTokenRepository csrf,
            MemberRepository members, SessionCookies cookies) throws Exception {
        return http
                .securityContext(context -> context.securityContextRepository(contexts).requireExplicitSave(true))
                .csrf(config -> config.csrfTokenRepository(csrf))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .addFilterAfter(new SessionVersionFilter(members, mapper, cookies), SecurityContextHolderFilter.class)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.GET, "/api/v1/ops/health", "/api/v1/auth/csrf",
                                "/api/v1/rooms", "/api/v1/rooms/{roomId}", "/api/v1/rooms/{roomId}/availability").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/signup", "/api/v1/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/auth/me").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/v1/auth/logout").authenticated()
                        .requestMatchers("/api/v1/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/v1/reservations", "/api/v1/reservations/**").hasAnyRole("USER", "ADMIN")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((req, res, error) -> ProblemWriter.write(mapper, req, res,
                                HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED", "로그인이 필요합니다.", List.of(), 0))
                        .accessDeniedHandler((req, res, error) -> ProblemWriter.write(mapper, req, res,
                                HttpStatus.FORBIDDEN, error instanceof CsrfException ? "CSRF_INVALID" : "ACCESS_DENIED",
                                error instanceof CsrfException ? "요청 보안 검증에 실패했습니다." : "접근 권한이 없습니다.", List.of(), 0)))
                .build();
    }
}
