package com.epam_final_project.common.security;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.Instant;
import java.util.Date;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Which tokens the filter accepts, per mode, and the revocation hook. */
class JwtAuthenticationFilterTokenTypeTest {

    private static final String SECRET = "test-secret-key-for-testing-purposes-only-32-chars-min";
    private static final String WORKLOAD = "trainer-workload-service";

    private final JwtService jwtService = new JwtService(SECRET, 3_600_000L, 604_800_000L);
    private final GymUserDetails jane = new GymUserDetails("jane", "pw", UserType.TRAINER, true);
    private final UserDetailsService userDetailsService = username -> {
        if (username.equals("jane")) {
            return jane;
        }
        if (username.equals("trainer-workload-service")) {
            return new GymUserDetails(username, "pw", UserType.TRAINEE, true);
        }
        throw new UsernameNotFoundException(username);
    };
    private FilterChain chain;

    @BeforeEach
    void setUp() {
        chain = mock(FilterChain.class);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Authentication run(JwtAuthenticationFilter filter, String token) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        request.addHeader("Authorization", "Bearer " + token);
        filter.doFilter(request, response, chain);
        verify(chain).doFilter(request, response);
        return SecurityContextHolder.getContext().getAuthentication();
    }

    @Test
    void userMode_shouldAcceptAccessToken() throws Exception {
        Authentication auth = run(new JwtAuthenticationFilter(jwtService, userDetailsService), jwtService.generateToken(jane));

        assertNotNull(auth);
        assertEquals("jane", auth.getName());
        assertTrue(auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_TRAINER")));
    }

    @Test
    void userMode_shouldRejectRefreshToken() throws Exception {
        assertNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService), jwtService.generateRefreshToken(jane)));
    }

    @Test
    void userMode_shouldRejectServiceToken() throws Exception {
        assertNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService),
                jwtService.generateServiceToken("trainer-workload-service")));
    }

    @Test
    void userMode_shouldLeaveRequestUnauthenticated_whenUserNoLongerExists() throws Exception {
        String token = jwtService.generateToken(new GymUserDetails("deleted.user", "pw", UserType.TRAINEE, true));

        assertNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService), token));
    }

    @Test
    void serviceMode_shouldAcceptOnlyServiceTokens() throws Exception {
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userDetailsService, WORKLOAD);

        assertNull(run(filter, jwtService.generateToken(jane)));
        SecurityContextHolder.clearContext();
        chain = mock(FilterChain.class);
        assertNotNull(run(filter, jwtService.generateServiceToken(WORKLOAD)));
    }

    @Test
    void serviceMode_shouldRejectServiceTokenForAnotherAudience() throws Exception {
        JwtAuthenticationFilter filter = new JwtAuthenticationFilter(jwtService, userDetailsService, WORKLOAD);

        assertNull(run(filter, jwtService.generateServiceToken("billing-service")));
    }

    @Test
    void serviceMode_shouldRejectServiceTokenWithoutAudience() throws Exception {
        String legacyToken = Jwts.builder()
                .subject(WORKLOAD)
                .claim("service", true)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.hmacShaKeyFor(SECRET.getBytes()), Jwts.SIG.HS256)
                .compact();

        assertNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService, WORKLOAD), legacyToken));
    }

    @Test
    void serviceMode_shouldRejectExpiredServiceToken() throws Exception {
        JwtService expiredMinter = new JwtService(SECRET, 3_600_000L, 604_800_000L, -1_000L);

        assertNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService, WORKLOAD),
                expiredMinter.generateServiceToken(WORKLOAD)));
    }

    @Test
    void serviceMode_shouldRequireAudience() {
        assertThrows(IllegalArgumentException.class,
                () -> new JwtAuthenticationFilter(jwtService, userDetailsService, " "));
    }

    @Test
    void shouldRejectToken_whenRevocationCheckerSaysRevoked() throws Exception {
        String token = jwtService.generateToken(jane);
        AtomicReference<String> seenId = new AtomicReference<>();
        AtomicReference<Instant> seenIat = new AtomicReference<>();
        AccessTokenRevocationChecker checker = (id, username, issuedAt) -> {
            seenId.set(id);
            seenIat.set(issuedAt);
            return true;
        };

        assertNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService, checker), token));
        assertEquals(jwtService.extractTokenId(token), seenId.get());
        assertEquals(jwtService.extractIssuedAt(token), seenIat.get());
    }

    @Test
    void shouldAcceptToken_whenRevocationCheckerSaysValid() throws Exception {
        AccessTokenRevocationChecker checker = (id, username, issuedAt) -> false;

        assertNotNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService, checker), jwtService.generateToken(jane)));
    }

    @Test
    void shouldKeepExistingAuthentication() throws Exception {
        Authentication existing = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken("other", null, java.util.List.of());
        SecurityContextHolder.getContext().setAuthentication(existing);

        assertSame(existing, run(new JwtAuthenticationFilter(jwtService, userDetailsService), jwtService.generateToken(jane)));
    }

    @Test
    void shouldIgnoreForgedToken() throws Exception {
        JwtService otherKey = new JwtService("a-completely-different-secret-key-of-32-plus-chars", 3_600_000L, 604_800_000L);

        assertNull(run(new JwtAuthenticationFilter(jwtService, userDetailsService), otherKey.generateToken(jane)));
    }
}
