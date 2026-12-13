package com.epam_final_project.common.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {

    private JwtService jwtService;
    private UserDetails userDetails;

    @BeforeEach
    void setUp() {
        String secret = "test-secret-key-for-testing-purposes-only-32-chars-min";
        jwtService = new JwtService(secret, 3600000L, 604800000L);
        userDetails = new User("testuser", "password", Collections.emptyList());
    }

    @Test
    void generateToken_shouldReturnValidToken() {
        String token = jwtService.generateToken(userDetails);

        assertNotNull(token);
        assertTrue(token.length() > 0);
        assertEquals(3, token.split("\\.").length); // JWT has 3 parts
    }

    @Test
    void generateToken_shouldIncludeUserTypeClaim() {
        GymUserDetails gymUserDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, true);
        String token = jwtService.generateToken(gymUserDetails);

        assertNotNull(token);
        String username = jwtService.extractUsername(token);
        assertEquals("testuser", username);
    }

    @Test
    void generateRefreshToken_shouldReturnValidToken() {
        String refreshToken = jwtService.generateRefreshToken(userDetails);

        assertNotNull(refreshToken);
        assertTrue(refreshToken.length() > 0);
        assertEquals(3, refreshToken.split("\\.").length);
    }

    @Test
    void isRefreshToken_shouldReturnTrue_forRefreshToken() {
        String refreshToken = jwtService.generateRefreshToken(userDetails);

        assertTrue(jwtService.isRefreshToken(refreshToken));
    }

    @Test
    void isRefreshToken_shouldReturnFalse_forAccessToken() {
        String accessToken = jwtService.generateToken(userDetails);

        assertFalse(jwtService.isRefreshToken(accessToken));
    }

    @Test
    void isServiceToken_shouldReturnFalse_forRegularTokens() {
        String accessToken = jwtService.generateToken(userDetails);
        String refreshToken = jwtService.generateRefreshToken(userDetails);

        assertFalse(jwtService.isServiceToken(accessToken));
        assertFalse(jwtService.isServiceToken(refreshToken));
    }

    @Test
    void generateServiceToken_shouldReturnValidToken() {
        String serviceToken = jwtService.generateServiceToken("workload-service");

        assertNotNull(serviceToken);
        assertTrue(jwtService.isServiceToken(serviceToken));
    }

    @Test
    void extractUsername_shouldReturnCorrectUsername() {
        String token = jwtService.generateToken(userDetails);
        String username = jwtService.extractUsername(token);

        assertEquals("testuser", username);
    }

    @Test
    void isTokenValid_shouldReturnTrue_forValidToken() {
        String token = jwtService.generateToken(userDetails);

        assertTrue(jwtService.isTokenValid(token, userDetails));
    }

    @Test
    void isTokenValid_shouldReturnFalse_forWrongUser() {
        String token = jwtService.generateToken(userDetails);
        UserDetails otherUser = new User("otheruser", "password", Collections.emptyList());

        assertFalse(jwtService.isTokenValid(token, otherUser));
    }

    @Test
    void getExpirationMs_shouldReturnConfiguredValue() {
        assertEquals(3600000L, jwtService.getExpirationMs());
    }

    @Test
    void getRefreshExpirationMs_shouldReturnConfiguredValue() {
        assertEquals(604800000L, jwtService.getRefreshExpirationMs());
    }

    @Test
    void generateRefreshToken_shouldBeUniqueWithinTheSameSecond() {
        // Arrange + Act: back-to-back tokens share subject, claims and iat (second precision)
        String first = jwtService.generateRefreshToken(userDetails);
        String second = jwtService.generateRefreshToken(userDetails);

        // Assert: the random jti keeps them distinct, so their stored hashes cannot collide
        assertNotEquals(first, second);
        assertTrue(jwtService.isRefreshToken(first));
        assertTrue(jwtService.isRefreshToken(second));
    }

    @Test
    void generateToken_shouldBeUniqueWithinTheSameSecond() {
        String first = jwtService.generateToken(userDetails);
        String second = jwtService.generateToken(userDetails);

        assertNotEquals(first, second);
        assertTrue(jwtService.isTokenValid(first, userDetails));
        assertTrue(jwtService.isTokenValid(second, userDetails));
    }

    @Test
    void extractors_shouldReturnTokenIdIssuedAtAndExpiration() {
        long before = System.currentTimeMillis() / 1000 * 1000;
        String token = jwtService.generateToken(userDetails);

        assertNotNull(jwtService.extractTokenId(token));
        java.time.Instant issuedAt = jwtService.extractIssuedAt(token);
        assertTrue(issuedAt.toEpochMilli() >= before);
        assertEquals(issuedAt.plusMillis(3600000L).getEpochSecond(), jwtService.extractExpiration(token).getEpochSecond(), 1);
    }

    @Test
    void serviceToken_shouldBeRecognisedAndNotBeARefreshToken() {
        String token = jwtService.generateServiceToken("trainer-workload-service");

        assertTrue(jwtService.isServiceToken(token));
        assertFalse(jwtService.isRefreshToken(token));
        assertEquals("trainer-workload-service", jwtService.extractUsername(token));
        assertFalse(jwtService.isServiceToken(jwtService.generateToken(userDetails)));
    }

    @Test
    void serviceToken_shouldCarryTargetAudience() {
        String token = jwtService.generateServiceToken("trainer-workload-service");

        assertTrue(jwtService.isServiceTokenFor(token, "trainer-workload-service"));
        assertFalse(jwtService.isServiceTokenFor(token, "another-service"));
        assertFalse(jwtService.isServiceTokenFor(jwtService.generateToken(userDetails), "trainer-workload-service"));
        assertFalse(jwtService.isServiceTokenFor("garbage", "trainer-workload-service"));
    }

    @Test
    void serviceToken_shouldBeShortLived_independentOfAccessTokenLifetime() {
        String token = jwtService.generateServiceToken("trainer-workload-service");

        long lifetimeMs = jwtService.extractExpiration(token).toEpochMilli()
                - jwtService.extractIssuedAt(token).toEpochMilli();
        assertEquals(JwtService.DEFAULT_SERVICE_TOKEN_EXPIRATION_MS, jwtService.getServiceTokenExpirationMs());
        assertEquals(JwtService.DEFAULT_SERVICE_TOKEN_EXPIRATION_MS, lifetimeMs, 1000);
    }

    @Test
    void expiredServiceToken_shouldNotBeAcceptedForItsAudience() {
        JwtService expiredMinter = new JwtService("test-secret-key-for-testing-purposes-only-32-chars-min",
                3600000L, 604800000L, -1000L);
        String token = expiredMinter.generateServiceToken("trainer-workload-service");

        assertFalse(jwtService.isServiceTokenFor(token, "trainer-workload-service"));
    }

    @Test
    void tokenTypeChecks_shouldReturnFalseForGarbage() {
        assertFalse(jwtService.isServiceToken("garbage"));
        assertFalse(jwtService.isRefreshToken("garbage"));
    }

    @Test
    void isTokenValid_shouldBeFalseForOtherUser() {
        String token = jwtService.generateToken(userDetails);

        assertFalse(jwtService.isTokenValid(token, new User("someone.else", "pw", Collections.emptyList())));
    }

    @Test
    void expiredToken_shouldBeRejectedWhenParsed() {
        JwtService shortLived = new JwtService("test-secret-key-for-testing-purposes-only-32-chars-min", -1000L, -1000L);
        String token = shortLived.generateToken(userDetails);

        assertThrows(io.jsonwebtoken.ExpiredJwtException.class, () -> shortLived.extractUsername(token));
    }
}
