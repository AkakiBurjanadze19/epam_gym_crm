package com.epam_final_project.service;

import com.epam_final_project.dao.RefreshTokenDao;
import com.epam_final_project.domain.RefreshToken;
import com.epam_final_project.service.impl.RefreshTokenServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class RefreshTokenServiceImplTest {

    @Mock
    private RefreshTokenDao refreshTokenDao;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private PlatformTransactionManager transactionManager;

    private RefreshTokenServiceImpl refreshTokenService;

    private RefreshToken testToken;

    @BeforeEach
    public void setUp() {
        // Use default hash iterations (10000) for testing
        refreshTokenService = new RefreshTokenServiceImpl(refreshTokenDao, passwordEncoder, transactionManager, 1000);

        testToken = new RefreshToken("token-hash", "testuser", LocalDateTime.now().plusHours(1));
    }

    @Test
    public void hashToken_shouldReturnConsistentHash() {
        // Act
        String hash1 = refreshTokenService.hashToken("test-token");
        String hash2 = refreshTokenService.hashToken("test-token");

        // Assert
        assertEquals(hash1, hash2);
        assertNotNull(hash1);
    }

    @Test
    public void hashToken_shouldReturnDifferentHashForDifferentTokens() {
        // Act
        String hash1 = refreshTokenService.hashToken("token-1");
        String hash2 = refreshTokenService.hashToken("token-2");

        // Assert
        assertNotEquals(hash1, hash2);
    }

    @Test
    public void hashToken_shouldReturnBase64EncodedString() {
        // Act
        String hash = refreshTokenService.hashToken("test-token");

        // Assert
        assertTrue(hash.length() > 0);
        // Base64 should only contain valid characters
        assertDoesNotThrow(() -> java.util.Base64.getDecoder().decode(hash));
    }

    @Test
    public void storeRefreshToken_shouldSaveToken() {
        // Arrange
        String tokenHash = "token-hash";
        String username = "testuser";
        LocalDateTime expiry = LocalDateTime.now().plusHours(1);
        doNothing().when(refreshTokenDao).save(any(RefreshToken.class));

        // Act
        refreshTokenService.storeRefreshToken(tokenHash, username, expiry);

        // Assert
        verify(refreshTokenDao).save(argThat(token ->
                token.getTokenHash().equals(tokenHash) &&
                token.getUsername().equals(username) &&
                token.getExpiry().equals(expiry) &&
                !token.isRevoked()
        ));
    }

    @Test
    public void validateAndRotate_shouldReturnToken_whenValid() {
        // Arrange
        String tokenHash = "valid-hash";
        String username = "testuser";
        testToken.setTokenHash(tokenHash);
        testToken.setUsername(username);
        testToken.setExpiry(LocalDateTime.now().plusHours(1));
        testToken.setRevoked(false);

        when(refreshTokenDao.findByTokenHash(tokenHash)).thenReturn(Optional.of(testToken));
        when(refreshTokenDao.revokeIfActive(tokenHash)).thenReturn(1);

        // Act
        Optional<RefreshToken> result = refreshTokenService.validateAndRotate(tokenHash, username);

        // Assert
        assertTrue(result.isPresent());
        assertTrue(result.get().isRevoked()); // Should be marked as revoked after rotation
        verify(refreshTokenDao).revokeIfActive(tokenHash); // atomic compare-and-set, not a plain save
        verify(refreshTokenDao, never()).findByUsername(anyString()); // no reuse reaction
        verifyNoInteractions(transactionManager); // rotation stays in the caller's transaction
    }

    @Test
    public void validateAndRotate_shouldTreatAsReuse_whenConcurrentRefreshRevokedTokenFirst() {
        // Arrange: the snapshot says active, but the conditional UPDATE finds it already revoked
        testToken.setTokenHash("raced-hash");
        testToken.setUsername("testuser");
        RefreshToken newestToken = new RefreshToken("newest-hash", "testuser", LocalDateTime.now().plusHours(1));
        when(refreshTokenDao.findByTokenHash("raced-hash")).thenReturn(Optional.of(testToken));
        when(refreshTokenDao.revokeIfActive("raced-hash")).thenReturn(0);
        when(refreshTokenDao.findByUsername("testuser")).thenReturn(List.of(newestToken));

        // Act
        Optional<RefreshToken> result = refreshTokenService.validateAndRotate("raced-hash", "testuser");

        // Assert
        assertTrue(result.isEmpty());
        assertTrue(newestToken.isRevoked(), "the token minted by the winning refresh is revoked too");
        verifyRevocationCommittedSeparately();
    }

    @Test
    public void validateAndRotate_shouldReturnEmpty_whenTokenNotFound() {
        // Arrange
        when(refreshTokenDao.findByTokenHash("unknown-hash")).thenReturn(Optional.empty());
        // revokeAllForUser calls findByUsername, not deleteByUsername
        when(refreshTokenDao.findByUsername("testuser")).thenReturn(List.of());

        // Act
        Optional<RefreshToken> result = refreshTokenService.validateAndRotate("unknown-hash", "testuser");

        // Assert
        assertTrue(result.isEmpty());
        verify(refreshTokenDao).findByUsername("testuser"); // Reuse detection cleanup
    }

    @Test
    public void validateAndRotate_shouldReturnEmpty_whenUsernameMismatch() {
        // Arrange
        testToken.setTokenHash("valid-hash");
        testToken.setUsername("otheruser");
        when(refreshTokenDao.findByTokenHash("valid-hash")).thenReturn(Optional.of(testToken));
        // revokeAllForUser calls findByUsername, not deleteByUsername
        when(refreshTokenDao.findByUsername("testuser")).thenReturn(List.of());

        // Act
        Optional<RefreshToken> result = refreshTokenService.validateAndRotate("valid-hash", "testuser");

        // Assert
        assertTrue(result.isEmpty());
        verify(refreshTokenDao).findByUsername("testuser");
    }

    @Test
    public void validateAndRotate_shouldReturnEmpty_whenTokenRevoked() {
        // Arrange
        testToken.setTokenHash("revoked-hash");
        testToken.setUsername("testuser");
        testToken.setRevoked(true);
        when(refreshTokenDao.findByTokenHash("revoked-hash")).thenReturn(Optional.of(testToken));
        // revokeAllForUser calls findByUsername, not deleteByUsername
        when(refreshTokenDao.findByUsername("testuser")).thenReturn(List.of());

        // Act
        Optional<RefreshToken> result = refreshTokenService.validateAndRotate("revoked-hash", "testuser");

        // Assert
        assertTrue(result.isEmpty());
        verify(refreshTokenDao).findByUsername("testuser");
        verify(refreshTokenDao, never()).revokeIfActive(anyString());
        verifyRevocationCommittedSeparately();
    }

    /** Reuse reactions must survive the rollback of the failing refresh request. */
    private void verifyRevocationCommittedSeparately() {
        ArgumentCaptor<TransactionDefinition> definition = ArgumentCaptor.forClass(TransactionDefinition.class);
        verify(transactionManager).getTransaction(definition.capture());
        assertEquals(TransactionDefinition.PROPAGATION_REQUIRES_NEW, definition.getValue().getPropagationBehavior());
        verify(transactionManager).commit(any());
    }

    @Test
    public void validateAndRotate_shouldReturnEmpty_whenTokenExpired() {
        // Arrange
        testToken.setTokenHash("expired-hash");
        testToken.setUsername("testuser");
        testToken.setExpiry(LocalDateTime.now().minusHours(1));
        when(refreshTokenDao.findByTokenHash("expired-hash")).thenReturn(Optional.of(testToken));
        // For expired tokens, it calls deleteByUsername directly (line 95 in impl)
        doNothing().when(refreshTokenDao).deleteByUsername("testuser");

        // Act
        Optional<RefreshToken> result = refreshTokenService.validateAndRotate("expired-hash", "testuser");

        // Assert
        assertTrue(result.isEmpty());
        verify(refreshTokenDao).deleteByUsername("testuser");
        verifyRevocationCommittedSeparately();
    }

    @Test
    public void revokeAllForUser_shouldRevokeAllActiveTokens() {
        // Arrange
        RefreshToken token1 = new RefreshToken("hash1", "testuser", LocalDateTime.now().plusHours(1));
        RefreshToken token2 = new RefreshToken("hash2", "testuser", LocalDateTime.now().plusHours(2));
        RefreshToken token3 = new RefreshToken("hash3", "testuser", LocalDateTime.now().plusHours(3));
        token3.setRevoked(true); // Already revoked

        List<RefreshToken> tokens = Arrays.asList(token1, token2, token3);
        when(refreshTokenDao.findByUsername("testuser")).thenReturn(tokens);
        doNothing().when(refreshTokenDao).save(any(RefreshToken.class));

        // Act
        refreshTokenService.revokeAllForUser("testuser");

        // Assert
        verify(refreshTokenDao).save(argThat(t -> t.getTokenHash().equals("hash1") && t.isRevoked()));
        verify(refreshTokenDao).save(argThat(t -> t.getTokenHash().equals("hash2") && t.isRevoked()));
        verify(refreshTokenDao, never()).save(argThat(t -> t.getTokenHash().equals("hash3"))); // Already revoked
    }

    @Test
    public void revokeAllForUser_shouldDoNothing_whenNoTokens() {
        // Arrange
        when(refreshTokenDao.findByUsername("testuser")).thenReturn(List.of());

        // Act
        refreshTokenService.revokeAllForUser("testuser");

        // Assert
        verify(refreshTokenDao, never()).save(any());
    }

    @Test
    public void cleanupExpired_shouldDeleteExpiredTokens() {
        // Arrange
        doNothing().when(refreshTokenDao).deleteExpiredTokens(any(LocalDateTime.class));

        // Act
        refreshTokenService.cleanupExpired();

        // Assert
        verify(refreshTokenDao).deleteExpiredTokens(any(LocalDateTime.class));
    }
}