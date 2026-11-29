package com.epam_final_project.security;

import com.epam_final_project.domain.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PasswordMigrationServiceTest {

    @Mock
    private PasswordEncoder passwordEncoder;

    private PasswordMigrationService passwordMigrationService;
    private User testUser;

    @BeforeEach
    public void setUp() {
        passwordMigrationService = new PasswordMigrationService(passwordEncoder);
        testUser = new User();
    }

    @Test
    public void verifyAndMigrate_shouldReturnTrue_whenBCryptPasswordMatches() {
        // Arrange
        String bcryptedPassword = "$2a$12$abcdefghijklmnopqrstuv";
        testUser.setPassword(bcryptedPassword);
        when(passwordEncoder.matches("correctpassword", bcryptedPassword)).thenReturn(true);

        // Act
        boolean result = passwordMigrationService.verifyAndMigrate(testUser, "correctpassword");

        // Assert
        assertTrue(result);
        verify(passwordEncoder).matches("correctpassword", bcryptedPassword);
        // Password should not be changed (already BCrypt)
        assertEquals(bcryptedPassword, testUser.getPassword());
    }

    @Test
    public void verifyAndMigrate_shouldReturnFalse_whenBCryptPasswordDoesNotMatch() {
        // Arrange
        String bcryptedPassword = "$2a$12$abcdefghijklmnopqrstuv";
        testUser.setPassword(bcryptedPassword);
        when(passwordEncoder.matches("wrongpassword", bcryptedPassword)).thenReturn(false);

        // Act
        boolean result = passwordMigrationService.verifyAndMigrate(testUser, "wrongpassword");

        // Assert
        assertFalse(result);
        verify(passwordEncoder).matches("wrongpassword", bcryptedPassword);
    }

    @Test
    public void verifyAndMigrate_shouldReturnTrueAndMigrate_whenPlainTextPasswordMatches() {
        // Arrange
        testUser.setPassword("plainpassword");
        when(passwordEncoder.encode("plainpassword")).thenReturn("$2a$12$newhash");

        // Act
        boolean result = passwordMigrationService.verifyAndMigrate(testUser, "plainpassword");

        // Assert
        assertTrue(result);
        verify(passwordEncoder).encode("plainpassword");
        assertEquals("$2a$12$newhash", testUser.getPassword());
    }

    @Test
    public void verifyAndMigrate_shouldReturnFalse_whenPlainTextPasswordDoesNotMatch() {
        // Arrange
        testUser.setPassword("plainpassword");

        // Act
        boolean result = passwordMigrationService.verifyAndMigrate(testUser, "wrongpassword");

        // Assert
        assertFalse(result);
        verify(passwordEncoder, never()).encode(anyString());
        assertEquals("plainpassword", testUser.getPassword());
    }

    @Test
    public void verifyAndMigrate_shouldReturnFalse_whenPasswordIsNull() {
        // Arrange
        testUser.setPassword(null);

        // Act
        boolean result = passwordMigrationService.verifyAndMigrate(testUser, "anypassword");

        // Assert
        assertFalse(result);
        verify(passwordEncoder, never()).matches(anyString(), anyString());
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    public void verifyAndMigrate_shouldReturnFalse_whenRawPasswordIsNull() {
        // Arrange
        testUser.setPassword("plainpassword");

        // Act
        boolean result = passwordMigrationService.verifyAndMigrate(testUser, null);

        // Assert
        assertFalse(result);
    }

    @Test
    public void verifyPassword_shouldReturnTrue_whenBCryptMatches() {
        // Arrange
        String bcryptedPassword = "$2a$12$abcdefghijklmnopqrstuv";
        when(passwordEncoder.matches("correctpassword", bcryptedPassword)).thenReturn(true);

        // Act
        boolean result = passwordMigrationService.verifyPassword(bcryptedPassword, "correctpassword");

        // Assert
        assertTrue(result);
    }

    @Test
    public void verifyPassword_shouldReturnFalse_whenBCryptDoesNotMatch() {
        // Arrange
        String bcryptedPassword = "$2a$12$abcdefghijklmnopqrstuv";
        when(passwordEncoder.matches("wrongpassword", bcryptedPassword)).thenReturn(false);

        // Act
        boolean result = passwordMigrationService.verifyPassword(bcryptedPassword, "wrongpassword");

        // Assert
        assertFalse(result);
    }

    @Test
    public void verifyPassword_shouldReturnTrue_whenPlainTextMatches() {
        // Arrange
        String plainPassword = "plainpassword";

        // Act
        boolean result = passwordMigrationService.verifyPassword(plainPassword, "plainpassword");

        // Assert
        assertTrue(result);
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    @Test
    public void verifyPassword_shouldReturnFalse_whenPlainTextDoesNotMatch() {
        // Arrange
        String plainPassword = "plainpassword";

        // Act
        boolean result = passwordMigrationService.verifyPassword(plainPassword, "wrongpassword");

        // Assert
        assertFalse(result);
    }

    @Test
    public void verifyPassword_shouldReturnFalse_whenStoredPasswordIsNull() {
        // Act
        boolean result = passwordMigrationService.verifyPassword(null, "anypassword");

        // Assert
        assertFalse(result);
    }

    @Test
    public void isBCryptEncoded_shouldReturnTrue_for2aPrefix() {
        // Act
        boolean result = passwordMigrationService.isBCryptEncoded("$2a$12$abcdefghijklmnopqrstuv");

        // Assert
        assertTrue(result);
    }

    @Test
    public void isBCryptEncoded_shouldReturnTrue_for2bPrefix() {
        // Act
        boolean result = passwordMigrationService.isBCryptEncoded("$2b$12$abcdefghijklmnopqrstuv");

        // Assert
        assertTrue(result);
    }

    @Test
    public void isBCryptEncoded_shouldReturnTrue_for2yPrefix() {
        // Act
        boolean result = passwordMigrationService.isBCryptEncoded("$2y$12$abcdefghijklmnopqrstuv");

        // Assert
        assertTrue(result);
    }

    @Test
    public void isBCryptEncoded_shouldReturnFalse_forPlainText() {
        // Act
        boolean result = passwordMigrationService.isBCryptEncoded("plainpassword");

        // Assert
        assertFalse(result);
    }

    @Test
    public void isBCryptEncoded_shouldReturnFalse_forNull() {
        // Act
        boolean result = passwordMigrationService.isBCryptEncoded(null);

        // Assert
        assertFalse(result);
    }

    @Test
    public void isBCryptEncoded_shouldReturnFalse_forEmptyString() {
        // Act
        boolean result = passwordMigrationService.isBCryptEncoded("");

        // Assert
        assertFalse(result);
    }

    @Test
    public void isBCryptEncoded_shouldReturnFalse_forInvalidFormat() {
        // Act
        boolean result = passwordMigrationService.isBCryptEncoded("$3a$12$abcdefghijklmnopqrstuv");

        // Assert
        assertFalse(result);
    }
}