package com.epam_final_project.security;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
public class LoginAttemptServiceTest {

    @Autowired
    private LoginAttemptRepository loginAttemptRepository;

    @Autowired
    private LoginAttemptService loginAttemptService;

    @BeforeEach
    public void setUp() {
        // Clean up database
        loginAttemptRepository.deleteAll();
    }

    @AfterEach
    public void tearDown() {
        // Clean up database after each test
        loginAttemptRepository.deleteAll();
    }

    @Test
    public void recordFailedAttempt_shouldCreateNewAttempt_whenFirstFailure() {
        // Act
        loginAttemptService.recordFailedAttempt("newuser");

        // Assert
        LoginAttempt saved = loginAttemptRepository.findByUsername("newuser").orElseThrow();
        assertEquals("newuser", saved.getUsername());
        assertEquals(1, saved.getFailedAttempts());
        assertNull(saved.getLockedUntil());
    }

    @Test
    public void recordFailedAttempt_shouldIncrementAttempts_whenExistingAttempt() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(1);
        loginAttemptRepository.save(attempt);

        // Act
        loginAttemptService.recordFailedAttempt("testuser");

        // Assert
        LoginAttempt saved = loginAttemptRepository.findByUsername("testuser").orElseThrow();
        assertEquals(2, saved.getFailedAttempts());
    }

    @Test
    public void recordFailedAttempt_shouldLockAccount_whenMaxAttemptsReached() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(2); // One away from max (3)
        loginAttemptRepository.save(attempt);

        // Act
        loginAttemptService.recordFailedAttempt("testuser");

        // Assert
        LoginAttempt saved = loginAttemptRepository.findByUsername("testuser").orElseThrow();
        assertEquals(3, saved.getFailedAttempts());
        assertNotNull(saved.getLockedUntil());
        assertTrue(saved.getLockedUntil().isAfter(LocalDateTime.now()));
    }

    @Test
    public void resetFailedAttempts_shouldDeleteAttempt() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        loginAttemptRepository.save(attempt);

        // Act
        loginAttemptService.resetFailedAttempts("testuser");

        // Assert
        assertTrue(loginAttemptRepository.findByUsername("testuser").isEmpty());
    }

    @Test
    public void isLocked_shouldReturnTrue_whenAccountLocked() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(3);
        attempt.setLockedUntil(LocalDateTime.now().plusMinutes(10));
        loginAttemptRepository.save(attempt);

        // Act
        boolean result = loginAttemptService.isLocked("testuser");

        // Assert
        assertTrue(result);
    }

    @Test
    public void isLocked_shouldReturnFalse_whenNotLocked() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(1);
        attempt.setLockedUntil(null);
        loginAttemptRepository.save(attempt);

        // Act
        boolean result = loginAttemptService.isLocked("testuser");

        // Assert
        assertFalse(result);
    }

    @Test
    public void isLocked_shouldReturnFalse_whenLockExpired() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(3);
        attempt.setLockedUntil(LocalDateTime.now().minusMinutes(10));
        loginAttemptRepository.save(attempt);

        // Act
        boolean result = loginAttemptService.isLocked("testuser");

        // Assert
        assertFalse(result);
        // Note: unlockIfExpired is a separate method; isLocked may not auto-unlock due to read-only transaction
    }

    @Test
    public void isLocked_shouldReturnFalse_whenNoAttemptRecord() {
        // Act
        boolean result = loginAttemptService.isLocked("newuser");

        // Assert
        assertFalse(result);
    }

    @Test
    public void getRemainingAttempts_shouldReturnMax_whenNoAttempt() {
        // Act
        int result = loginAttemptService.getRemainingAttempts("newuser");

        // Assert
        assertEquals(3, result);
    }

    @Test
    public void getRemainingAttempts_shouldReturnCalculatedValue() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(1);
        loginAttemptRepository.save(attempt);

        // Act
        int result = loginAttemptService.getRemainingAttempts("testuser");

        // Assert
        assertEquals(2, result);
    }

    @Test
    public void getRemainingAttempts_shouldReturnZero_whenMaxAttemptsReached() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(3);
        loginAttemptRepository.save(attempt);

        // Act
        int result = loginAttemptService.getRemainingAttempts("testuser");

        // Assert
        assertEquals(0, result);
    }

    @Test
    public void getLockoutUntil_shouldReturnLockedUntil_whenLocked() {
        // Arrange
        LocalDateTime lockoutTime = LocalDateTime.now().plusMinutes(10).withNano(0); // Truncate nanos for comparison
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setLockedUntil(lockoutTime);
        loginAttemptRepository.save(attempt);

        // Act
        LocalDateTime result = loginAttemptService.getLockoutUntil("testuser");

        // Assert - compare with second precision due to DB truncation
        assertEquals(lockoutTime, result.withNano(0));
    }

    @Test
    public void getLockoutUntil_shouldReturnNull_whenNotLocked() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setLockedUntil(null);
        loginAttemptRepository.save(attempt);

        // Act
        LocalDateTime result = loginAttemptService.getLockoutUntil("testuser");

        // Assert
        assertNull(result);
    }

    @Test
    public void unlockIfExpired_shouldResetAttempt_whenExpired() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(3);
        attempt.setLockedUntil(LocalDateTime.now().minusMinutes(10));
        loginAttemptRepository.save(attempt);

        // Act
        loginAttemptService.unlockIfExpired("testuser");

        // Assert
        LoginAttempt updated = loginAttemptRepository.findByUsername("testuser").orElseThrow();
        assertEquals(0, updated.getFailedAttempts());
        assertNull(updated.getLockedUntil());
    }

    @Test
    public void unlockIfExpired_shouldDoNothing_whenNotExpired() {
        // Arrange
        LoginAttempt attempt = new LoginAttempt("testuser");
        attempt.setFailedAttempts(3);
        attempt.setLockedUntil(LocalDateTime.now().plusMinutes(10));
        loginAttemptRepository.save(attempt);

        // Act
        loginAttemptService.unlockIfExpired("testuser");

        // Assert
        LoginAttempt updated = loginAttemptRepository.findByUsername("testuser").orElseThrow();
        assertEquals(3, updated.getFailedAttempts());
        assertNotNull(updated.getLockedUntil());
    }
}