package com.epam_final_project.service;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.exception.TooManyRequestsException;
import com.epam_final_project.security.AccessTokenRevocationService;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.security.PasswordMigrationService;
import com.epam_final_project.service.impl.PasswordChangeServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class PasswordChangeServiceImplTest {

    @Mock
    private TraineeDao traineeDao;

    @Mock
    private TrainerDao trainerDao;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private LoginAttemptService loginAttemptService;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private AccessTokenRevocationService accessTokenRevocationService;

    private PasswordMigrationService passwordMigrationService;

    private static final String IP = "10.0.0.1";

    @InjectMocks
    private PasswordChangeServiceImpl passwordChangeService;

    private Trainee testTrainee;
    private Trainer testTrainer;
    private static final String BCRYPT_PASSWORD = "$2a$12$abcdefghijklmnopqrstuv";

    @BeforeEach
    public void setUp() {
        passwordMigrationService = new PasswordMigrationService(passwordEncoder);
        passwordChangeService = new PasswordChangeServiceImpl(traineeDao, trainerDao, passwordEncoder,
                passwordMigrationService, loginAttemptService, refreshTokenService, accessTokenRevocationService);

        testTrainee = new Trainee();
        testTrainee.setUsername("john.smith");
        testTrainee.setPassword("oldpassword");
        testTrainee.setFirstName("John");
        testTrainee.setLastName("Smith");

        testTrainer = new Trainer();
        testTrainer.setUsername("jane.doe");
        testTrainer.setPassword("oldpassword");
        testTrainer.setFirstName("Jane");
        testTrainer.setLastName("Doe");
    }

    @Test
    public void changeLogin_shouldChangeTraineePassword_whenTraineeExists() {
        // Arrange - plain text password
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("john.smith")).thenReturn(Optional.empty());
        lenient().when(passwordEncoder.matches("oldpassword", "oldpassword")).thenReturn(true); // plain text match
        when(passwordEncoder.encode("newpassword")).thenReturn("encoded-newpassword");

        // Act
        passwordChangeService.changeLogin("john.smith", "oldpassword", "newpassword", IP);

        // Assert
        verify(traineeDao).findByUsername("john.smith");
        verify(passwordEncoder).encode("newpassword");
        assertEquals("encoded-newpassword", testTrainee.getPassword());
    }

    @Test
    public void changeLogin_shouldSignOutAllSessionsAndClearCounter_whenChanged() {
        // Arrange
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        when(passwordEncoder.encode("newpassword")).thenReturn("encoded-newpassword");

        // Act
        passwordChangeService.changeLogin("john.smith", "oldpassword", "newpassword", IP);

        // Assert: lock checked first; every refresh token and every access token up to now revoked
        InOrder inOrder = inOrder(loginAttemptService, refreshTokenService, accessTokenRevocationService);
        inOrder.verify(loginAttemptService).checkNotLocked("john.smith", IP);
        inOrder.verify(refreshTokenService).revokeAllForUser("john.smith");
        inOrder.verify(accessTokenRevocationService).revokeAllForPasswordChange("john.smith");
        inOrder.verify(loginAttemptService).recordSuccess("john.smith", IP);
        verify(accessTokenRevocationService, never()).revokeAll(anyString(), any());
        verify(loginAttemptService, never()).recordFailure(anyString(), anyString());
    }

    @Test
    public void changeLogin_shouldReturn429WithoutCheckingOldPassword_whenLocked() {
        // Arrange
        doThrow(new TooManyRequestsException("Too many failed attempts. Try again later.", 60))
                .when(loginAttemptService).checkNotLocked("john.smith", IP);

        // Act & Assert
        assertThrows(TooManyRequestsException.class,
                () -> passwordChangeService.changeLogin("john.smith", "oldpassword", "newpassword", IP));
        verifyNoInteractions(traineeDao, trainerDao, passwordEncoder, refreshTokenService, accessTokenRevocationService);
        assertEquals("oldpassword", testTrainee.getPassword());
    }

    @Test
    public void changeLogin_shouldChangeTrainerPassword_whenTrainerExists() {
        // Arrange - plain text password
        when(traineeDao.findByUsername("jane.doe")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("jane.doe")).thenReturn(Optional.of(testTrainer));
        lenient().when(passwordEncoder.matches("oldpassword", "oldpassword")).thenReturn(true); // plain text match
        when(passwordEncoder.encode("newpassword")).thenReturn("encoded-newpassword");

        // Act
        passwordChangeService.changeLogin("jane.doe", "oldpassword", "newpassword", IP);

        // Assert
        verify(trainerDao).findByUsername("jane.doe");
        verify(passwordEncoder).encode("newpassword");
        assertEquals("encoded-newpassword", testTrainer.getPassword());
    }

    @Test
    public void changeLogin_shouldThrowException_whenTraineeOldPasswordInvalid() {
        // Arrange
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        lenient().when(passwordEncoder.matches("wrongpassword", "oldpassword")).thenReturn(false);
        // trainerDao not called because exception is thrown first

        // Act & Assert
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> {
            passwordChangeService.changeLogin("john.smith", "wrongpassword", "newpassword", IP);
        });
        assertEquals("Invalid old password", ex.getMessage());
        verify(passwordEncoder, never()).encode(anyString());
        // Counts like a failed login, and nothing is revoked
        verify(loginAttemptService).recordFailure("john.smith", IP);
        verifyNoInteractions(refreshTokenService, accessTokenRevocationService);
    }

    @Test
    public void changeLogin_shouldThrowException_whenTrainerOldPasswordInvalid() {
        // Arrange
        when(traineeDao.findByUsername("jane.doe")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("jane.doe")).thenReturn(Optional.of(testTrainer));
        lenient().when(passwordEncoder.matches("wrongpassword", "oldpassword")).thenReturn(false);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            passwordChangeService.changeLogin("jane.doe", "wrongpassword", "newpassword", IP);
        });
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    public void changeLogin_shouldThrowException_whenUserNotFound() {
        // Arrange
        when(traineeDao.findByUsername("nonexistent")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("nonexistent")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            passwordChangeService.changeLogin("nonexistent", "oldpassword", "newpassword", IP);
        });
    }

    @Test
    public void changeLogin_shouldThrowException_whenDataCorruption() {
        // Arrange
        when(traineeDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainer));

        // Act & Assert
        assertThrows(IllegalStateException.class, () -> {
            passwordChangeService.changeLogin("duplicate", "oldpassword", "newpassword", IP);
        });
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    public void changeLogin_shouldThrowException_whenBothExist() {
        // Arrange - data corruption: both trainee and trainer exist with same username
        when(traineeDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainer));

        // Act & Assert
        assertThrows(IllegalStateException.class, () -> {
            passwordChangeService.changeLogin("duplicate", "oldpassword", "newpassword", IP);
        });
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    public void changeLogin_shouldWorkWithBCryptEncodedPassword() {
        // Arrange
        testTrainee.setPassword(BCRYPT_PASSWORD);
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("john.smith")).thenReturn(Optional.empty());
        lenient().when(passwordEncoder.matches("oldpassword", BCRYPT_PASSWORD)).thenReturn(true);
        when(passwordEncoder.encode("newpassword")).thenReturn("encoded-newpassword");

        // Act
        passwordChangeService.changeLogin("john.smith", "oldpassword", "newpassword", IP);

        // Assert
        verify(passwordEncoder).matches("oldpassword", BCRYPT_PASSWORD);
        assertEquals("encoded-newpassword", testTrainee.getPassword());
    }
}