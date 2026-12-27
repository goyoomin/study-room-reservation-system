package com.studyroom.auth;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jayway.jsonpath.JsonPath;
import com.studyroom.member.Member;
import com.studyroom.member.MemberRepository;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockMakers;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

/** DB 경계만 대체하고 실제 필터·ProblemWriter·보안 세션의 결과를 검사한다. */
class SessionVersionFilterTest {
    private static final String PATH = "/api/v1/admin/reservations";
    private final MemberRepository members = mock(MemberRepository.class,
            withSettings().mockMaker(MockMakers.PROXY));
    private final SessionVersionFilter filter = new SessionVersionFilter(members,
            JsonMapper.builder().build(), new SessionCookies(false));
    private final MockHttpSession session = new MockHttpSession();
    private final AtomicInteger reached = new AtomicInteger();
    private UsernamePasswordAuthenticationToken authentication;

    @BeforeEach void authenticatedAdmin() {
        authentication = new UsernamePasswordAuthenticationToken(
                new SessionMember(1L, Member.Role.ADMIN, 0L), null,
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    @AfterEach void clearContext() { SecurityContextHolder.clearContext(); }

    static Stream<RuntimeException> databaseFailures() {
        return Stream.of(new DataAccessResourceFailureException("가상 DB 조회 실패"),
                new CannotCreateTransactionException("가상 DB 연결 획득 실패"));
    }

    @ParameterizedTest @MethodSource("databaseFailures")
    void databaseFailureIsSafe503AndPreservesSessionWithoutReachingEndpoint(RuntimeException failure) throws Exception {
        when(members.findById(1L)).thenThrow(failure);
        var response = new MockHttpServletResponse();
        assertThatCode(() -> invoke(response)).doesNotThrowAnyException();
        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(JsonPath.<List<String>>read(response.getContentAsString(), "$..code"))
                .containsExactly("SERVICE_TEMPORARILY_UNAVAILABLE");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("Set-Cookie")).isNull();
        assertThat(response.getContentAsString()).doesNotContain("가상 DB", "SQLException", "password");
        assertThat(session.isInvalid()).isFalse();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isSameAs(authentication);
        assertThat(reached.get()).isZero();
    }

    @Test void sameSessionCanReachEndpointAfterConnectionRecovery() throws Exception {
        var member = persistedMember(Member.Role.ADMIN);
        when(members.findById(1L)).thenThrow(new CannotCreateTransactionException("가상 DB 연결 획득 실패"))
                .thenReturn(Optional.of(member));
        var unavailable = new MockHttpServletResponse();
        assertThatCode(() -> invoke(unavailable)).doesNotThrowAnyException();
        assertThat(unavailable.getStatus()).isEqualTo(503);
        assertThat(reached.get()).isZero();
        var recovered = new MockHttpServletResponse();
        invoke(recovered);
        assertThat(recovered.getStatus()).isEqualTo(204);
        assertThat(reached.get()).isEqualTo(1);
        assertThat(session.isInvalid()).isFalse();
    }

    @Test void confirmedRoleChangeStillClearsSessionAndReturns401() throws Exception {
        when(members.findById(1L)).thenReturn(Optional.of(persistedMember(Member.Role.USER)));
        var response = new MockHttpServletResponse();
        invoke(response);
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(JsonPath.<List<String>>read(response.getContentAsString(), "$..code"))
                .containsExactly("AUTHENTICATION_REQUIRED");
        assertThat(session.isInvalid()).isTrue();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(response.getHeader("Set-Cookie")).contains("JSESSIONID=", "Max-Age=0");
        assertThat(reached.get()).isZero();
    }

    @Test void anonymousRequestDoesNotDependOnMemberDatabase() throws Exception {
        SecurityContextHolder.clearContext();
        when(members.findById(anyLong())).thenThrow(new CannotCreateTransactionException("가상 DB 연결 획득 실패"));
        var response = new MockHttpServletResponse();
        invoke(response);
        assertThat(response.getStatus()).isEqualTo(204);
        assertThat(reached.get()).isEqualTo(1);
    }

    @Test void programmingFailureIsNotDisguisedAsTemporaryDatabaseFailure() {
        when(members.findById(1L)).thenThrow(new IllegalStateException("가상 프로그램 오류"));
        assertThatThrownBy(() -> invoke(new MockHttpServletResponse())).isInstanceOf(IllegalStateException.class);
        assertThat(session.isInvalid()).isFalse();
        assertThat(reached.get()).isZero();
    }

    private void invoke(MockHttpServletResponse response) throws Exception {
        var request = new MockHttpServletRequest("GET", PATH);
        request.setSession(session);
        filter.doFilter(request, response, (req, res) -> {
            reached.incrementAndGet();
            ((jakarta.servlet.http.HttpServletResponse) res).setStatus(204);
        });
    }

    private static Member persistedMember(Member.Role role) {
        var member = Member.create("fake@example.test", "가상 회원", "fake-hash", role, Instant.EPOCH);
        ReflectionTestUtils.setField(member, "id", 1L);
        return member;
    }
}
