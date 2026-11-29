package com.epam_final_project.service;

import com.epam_final_project.config.JwtService;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.RefreshToken;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.security.GymUserDetailsService;
import com.epam_final_project.security.LoginAttemptRepository;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.security.PasswordMigrationService;
import com.epam_final_project.security.UserType;
import com.epam_final_project.service.impl.JwtAuthServiceImpl;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.quality.Strictness;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@ExtendWith(MockitoExtension.class)
@org.mockito.junit.jupiter.MockitoSettings(strictness = Strictness.LENIENT)
public class JwtAuthServiceImplTest {

    @Mock
    private TrainerDao trainerDao;

    @Mock
    private TraineeDao traineeDao;

    @Mock
    private RefreshTokenService refreshTokenService;

    @Mock
    private LoginAttemptRepository loginAttemptRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    // Use real instances for classes that can't be mocked with inline mocks
    private BusinessMetrics businessMetrics;
    private JwtService jwtService;
    private PasswordMigrationService passwordMigrationService;
    private GymUserDetailsService userDetailsService;
    private LoginAttemptService loginAttemptService;

    private JwtAuthServiceImpl jwtAuthService;

    private LoginRequestDto loginRequest;
    private UserDetails traineeUserDetails;
    private UserDetails trainerUserDetails;

    @BeforeEach
    public void setUp() {
        loginRequest = new LoginRequestDto();
        loginRequest.setUsername("testuser");
        loginRequest.setPassword("password123");

        traineeUserDetails = new User("trainee.user", "password", Collections.emptyList());
        trainerUserDetails = new User("trainer.user", "password", Collections.emptyList());

        // Use real JwtService with test secret
        jwtService = new JwtService(
                "test-secret-key-for-testing-purposes-only-32-chars-min",
                3600000L, // 1 hour
                604800000L // 7 days
        );

        // Use real BusinessMetrics with simple registry
        businessMetrics = new BusinessMetrics(new SimpleMeterRegistry());

        // Use real PasswordMigrationService with mocked PasswordEncoder (injected via @Mock)
        passwordMigrationService = new PasswordMigrationService(passwordEncoder);

        // Use real GymUserDetailsService with mocked DAOs and real PasswordMigrationService
        userDetailsService = new GymUserDetailsService(traineeDao, trainerDao, passwordMigrationService);

        // Use real LoginAttemptService with mocked repository
        loginAttemptService = new LoginAttemptService(loginAttemptRepository, 3, 5);

        // Need to inject manually since @InjectMocks won't work for non-mocked
        jwtAuthService = new JwtAuthServiceImpl(
                trainerDao, businessMetrics, jwtService, userDetailsService, loginAttemptService, refreshTokenService);
    }

    @Test
    public void login_shouldThrowException_whenAccountLocked() {
        // Arrange - set up the repository to return a locked attempt
        com.epam_final_project.security.LoginAttempt attempt =
                new com.epam_final_project.security.LoginAttempt("testuser");
        attempt.setFailedAttempts(3);
        attempt.setLockedUntil(LocalDateTime.now().plusMinutes(10));
        when(loginAttemptRepository.findByUsername("testuser")).thenReturn(Optional.of(attempt));

        // Act & Assert
        assertThrows(IllegalStateException.class, () -> {
            jwtAuthService.login(loginRequest);
        });
        verify(loginAttemptRepository).findByUsername("testuser");
    }

