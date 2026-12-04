package com.studyroom;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class BootstrapTest {
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer(
            "postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");

    static { POSTGRES.start(); }

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        properties.add("spring.datasource.username", POSTGRES::getUsername);
        properties.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @LocalServerPort int port;
    @Autowired ApplicationContext context;
    final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @AfterAll
    static void cleanup() { POSTGRES.stop(); }

    @Test
    void healthIsPublicAndDoesNotExposeConnectionDetails() throws Exception {
        var response = send("GET", "/api/v1/ops/health");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(JsonPath.<String>read(response.body(), "$.status")).isEqualTo("UP");
        assertThat(response.body()).doesNotContain("jdbc:", "components", "password");
    }

    @Test
    void unimplementedApiReturnsAuthenticationProblemWithoutLoginRedirect() throws Exception {
        var response = send("GET", "/api/v1/reservations/me?private=not-for-errors");
        assertProblem(response, 401, "AUTHENTICATION_REQUIRED");
        assertThat(JsonPath.<String>read(response.body(), "$.instance"))
                .isEqualTo("/api/v1/reservations/me");
        assertThat(response.headers().firstValue("Location")).isEmpty();
        assertThat(response.headers().firstValue("WWW-Authenticate")).isEmpty();
    }

    @Test
    void mutationWithoutCsrfTokenIsRejected() throws Exception {
        assertProblem(send("POST", "/api/v1/reservations"), 403, "CSRF_INVALID");
    }

    @Test
    void sensitiveOperationalAndDocumentationPathsAreNotPublic() throws Exception {
        for (String path : new String[]{"/api/v1/ops/env", "/api/v1/ops/health/db", "/v3/api-docs", "/swagger-ui/index.html"}) {
            assertThat(send("GET", path).statusCode()).isEqualTo(401);
        }
    }

    @Test
    void defaultDevelopmentUserIsNotCreated() {
        assertThat(context.getBeansOfType(UserDetailsService.class)).isEmpty();
    }

    @Test
    @Order(Integer.MAX_VALUE)
    void unavailableDatabaseDoesNotReportHealthy() throws Exception {
        POSTGRES.stop();
        var response = send("GET", "/api/v1/ops/health");
        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(JsonPath.<String>read(response.body(), "$.status")).isEqualTo("DOWN");
        assertThat(response.body()).doesNotContain("jdbc:", "exception", "password");
    }

    private HttpResponse<String> send(String method, String path) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15)).header("Accept", "application/json")
                .method(method, HttpRequest.BodyPublishers.noBody()).build();
        return http.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private void assertProblem(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElse(""))
                .startsWith("application/problem+json");
        assertThat(JsonPath.<String>read(response.body(), "$.code")).isEqualTo(code);
        assertThat(JsonPath.<String>read(response.body(), "$.traceId")).isNotBlank();
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
    }
}
