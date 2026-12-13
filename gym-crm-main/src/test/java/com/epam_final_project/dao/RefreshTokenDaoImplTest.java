package com.epam_final_project.dao;

import com.epam_final_project.dao.impl.RefreshTokenDaoImpl;
import com.epam_final_project.domain.RefreshToken;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
@TestPropertySource(locations = "classpath:application.properties")
@Sql(scripts = {"/schema.sql", "/data.sql"}, executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Import(RefreshTokenDaoImpl.class)
@Transactional
public class RefreshTokenDaoImplTest {

    @PersistenceContext
    private EntityManager em;

    @Autowired
    private RefreshTokenDao refreshTokenDao;

    @BeforeEach
    public void setUp() {
        em.createQuery("DELETE FROM RefreshToken").executeUpdate();
    }

    private RefreshToken createToken(String hash, String username, LocalDateTime expiry, boolean revoked) {
        RefreshToken token = new RefreshToken(hash, username, expiry);
        token.setRevoked(revoked);
        return token;
    }

    @Test
    public void save_shouldPersistNewRefreshToken() {
        // Arrange
        RefreshToken token = createToken("test-hash", "testuser", LocalDateTime.now().plusHours(1), false);

        // Act
        refreshTokenDao.save(token);

        // Assert
        assertNotNull(token.getId());
        Optional<RefreshToken> found = refreshTokenDao.findByTokenHash("test-hash");
        assertTrue(found.isPresent());
        assertEquals("testuser", found.get().getUsername());
        assertFalse(found.get().isRevoked());
    }

    @Test
    public void save_shouldMergeExistingRefreshToken() {
        // Arrange
        RefreshToken token = createToken("test-hash", "testuser", LocalDateTime.now().plusHours(1), false);
        refreshTokenDao.save(token);
        em.flush();
        em.clear();

        // Act - update the token
        token.setRevoked(true);
        refreshTokenDao.save(token);

        // Assert
        Optional<RefreshToken> found = refreshTokenDao.findByTokenHash("test-hash");
        assertTrue(found.isPresent());
        assertTrue(found.get().isRevoked());
    }

    @Test
    public void findByTokenHash_shouldReturnToken_whenExists() {
        // Arrange
        RefreshToken token = createToken("find-hash", "testuser", LocalDateTime.now().plusHours(1), false);
        refreshTokenDao.save(token);

        // Act
        Optional<RefreshToken> found = refreshTokenDao.findByTokenHash("find-hash");

        // Assert
        assertTrue(found.isPresent());
        assertEquals("find-hash", found.get().getTokenHash());
        assertEquals("testuser", found.get().getUsername());
    }

    @Test
    public void findByTokenHash_shouldReturnEmpty_whenNotExists() {
        // Act
        Optional<RefreshToken> found = refreshTokenDao.findByTokenHash("nonexistent-hash");

        // Assert
        assertTrue(found.isEmpty());
    }

    @Test
    public void findByUsername_shouldReturnTokens_whenExist() {
        // Arrange
        RefreshToken token1 = createToken("hash1", "testuser", LocalDateTime.now().plusHours(1), false);
        RefreshToken token2 = createToken("hash2", "testuser", LocalDateTime.now().plusHours(2), true);

        refreshTokenDao.save(token1);
        refreshTokenDao.save(token2);

        // Act
        List<RefreshToken> tokens = refreshTokenDao.findByUsername("testuser");

        // Assert
        assertEquals(2, tokens.size());
    }

    @Test
    public void findByUsername_shouldReturnEmptyList_whenNoTokens() {
        // Act
        List<RefreshToken> tokens = refreshTokenDao.findByUsername("nonexistent");

        // Assert
        assertTrue(tokens.isEmpty());
    }

    @Test
    public void deleteByUsername_shouldDeleteAllTokensForUser() {
        // Arrange
        RefreshToken token1 = createToken("hash1", "testuser", LocalDateTime.now().plusHours(1), false);
        RefreshToken token2 = createToken("hash2", "testuser", LocalDateTime.now().plusHours(2), true);

        refreshTokenDao.save(token1);
        refreshTokenDao.save(token2);

        // Act
        refreshTokenDao.deleteByUsername("testuser");

        // Assert
        List<RefreshToken> tokens = refreshTokenDao.findByUsername("testuser");
        assertTrue(tokens.isEmpty());
    }

    @Test
    public void deleteByUsername_shouldDoNothing_whenNoTokens() {
        // Act & Assert - should not throw
        assertDoesNotThrow(() -> refreshTokenDao.deleteByUsername("nonexistent"));
    }

    @Test
    public void deleteExpiredTokens_shouldDeleteExpiredTokens() {
        // Arrange
        RefreshToken expiredToken = createToken("expired-hash", "testuser", LocalDateTime.now().minusHours(1), false);
        RefreshToken validToken = createToken("valid-hash", "testuser", LocalDateTime.now().plusHours(1), false);

        refreshTokenDao.save(expiredToken);
        refreshTokenDao.save(validToken);

        // Act
        refreshTokenDao.deleteExpiredTokens(LocalDateTime.now());

        // Assert
        List<RefreshToken> tokens = refreshTokenDao.findByUsername("testuser");
        assertEquals(1, tokens.size());
        assertEquals("valid-hash", tokens.get(0).getTokenHash());
    }

    @Test
    public void deleteExpiredTokens_shouldNotDeleteValidTokens() {
        // Arrange
        RefreshToken validToken = createToken("valid-hash", "testuser", LocalDateTime.now().plusHours(1), false);

        refreshTokenDao.save(validToken);

        // Act
        refreshTokenDao.deleteExpiredTokens(LocalDateTime.now());

        // Assert
        List<RefreshToken> tokens = refreshTokenDao.findByUsername("testuser");
        assertEquals(1, tokens.size());
        assertEquals("valid-hash", tokens.get(0).getTokenHash());
    }

    @Test
    public void deleteExpiredTokens_shouldHandleEmptyTable() {
        // Act & Assert - should not throw
        assertDoesNotThrow(() -> refreshTokenDao.deleteExpiredTokens(LocalDateTime.now()));
    }
}