    @Test
    public void login_shouldThrowException_whenInvalidPassword() {
        // Arrange - no lockout
        when(loginAttemptRepository.findByUsername("testuser")).thenReturn(Optional.empty());
        when(traineeDao.findByUsername("testuser")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("testuser")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            jwtAuthService.login(loginRequest);
        });
        verify(loginAttemptRepository).save(any()); // recordFailedAttempt saves
    }

    @Test
    public void login_shouldReturnTokens_whenValidTraineeCredentials() {
        // Arrange - no lockout
        when(loginAttemptRepository.findByUsername("trainee.user")).thenReturn(Optional.empty());

        // For plain text password in DB, verifyAndMigrate does plain text comparison
        // So stored password must equal raw password
        com.epam_final_project.domain.Trainee trainee =
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "password123", true, java.time.LocalDate.now(), "address");
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());
        when(refreshTokenService.hashToken("valid-refresh-token")).thenReturn("refresh-token-hash");
        doNothing().when(refreshTokenService).storeRefreshToken(anyString(), eq("trainee.user"), any());

        // Act - use a login request with matching username
        LoginRequestDto request = new LoginRequestDto();
        request.setUsername("trainee.user");
        request.setPassword("password123");
        LoginResponseDto response = jwtAuthService.login(request);

        // Assert
        assertNotNull(response);
        assertNotNull(response.getToken());
        assertNotNull(response.getRefreshToken());
        assertEquals("Bearer", response.getTokenType());
        assertEquals(3600, response.getExpiresIn()); // 3600000 / 1000
        assertEquals(UserType.TRAINEE, response.getUserType());
        verify(loginAttemptRepository).deleteByUsername("trainee.user"); // resetFailedAttempts
    }

    @Test
    public void login_shouldReturnTokens_whenValidTrainerCredentials() {
        // Arrange - no lockout
        when(loginAttemptRepository.findByUsername("trainer.user")).thenReturn(Optional.empty());

        // Set up passwordEncoder to return true for password match (BCrypt password in DB)
        when(passwordEncoder.matches("password123", "$2a$12$abcdefghijklmnopqrstuv")).thenReturn(true);

        when(traineeDao.findByUsername("trainer.user")).thenReturn(Optional.empty());
        com.epam_final_project.domain.TrainingType trainingType = new com.epam_final_project.domain.TrainingType("YOGA");
        com.epam_final_project.domain.Trainer trainer =
                new com.epam_final_project.domain.Trainer("Jane", "Doe", "trainer.user", "$2a$12$abcdefghijklmnopqrstuv", true, trainingType);
        when(trainerDao.findByUsername("trainer.user")).thenReturn(Optional.of(trainer));
        when(refreshTokenService.hashToken("valid-refresh-token")).thenReturn("refresh-token-hash");
        doNothing().when(refreshTokenService).storeRefreshToken(anyString(), eq("trainer.user"), any());

        // Act
        LoginRequestDto trainerRequest = new LoginRequestDto();
        trainerRequest.setUsername("trainer.user");
        trainerRequest.setPassword("password123");
        LoginResponseDto response = jwtAuthService.login(trainerRequest);

        // Assert
        assertNotNull(response);
        assertEquals(UserType.TRAINER, response.getUserType());
        verify(loginAttemptRepository).deleteByUsername("trainer.user"); // resetFailedAttempts
    }

    @Test
    public void login_shouldReturnTokens_whenValidTraineeCredentialsWithBCrypt() {
        // Arrange - no lockout, BCrypt encoded password in DB
        when(loginAttemptRepository.findByUsername("trainee.user")).thenReturn(Optional.empty());

        // Set up passwordEncoder to return true for BCrypt password match
        when(passwordEncoder.matches("password123", "$2a$12$abcdefghijklmnopqrstuv")).thenReturn(true);

        com.epam_final_project.domain.Trainee trainee =
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "$2a$12$abcdefghijklmnopqrstuv", true, java.time.LocalDate.now(), "address");
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());
        when(refreshTokenService.hashToken("valid-refresh-token")).thenReturn("refresh-token-hash");
        doNothing().when(refreshTokenService).storeRefreshToken(anyString(), eq("trainee.user"), any());

        // Act - use a login request with matching username
        LoginRequestDto request = new LoginRequestDto();
        request.setUsername("trainee.user");
        request.setPassword("password123");
        LoginResponseDto response = jwtAuthService.login(request);

        // Assert
        assertNotNull(response);
        assertEquals(UserType.TRAINEE, response.getUserType());
        verify(loginAttemptRepository).deleteByUsername("trainee.user");
    }

    @Test
    public void refreshToken_shouldThrowException_whenInvalidRefreshTokenType() {
        // Arrange
        RefreshTokenRequestDto request = new RefreshTokenRequestDto();
        // Pass an access token instead of refresh token
        String accessToken = jwtService.generateToken(traineeUserDetails);
        request.setRefreshToken(accessToken);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            jwtAuthService.refreshToken(request);
        });
    }

    @Test
    public void refreshToken_shouldThrowException_whenTokenRevoked() {
        // Arrange
        RefreshTokenRequestDto request = new RefreshTokenRequestDto();
        String refreshToken = jwtService.generateRefreshToken(traineeUserDetails);
        request.setRefreshToken(refreshToken);

        // Set up DAOs to return user for the username in the token
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "$2a$12$abcdefghijklmnopqrstuv", true, java.time.LocalDate.now(), "address")));
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());

        when(refreshTokenService.hashToken(refreshToken)).thenReturn("revoked-hash");
        when(refreshTokenService.validateAndRotate("revoked-hash", "trainee.user")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            jwtAuthService.refreshToken(request);
        });
    }

    @Test
    public void refreshToken_shouldReturnNewTokens_whenValidRefreshToken() {
        // Arrange
        RefreshTokenRequestDto request = new RefreshTokenRequestDto();
        String validRefreshToken = jwtService.generateRefreshToken(traineeUserDetails);
        request.setRefreshToken(validRefreshToken);

        // Set up DAOs to return user for the username in the token
        com.epam_final_project.domain.Trainee trainee =
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "$2a$12$abcdefghijklmnopqrstuv", true, java.time.LocalDate.now(), "address");
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());

        // Use thenAnswer to return different values for first and subsequent calls
        when(refreshTokenService.hashToken(validRefreshToken)).thenReturn("valid-hash");
        when(refreshTokenService.validateAndRotate("valid-hash", "trainee.user")).thenReturn(Optional.of(new RefreshToken("new-refresh-hash", "trainee.user", LocalDateTime.now().plusDays(7))));
        // For the second hashToken call (on the new refresh token), use a custom answer
        when(refreshTokenService.hashToken(anyString())).thenAnswer(invocation -> {
            String arg = invocation.getArgument(0);
            if (validRefreshToken.equals(arg)) {
                return "valid-hash";
            }
            return "new-refresh-hash";
        });
        doNothing().when(refreshTokenService).storeRefreshToken(anyString(), eq("trainee.user"), any());

        // Act
        LoginResponseDto response = jwtAuthService.refreshToken(request);

        // Assert
        assertNotNull(response);
        assertNotNull(response.getToken());
        assertNotNull(response.getRefreshToken());
        assertEquals(UserType.TRAINEE, response.getUserType());
    }

    @Test
    public void logout_shouldRevokeTokensAndResetAttempts() {
        // Arrange
        doNothing().when(refreshTokenService).revokeAllForUser("testuser");

        // Act
        jwtAuthService.logout("testuser");

        // Assert
        verify(refreshTokenService).revokeAllForUser("testuser");
        verify(loginAttemptRepository).deleteByUsername("testuser");
    }
}