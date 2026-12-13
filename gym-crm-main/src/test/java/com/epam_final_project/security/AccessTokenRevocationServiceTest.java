package com.epam_final_project.security;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.domain.AccessTokenCutoff;
import com.epam_final_project.domain.RevokedAccessToken;
import com.epam_final_project.repository.AccessTokenCutoffRepository;
import com.epam_final_project.repository.RevokedAccessTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.User;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccessTokenRevocationServiceTest {

    @Mock
    private RevokedAccessTokenRepository revokedTokenRepository;

    @Mock
    private AccessTokenCutoffRepository cutoffRepository;

    private JwtService jwtService;
    private AccessTokenRevocationService service;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService("test-secret-key-for-testing-purposes-only-32-chars-min", 3_600_000L, 604_800_000L);
        service = new AccessTokenRevocationService(revokedTokenRepository, cutoffRepository, jwtService);
    }

    private String tokenFor(String username) {
        return jwtService.generateToken(new User(username, "x", Collections.emptyList()));
    }

    @Test
    void revokeAll_shouldStoreCutoffAndPresentedTokenId() {
        String token = tokenFor("jane");
        Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        service.revokeAll("jane", token);

        ArgumentCaptor<AccessTokenCutoff> cutoff = ArgumentCaptor.forClass(AccessTokenCutoff.class);
        verify(cutoffRepository).save(cutoff.capture());
        assertEquals("jane", cutoff.getValue().getUsername());
        assertFalse(cutoff.getValue().getRevokedBefore().isBefore(before));
        assertEquals(0, cutoff.getValue().getRevokedBefore().getNano(), "cutoff is truncated to whole seconds");

        ArgumentCaptor<RevokedAccessToken> revoked = ArgumentCaptor.forClass(RevokedAccessToken.class);
        verify(revokedTokenRepository).save(revoked.capture());
        assertEquals(jwtService.extractTokenId(token), revoked.getValue().getTokenId());
        assertEquals(jwtService.extractExpiration(token), revoked.getValue().getExpiresAt());
    }

    @Test
    void revokeAll_shouldOnlySetCutoff_whenNoTokenPresented() {
        service.revokeAll("jane", null);

        verify(cutoffRepository).save(any());
        verifyNoInteractions(revokedTokenRepository);
    }

    @Test
    void revokeAll_shouldIgnoreUnparseableOrForeignToken() {
        service.revokeAll("jane", "not-a-jwt");
        service.revokeAll("jane", tokenFor("someone.else"));

        verify(cutoffRepository, times(2)).save(any());
        verifyNoInteractions(revokedTokenRepository);
    }

    @Test
    void revokeAllIncludingCurrentSecond_shouldStoreCutoffAfterCurrentSecond_soSameSecondTokensAreRevoked() {
        String sameSecondToken = tokenFor("jane");
        Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        service.revokeAllIncludingCurrentSecond("jane");

        ArgumentCaptor<AccessTokenCutoff> cutoff = ArgumentCaptor.forClass(AccessTokenCutoff.class);
        verify(cutoffRepository).save(cutoff.capture());
        Instant revokedBefore = cutoff.getValue().getRevokedBefore();
        assertEquals(0, revokedBefore.getNano(), "cutoff is truncated to whole seconds");
        assertTrue(revokedBefore.isAfter(before), "the deletion second itself is covered");
        assertTrue(revokedBefore.isAfter(jwtService.extractIssuedAt(sameSecondToken)));

        when(cutoffRepository.findById("jane")).thenReturn(Optional.of(cutoff.getValue()));
        assertTrue(service.isRevoked(jwtService.extractTokenId(sameSecondToken), "jane",
                jwtService.extractIssuedAt(sameSecondToken)), "token issued before or in the deletion second");
    }

    @Test
    void revokeAll_shouldNotMoveCutoffBackwards() {
        Instant later = Instant.now().truncatedTo(ChronoUnit.SECONDS).plusSeconds(60);
        when(cutoffRepository.findById("jane")).thenReturn(Optional.of(new AccessTokenCutoff("jane", later)));

        service.revokeAll("jane", null);
        service.revokeAllIncludingCurrentSecond("jane");

        verify(cutoffRepository, never()).save(any());
    }

    @Test
    void isRevoked_shouldReturnTrue_whenTokenIdIsDenylisted() {
        when(revokedTokenRepository.existsById("jti-1")).thenReturn(true);

        assertTrue(service.isRevoked("jti-1", "jane", Instant.now()));
    }

    @Test
    void isRevoked_shouldApplyCutoffStrictly() {
        Instant cutoff = Instant.parse("2026-01-01T12:00:00Z");
        when(cutoffRepository.findById("jane")).thenReturn(Optional.of(new AccessTokenCutoff("jane", cutoff)));

        assertTrue(service.isRevoked("a", "jane", cutoff.minusSeconds(1)), "issued before logout");
        assertFalse(service.isRevoked("b", "jane", cutoff), "issued in the logout second (e.g. re-login)");
        assertFalse(service.isRevoked("c", "jane", cutoff.plusSeconds(5)), "issued after logout");
    }

    @Test
    void secondsUntilNewTokensAccepted_shouldBeOne_inTheSecondOfAnInclusiveRevocation() {
        service.revokeAllIncludingCurrentSecond("jane");
        ArgumentCaptor<AccessTokenCutoff> cutoff = ArgumentCaptor.forClass(AccessTokenCutoff.class);
        verify(cutoffRepository).save(cutoff.capture());
        when(cutoffRepository.findById("jane")).thenReturn(Optional.of(cutoff.getValue()));

        // A token minted now would have an iat before the cutoff, so login must wait (at most 1 s)
        long seconds = service.secondsUntilNewTokensAccepted("jane");
        assertTrue(seconds == 1 || !cutoff.getValue().getRevokedBefore().isAfter(Instant.now()),
                "1 s while the cutoff is ahead, was " + seconds);
    }

    @Test
    void revokeAllForPasswordChange_shouldAlsoCoverTheNextSecond() {
        Instant before = Instant.now().truncatedTo(ChronoUnit.SECONDS);

        service.revokeAllForPasswordChange("jane");

        ArgumentCaptor<AccessTokenCutoff> cutoff = ArgumentCaptor.forClass(AccessTokenCutoff.class);
        verify(cutoffRepository).save(cutoff.capture());
        Instant revokedBefore = cutoff.getValue().getRevokedBefore();
        assertEquals(0, revokedBefore.getNano());
        // a login that read the old hash just before the change may mint its token in the next second
        assertTrue(!revokedBefore.isBefore(before.plusSeconds(2)), "change second and the next one are covered");
        when(cutoffRepository.findById("jane")).thenReturn(Optional.of(cutoff.getValue()));
        long wait = service.secondsUntilNewTokensAccepted("jane");
        assertTrue(wait >= 1 && wait <= 2, "login waits 1-2 s, was " + wait);
    }

    @Test
    void secondsUntilNewTokensAccepted_shouldBeZero_afterLogoutOrWithoutCutoff() {
        when(cutoffRepository.findById("jane")).thenReturn(Optional.empty());
        assertEquals(0, service.secondsUntilNewTokensAccepted("jane"));

        // Logout's strict cutoff is never ahead of the clock
        when(cutoffRepository.findById("jane")).thenReturn(Optional.of(
                new AccessTokenCutoff("jane", Instant.now().truncatedTo(ChronoUnit.SECONDS))));
        assertEquals(0, service.secondsUntilNewTokensAccepted("jane"));
    }

    @Test
    void isRevoked_shouldReturnFalse_whenNoRevocationExists() {
        when(cutoffRepository.findById("jane")).thenReturn(Optional.empty());

        assertFalse(service.isRevoked("jti-1", "jane", Instant.now()));
        assertFalse(service.isRevoked(null, "jane", null));
    }

    @Test
    void purgeExpired_shouldDeleteExpiredTokensAndOldCutoffs() {
        when(revokedTokenRepository.deleteExpired(any())).thenReturn(2);
        when(cutoffRepository.deleteOlderThan(any())).thenReturn(1);
        Instant now = Instant.now();

        service.purgeExpired();

        ArgumentCaptor<Instant> threshold = ArgumentCaptor.forClass(Instant.class);
        verify(cutoffRepository).deleteOlderThan(threshold.capture());
        long lagMs = now.toEpochMilli() - threshold.getValue().toEpochMilli();
        assertTrue(Math.abs(lagMs - 3_600_000L) < 5_000, "cutoffs older than the token lifetime are purged");
        verify(revokedTokenRepository).deleteExpired(any());
    }
}
