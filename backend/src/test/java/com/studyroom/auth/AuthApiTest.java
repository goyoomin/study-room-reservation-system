package com.studyroom.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.*;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class AuthApiTest {
    static final PostgreSQLContainer DB = new PostgreSQLContainer("postgres@sha256:97fb53376be3e4fb1a8a61421daa69dcc3bf2fa39bda3259f5245f9a455af1a9");
    static { DB.start(); }
    @DynamicPropertySource static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", DB::getJdbcUrl);
        r.add("spring.datasource.username", DB::getUsername);
        r.add("spring.datasource.password", DB::getPassword);
    }
    @AfterAll static void stop() { DB.stop(); }
    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired org.springframework.security.crypto.password.PasswordEncoder encoder;
    final JsonMapper json = JsonMapper.builder().build();
    final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    final HttpClient client = HttpClient.newBuilder().cookieHandler(cookies).build();
    String csrf;
    final String email = "auth-" + UUID.randomUUID() + "@example.test";
    final String password = "Test-only-pass-2026!";

    @Test void securityProblemIncludesRequiredFieldsWithoutQueryString() throws Exception {
        var response = call("GET", "me?probe=contract-check", null, false);
        assertCode(response, 401, "AUTHENTICATION_REQUIRED");
        assertThat(response.body()).doesNotContain("probe=", "contract-check");
    }

    @Test void signupLoginAndLogoutUseRealSessionAndRotateCsrf() throws Exception {
        assertCode(call("GET", "me", null, false), 401, "AUTHENTICATION_REQUIRED");
        assertCode(call("POST", "signup", signup(email), false), 403, "CSRF_INVALID");
        token();
        String anonymousId = sessionId();
        var sessionCookie = cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("JSESSIONID")).findFirst().orElseThrow();
        assertThat(sessionCookie.isHttpOnly()).isTrue();
        var created = call("POST", "signup", signup("\t" + email.toUpperCase() + "\u3000"), true);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(value(created, "$.id")).matches("[1-9][0-9]*");
        assertThat(value(created, "$.email")).isEqualTo(email);
        assertThat(value(created, "$.role")).isEqualTo("USER");
        assertThat(created.body()).doesNotContain("password", "securityVersion", "session");
        assertCode(call("GET", "me", null, false), 401, "AUTHENTICATION_REQUIRED");
        assertThat(jdbc.queryForObject("select password_hash from members where email=?", String.class, email))
                .startsWith("$2").isNotEqualTo(password);
        var logged = call("POST", "login", Map.of("email", email, "password", password), true);
        assertThat(logged.statusCode()).isEqualTo(200);
        assertThat(sessionId()).isNotEqualTo(anonymousId);
        assertThat(call("GET", "me", null, false).statusCode()).isEqualTo(200);
        assertCode(call("POST", "logout", null, true), 403, "CSRF_INVALID");
        token();
        String oldId = sessionId();
        var logout = call("POST", "logout", null, true);
        assertThat(logout.statusCode()).isEqualTo(204);
        assertThat(logout.body()).isEmpty();
        assertThat(logout.headers().allValues("Set-Cookie").toString()).contains("Max-Age=0");
        var oldRequest = HttpRequest.newBuilder(URI.create(base() + "me"))
                .header("Cookie", "JSESSIONID=" + oldId).GET().build();
        assertThat(HttpClient.newHttpClient().send(oldRequest, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
        token();
        assertCode(call("POST", "logout", null, true), 401, "AUTHENTICATION_REQUIRED");
    }

    @Test void rejectsUnknownFieldsAndInvalidSignupWithoutLeakingPasswords() throws Exception {
        token();
        var request = new java.util.HashMap<>(signup(email));
        request.put("role", "ADMIN");
        assertCode(call("POST", "signup", request, true), 400, "VALIDATION_ERROR");
        request.remove("role");
        for (String bad : new String[]{"short", "가".repeat(25), "😀".repeat(19)}) {
            request.put("password", bad); request.put("passwordConfirmation", bad);
            assertCode(call("POST", "signup", request, true), 400, "VALIDATION_ERROR");
        }
        request.put("password", password); request.put("passwordConfirmation", "different-value");
        assertCode(call("POST", "signup", request, true), 400, "VALIDATION_ERROR");
        request.put("passwordConfirmation", password);
        request.put("name", "\t\u3000");
        assertCode(call("POST", "signup", request, true), 400, "VALIDATION_ERROR");
        assertThat(jdbc.queryForObject("select count(*) from members where email=?", Long.class, email)).isZero();
    }

    @Test void canonicalEmailDuplicateIsConflictAndNameIsTrimmed(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        token();
        var request = new java.util.HashMap<>(signup(email));
        request.put("name", "\t테스트회원\u3000");
        var created = call("POST", "signup", request, true);
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(value(created, "$.name")).isEqualTo("테스트회원");
        assertCode(call("POST", "signup", signup("\u00a0" + email.toUpperCase() + "\t"), true), 409, "EMAIL_ALREADY_EXISTS");
        assertThat(jdbc.queryForObject("select count(*) from members where email=?", Long.class, email)).isEqualTo(1L);
        assertThat(output.getAll()).doesNotContain(email, password);
    }

    @Test void unicodeEmailUsesDatabaseCaseNormalization() throws Exception {
        token();
        String raw = "İ" + email;
        String expected = jdbc.queryForObject("select lower(studyroom_trim_whitespace(?))", String.class, raw);
        var response = call("POST", "signup", signup(raw), true);
        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(value(response, "$.email")).isEqualTo(expected);
        assertCode(call("POST", "signup", signup(expected), true), 409, "EMAIL_ALREADY_EXISTS");
    }
    @Test void signupPreservesPasswordWhitespaceAndAcceptsByteBoundary() throws Exception {
        token();
        var request = new java.util.HashMap<>(signup(email));
        String raw = " " + "가".repeat(22) + "Aa1!!"; // 정확히72바이트·3종류 이상, 경계공백도 비밀번호 일부
        request.put("password", raw + "a"); request.put("passwordConfirmation", raw + "a");
        var over = call("POST", "signup", request, true);
        assertCode(over, 400, "VALIDATION_ERROR");
        assertThat(over.body()).doesNotContain(raw + "a");
        request.put("password", raw); request.put("passwordConfirmation", raw);
        assertThat(call("POST", "signup", request, true).statusCode()).isEqualTo(201);
        assertCode(call("POST", "login", Map.of("email", email, "password", raw.strip()), true), 401, "INVALID_CREDENTIALS");
        assertThat(call("POST", "login", Map.of("email", email, "password", raw), true).statusCode()).isEqualTo(200);
    }

    @Test void signupAcceptsEightCharactersAndRejectsLongWeakPasswords() throws Exception {
        token();
        for (String weak : new String[]{"abcdefghijkl", "Abcdefghijkl", "abcdef123456"}) {
            var bad = call("POST", "signup", Map.of("name", "가상회원", "email", email,
                    "password", weak, "passwordConfirmation", weak), true);
            assertCode(bad, 400, "VALIDATION_ERROR");
            assertThat(bad.body()).doesNotContain(weak);
        }
        assertThat(jdbc.queryForObject("select count(*) from members where email=?", Long.class, email)).isZero();
        String shortValid = "Abcdef12";
        var good = call("POST", "signup", Map.of("name", "가상회원", "email", email,
                "password", shortValid, "passwordConfirmation", shortValid), true);
        assertThat(good.statusCode()).isEqualTo(201);
        assertThat(good.body()).doesNotContain(shortValid, "password");
        assertThat(jdbc.queryForObject("select password_hash from members where email=?", String.class, email))
                .startsWith("$2").isNotEqualTo(shortValid);
        assertThat(call("POST", "login", Map.of("email", email, "password", shortValid), true).statusCode()).isEqualTo(200);
        assertThat(value(call("GET", "me", null, false), "$.email")).isEqualTo(email);
    }

    @Test void existingLowComplexityHashCanStillLogIn() throws Exception {
        String legacy = "legacy-lowercase-password";
        jdbc.update("insert into members(email,password_hash,name,role) values (?,?,?,?)",
                email, encoder.encode(legacy), "기존가상회원", "USER");
        token();
        var response = call("POST", "login", Map.of("email", email, "password", legacy), true);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).doesNotContain(legacy, "password_hash");
        assertThat(value(call("GET", "me", null, false), "$.email")).isEqualTo(email);
    }

    @Test void failuresAreUniformAndSixthAttemptIsRateLimited() throws Exception {
        token();
        assertThat(call("POST", "signup", signup(email), true).statusCode()).isEqualTo(201);
        var first = call("POST", "login", Map.of("email", email, "password", "incorrect-pass"), true);
        var absent = call("POST", "login", Map.of("email", "absent-" + email, "password", "incorrect-pass"), true);
        assertCode(first, 401, "INVALID_CREDENTIALS"); assertCode(absent, 401, "INVALID_CREDENTIALS");
        assertThat(value(first, "$.message")).isEqualTo(value(absent, "$.message"));
        for (int i=1; i<5; i++) assertCode(call("POST", "login", Map.of("email", "\t" + email.toUpperCase(), "password", "incorrect-pass"), true), 401, "INVALID_CREDENTIALS");
        // 외부에서 임의로 보낸 X-Forwarded-For가 실패 제한 키를 바꾸지 못한다.
        var forged = HttpRequest.newBuilder(URI.create(base() + "login"))
                .header("Content-Type", "application/json").header("X-CSRF-TOKEN", csrf)
                .header("X-Forwarded-For", "192.0.2.5")
                .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(Map.of("email", email, "password", password)))).build();
        var limited = client.send(forged, HttpResponse.BodyHandlers.ofString());
        assertCode(limited, 429, "RATE_LIMIT_EXCEEDED");
        assertThat(Long.parseLong(limited.headers().firstValue("Retry-After").orElseThrow())).isBetween(1L, 300L);
    }

    @Test void userCannotCallAdminAndVersionChangeRevokesSessionBeforeCsrf() throws Exception {
        token();
        assertThat(call("POST", "signup", signup(email), true).statusCode()).isEqualTo(201);
        assertThat(call("POST", "login", Map.of("email", email, "password", password), true).statusCode()).isEqualTo(200);
        var uri = URI.create("http://127.0.0.1:" + port + "/api/v1/admin/rooms");
        var admin = client.send(HttpRequest.newBuilder(uri).GET().build(), HttpResponse.BodyHandlers.ofString());
        assertCode(admin, 403, "ACCESS_DENIED");
        jdbc.update("update members set role='ADMIN',security_version=security_version+1 where email=?", email);
        assertCode(call("POST", "logout", null, false), 401, "AUTHENTICATION_REQUIRED");
        assertCode(call("GET", "me", null, false), 401, "AUTHENTICATION_REQUIRED");
        token();
        assertThat(call("POST", "login", Map.of("email", email, "password", password), true).statusCode()).isEqualTo(200);
        assertThat(value(call("GET", "me", null, false), "$.role")).isEqualTo("ADMIN");
    }

    @Test void concurrentSignupStoresOneMember() throws Exception {
        token();
        var gate = new java.util.concurrent.CountDownLatch(1);
        try (var workers = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            java.util.concurrent.Callable<Integer> work = () -> { gate.await(); return call("POST", "signup", signup(email), true).statusCode(); };
            var a = workers.submit(work); var b = workers.submit(work); gate.countDown();
            assertThat(java.util.List.of(a.get(), b.get())).containsExactlyInAnyOrder(201, 409);
        }
        assertThat(jdbc.queryForObject("select count(*) from members where email=?", Long.class, email)).isEqualTo(1L);
    }

    String base() { return "http://127.0.0.1:" + port + "/api/v1/auth/"; }
    Map<String, Object> signup(String address) {
        return Map.of("name", "테스트회원", "email", address, "password", password, "passwordConfirmation", password);
    }
    void token() throws Exception {
        var response = call("GET", "csrf", null, false);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(value(response, "$.headerName")).isEqualTo("X-CSRF-TOKEN");
        csrf = value(response, "$.token");
    }
    String sessionId() {
        return cookies.getCookieStore().getCookies().stream().filter(c -> c.getName().equals("JSESSIONID"))
                .filter(c -> !c.hasExpired()).findFirst().orElseThrow().getValue();
    }
    HttpResponse<String> call(String method, String path, Object body, boolean withCsrf) throws Exception {
        var b = HttpRequest.newBuilder(URI.create(base() + path)).timeout(java.time.Duration.ofSeconds(15))
                .header("Accept", "application/json").header("Content-Type", "application/json");
        if (withCsrf) b.header("X-CSRF-TOKEN", csrf);
        b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return client.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }
    String value(HttpResponse<String> response, String path) { return JsonPath.read(response.body(), path); }
    void assertCode(HttpResponse<String> response, int status, String code) {
        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.headers().firstValue("Content-Type").orElse("")).startsWith("application/problem+json");
        assertThat(value(response, "$.type")).isEqualTo("about:blank");
        assertThat(value(response, "$.title")).isEqualTo(org.springframework.http.HttpStatus.valueOf(status).getReasonPhrase());
        assertThat(JsonPath.<Integer>read(response.body(), "$.status")).isEqualTo(status);
        assertThat(value(response, "$.detail")).isNotBlank().isEqualTo(value(response, "$.message"));
        assertThat(value(response, "$.instance")).isEqualTo(response.request().uri().getPath());
        var fieldErrors = JsonPath.<java.util.List<java.util.Map<String, Object>>>read(response.body(), "$.fieldErrors");
        assertThat(fieldErrors).isNotNull();
        for (var field : fieldErrors) {
            assertThat(field).containsOnlyKeys("field", "message");
            assertThat((String) field.get("field")).isNotBlank();
            assertThat((String) field.get("message")).isNotBlank();
        }
        assertThat(value(response, "$.code")).isEqualTo(code);
        assertThat(value(response, "$.traceId")).isNotBlank();
        assertThat(response.headers().firstValue("Cache-Control").orElse("")).contains("no-store");
        assertThat(response.body()).doesNotContain("password_hash", "org.postgresql", "stackTrace", password);
    }
}
