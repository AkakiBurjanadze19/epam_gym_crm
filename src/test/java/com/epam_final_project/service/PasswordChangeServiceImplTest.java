package com.epam_final_project.service;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.security.PasswordMigrationService;
import com.epam_final_project.service.impl.PasswordChangeServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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

    private PasswordMigrationService passwordMigrationService;

    @InjectMocks
    private PasswordChangeServiceImpl passwordChangeService;

    private Trainee testTrainee;
    private Trainer testTrainer;
    private static final String BCRYPT_PASSWORD = "$2a$12$abcdefghijklmnopqrstuv";

    @BeforeEach
    public void setUp() {
        passwordMigrationService = new PasswordMigrationService(passwordEncoder);
        passwordChangeService = new PasswordChangeServiceImpl(traineeDao, trainerDao, passwordEncoder, passwordMigrationService);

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
        passwordChangeService.changeLogin("john.smith", "oldpassword", "newpassword");

        // Assert
        verify(traineeDao).findByUsername("john.smith");
        verify(passwordEncoder).encode("newpassword");
        assertEquals("encoded-newpassword", testTrainee.getPassword());
    }

    @Test
    public void changeLogin_shouldChangeTrainerPassword_whenTrainerExists() {
        // Arrange - plain text password
        when(traineeDao.findByUsername("jane.doe")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("jane.doe")).thenReturn(Optional.of(testTrainer));
        lenient().when(passwordEncoder.matches("oldpassword", "oldpassword")).thenReturn(true); // plain text match
        when(passwordEncoder.encode("newpassword")).thenReturn("encoded-newpassword");

        // Act
        passwordChangeService.changeLogin("jane.doe", "oldpassword", "newpassword");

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
        assertThrows(IllegalArgumentException.class, () -> {
            passwordChangeService.changeLogin("john.smith", "wrongpassword", "newpassword");
        });
        verify(passwordEncoder, never()).encode(anyString());
    }

    @Test
    public void changeLogin_shouldThrowException_whenTrainerOldPasswordInvalid() {
        // Arrange
        when(traineeDao.findByUsername("jane.doe")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("jane.doe")).thenReturn(Optional.of(testTrainer));
        lenient().when(passwordEncoder.matches("wrongpassword", "oldpassword")).thenReturn(false);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            passwordChangeService.changeLogin("jane.doe", "wrongpassword", "newpassword");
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
            passwordChangeService.changeLogin("nonexistent", "oldpassword", "newpassword");
        });
    }

    @Test
    public void changeLogin_shouldThrowException_whenDataCorruption() {
        // Arrange
        when(traineeDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainer));

        // Act & Assert
        assertThrows(IllegalStateException.class, () -> {
            passwordChangeService.changeLogin("duplicate", "oldpassword", "newpassword");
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
            passwordChangeService.changeLogin("duplicate", "oldpassword", "newpassword");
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
        passwordChangeService.changeLogin("john.smith", "oldpassword", "newpassword");

        // Assert
        verify(passwordEncoder).matches("oldpassword", BCRYPT_PASSWORD);
        assertEquals("encoded-newpassword", testTrainee.getPassword());
    }
}