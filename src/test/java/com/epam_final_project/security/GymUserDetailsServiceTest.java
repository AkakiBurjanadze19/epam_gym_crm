package com.epam_final_project.security;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class GymUserDetailsServiceTest {

    @Mock
    private TraineeDao traineeDao;

    @Mock
    private TrainerDao trainerDao;

    @Mock
    private PasswordEncoder passwordEncoder;

    private PasswordMigrationService passwordMigrationService;

    @InjectMocks
    private GymUserDetailsService gymUserDetailsService;

    private Trainee testTrainee;
    private Trainer testTrainer;
    private static final String BCRYPT_PASSWORD = "$2a$12$abcdefghijklmnopqrstuv"; // Valid BCrypt hash format

    @BeforeEach
    public void setUp() {
        passwordMigrationService = new PasswordMigrationService(passwordEncoder);
        gymUserDetailsService = new GymUserDetailsService(traineeDao, trainerDao, passwordMigrationService);

        testTrainee = new Trainee();
        testTrainee.setUsername("john.smith");
        testTrainee.setPassword(BCRYPT_PASSWORD); // BCrypt encoded password
        testTrainee.setFirstName("John");
        testTrainee.setLastName("Smith");

        testTrainer = new Trainer();
        testTrainer.setUsername("jane.doe");
        testTrainer.setPassword(BCRYPT_PASSWORD); // BCrypt encoded password
        testTrainer.setFirstName("Jane");
        testTrainer.setLastName("Doe");
    }

    @Test
    public void loadUserByUsername_shouldReturnTraineeUserDetails_whenTraineeExists() {
        // Arrange
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        // Trainer DAO should NOT be called when trainee is found

        // Act
        UserDetails userDetails = gymUserDetailsService.loadUserByUsername("john.smith");

        // Assert
        assertNotNull(userDetails);
        assertEquals("john.smith", userDetails.getUsername());
        assertEquals(BCRYPT_PASSWORD, userDetails.getPassword());
        verify(traineeDao).findByUsername("john.smith");
        verify(trainerDao, never()).findByUsername(anyString());
    }

    @Test
    public void loadUserByUsername_shouldReturnTrainerUserDetails_whenTrainerExists() {
        // Arrange
        when(traineeDao.findByUsername("jane.doe")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("jane.doe")).thenReturn(Optional.of(testTrainer));

        // Act
        UserDetails userDetails = gymUserDetailsService.loadUserByUsername("jane.doe");

        // Assert
        assertNotNull(userDetails);
        assertEquals("jane.doe", userDetails.getUsername());
        assertEquals(BCRYPT_PASSWORD, userDetails.getPassword());
        verify(traineeDao).findByUsername("jane.doe");
        verify(trainerDao).findByUsername("jane.doe");
    }

    @Test
    public void loadUserByUsername_shouldThrowUsernameNotFoundException_whenUserNotFound() {
        // Arrange
        when(traineeDao.findByUsername("nonexistent")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("nonexistent")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(UsernameNotFoundException.class, () -> {
            gymUserDetailsService.loadUserByUsername("nonexistent");
        });
        verify(traineeDao).findByUsername("nonexistent");
        verify(trainerDao).findByUsername("nonexistent");
    }

    @Test
    public void verifyAndMigratePassword_shouldReturnTrue_whenTraineePasswordValid() {
        // Arrange - BCrypt encoded password
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("john.smith")).thenReturn(Optional.empty());
        when(passwordEncoder.matches("password123", BCRYPT_PASSWORD)).thenReturn(true);

        // Act
        boolean result = gymUserDetailsService.verifyAndMigratePassword("john.smith", "password123");

        // Assert
        assertTrue(result);
        verify(passwordEncoder).matches("password123", BCRYPT_PASSWORD);
    }

    @Test
    public void verifyAndMigratePassword_shouldReturnTrue_whenTrainerPasswordValid() {
        // Arrange - BCrypt encoded password
        when(traineeDao.findByUsername("jane.doe")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("jane.doe")).thenReturn(Optional.of(testTrainer));
        when(passwordEncoder.matches("password456", BCRYPT_PASSWORD)).thenReturn(true);

        // Act
        boolean result = gymUserDetailsService.verifyAndMigratePassword("jane.doe", "password456");

        // Assert
        assertTrue(result);
        verify(passwordEncoder).matches("password456", BCRYPT_PASSWORD);
    }

    @Test
    public void verifyAndMigratePassword_shouldReturnFalse_whenPasswordInvalid() {
        // Arrange - BCrypt encoded password
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        when(passwordEncoder.matches("wrongpassword", BCRYPT_PASSWORD)).thenReturn(false);

        // Act
        boolean result = gymUserDetailsService.verifyAndMigratePassword("john.smith", "wrongpassword");

        // Assert
        assertFalse(result);
    }

    @Test
    public void verifyAndMigratePassword_shouldReturnFalse_whenUserNotFound() {
        // Arrange
        when(traineeDao.findByUsername("nonexistent")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("nonexistent")).thenReturn(Optional.empty());

        // Act
        boolean result = gymUserDetailsService.verifyAndMigratePassword("nonexistent", "anypassword");

        // Assert
        assertFalse(result);
        verify(passwordEncoder, never()).matches(anyString(), anyString());
    }

    @Test
    public void verifyAndMigratePassword_shouldPreferTrainee_whenBothExist() {
        // Arrange - data corruption scenario with BCrypt encoded password
        when(traineeDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("duplicate")).thenReturn(Optional.of(testTrainer));
        when(passwordEncoder.matches("password123", BCRYPT_PASSWORD)).thenReturn(true);

        // Act
        boolean result = gymUserDetailsService.verifyAndMigratePassword("duplicate", "password123");

        // Assert
        assertTrue(result);
        verify(passwordEncoder).matches("password123", BCRYPT_PASSWORD);
        // Trainer should not be checked
    }

    @Test
    public void verifyAndMigratePassword_shouldMigratePlainTextPassword() {
        // Arrange - plain text password (not BCrypt)
        testTrainee.setPassword("plainpassword"); // Plain text password
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(testTrainee));
        when(trainerDao.findByUsername("john.smith")).thenReturn(Optional.empty());
        when(passwordEncoder.encode("plainpassword")).thenReturn("bcrypt-hash");

        // Act
        boolean result = gymUserDetailsService.verifyAndMigratePassword("john.smith", "plainpassword");

        // Assert
        assertTrue(result);
        verify(passwordEncoder).encode("plainpassword");
        assertEquals("bcrypt-hash", testTrainee.getPassword());
    }
}