package com.epam_final_project.service;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.common.security.UserType;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.RefreshToken;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.exception.TooManyRequestsException;
import com.epam_final_project.metrics.BusinessMetrics;
import com.epam_final_project.security.AccessTokenRevocationService;
import com.epam_final_project.security.GymUserDetailsService;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.security.PasswordMigrationService;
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
    private AccessTokenRevocationService accessTokenRevocationService;

    @Mock
    private LoginAttemptService loginAttemptService;

    @Mock
    private PasswordEncoder passwordEncoder;

    // Use real instances for classes that can't be mocked with inline mocks
    private BusinessMetrics businessMetrics;
    private JwtService jwtService;
    private PasswordMigrationService passwordMigrationService;
    private GymUserDetailsService userDetailsService;

    private JwtAuthServiceImpl jwtAuthService;

    private static final String IP = "10.0.0.1";

    private LoginRequestDto loginRequest;
    private UserDetails traineeUserDetails;
    private UserDetails trainerUserDetails;

    @BeforeEach
    public void setUp() {
        loginRequest = new LoginRequestDto("testuser", "password123");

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

        // Need to inject manually since @InjectMocks won't work for non-mocked
        jwtAuthService = new JwtAuthServiceImpl(
                trainerDao, businessMetrics, jwtService, userDetailsService, loginAttemptService, refreshTokenService,
                accessTokenRevocationService);
    }

    @Test
    public void login_shouldReturn429WithoutCheckingPassword_whenLocked() {
        // Arrange
        doThrow(new TooManyRequestsException("Too many failed attempts. Try again later.", 120))
                .when(loginAttemptService).checkNotLocked("testuser", IP);

        // Act & Assert
        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> jwtAuthService.login(loginRequest, IP));
        assertEquals(120, ex.getRetryAfterSeconds());
        verifyNoInteractions(traineeDao, trainerDao, refreshTokenService);
        verify(loginAttemptService, never()).recordFailure(anyString(), anyString());
    }

    @Test
    public void login_shouldRecordFailureForUsernameAndIp_whenInvalidPassword() {
        // Arrange - unknown user
        when(traineeDao.findByUsername("testuser")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("testuser")).thenReturn(Optional.empty());

        // Act & Assert
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> jwtAuthService.login(loginRequest, IP));
        assertEquals("Invalid username or password", ex.getMessage());
        verify(loginAttemptService).recordFailure("testuser", IP);
        verify(loginAttemptService, never()).recordSuccess(anyString(), anyString());
    }

    @Test
    public void login_shouldReturn429AndIssueNoToken_inTheSecondAllSessionsWereRevoked() {
        // Arrange: valid credentials, but the password was changed (inclusive cutoff) in this second
        com.epam_final_project.domain.Trainee trainee =
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "password123", true, java.time.LocalDate.now(), "address");
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(trainee));
        when(accessTokenRevocationService.secondsUntilNewTokensAccepted("trainee.user")).thenReturn(1L);

        // Act & Assert
        TooManyRequestsException ex = assertThrows(TooManyRequestsException.class,
                () -> jwtAuthService.login(new LoginRequestDto("trainee.user", "password123"), IP));
        assertEquals(1, ex.getRetryAfterSeconds());
        verify(refreshTokenService, never()).storeRefreshToken(anyString(), anyString(), any());
    }

    @Test
    public void login_shouldReturnTokens_whenValidTraineeCredentials() {
        // Arrange - no lockout

        // For plain text password in DB, verifyAndMigrate does plain text comparison
        // So stored password must equal raw password
        com.epam_final_project.domain.Trainee trainee =
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "password123", true, java.time.LocalDate.now(), "address");
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());
        when(refreshTokenService.hashToken("valid-refresh-token")).thenReturn("refresh-token-hash");
        doNothing().when(refreshTokenService).storeRefreshToken(anyString(), eq("trainee.user"), any());

        // Act - use a login request with matching username
        LoginRequestDto request = new LoginRequestDto("trainee.user", "password123");
        LoginResponseDto response = jwtAuthService.login(request, IP);

        // Assert
        assertNotNull(response);
        assertNotNull(response.token());
        assertNotNull(response.refreshToken());
        assertEquals("Bearer", response.tokenType());
        assertEquals(3600, response.expiresIn()); // 3600000 / 1000
        assertEquals(UserType.TRAINEE, response.userType());
        verify(loginAttemptService).recordSuccess("trainee.user", IP);
    }

    @Test
    public void login_shouldReturnTokens_whenValidTrainerCredentials() {
        // Arrange - no lockout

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
        LoginRequestDto trainerRequest = new LoginRequestDto("trainer.user", "password123");
        LoginResponseDto response = jwtAuthService.login(trainerRequest, IP);

        // Assert
        assertNotNull(response);
        assertEquals(UserType.TRAINER, response.userType());
        verify(loginAttemptService).recordSuccess("trainer.user", IP);
    }

    @Test
    public void login_shouldReturnTokens_whenValidTraineeCredentialsWithBCrypt() {
        // Arrange - no lockout, BCrypt encoded password in DB

        // Set up passwordEncoder to return true for BCrypt password match
        when(passwordEncoder.matches("password123", "$2a$12$abcdefghijklmnopqrstuv")).thenReturn(true);

        com.epam_final_project.domain.Trainee trainee =
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "$2a$12$abcdefghijklmnopqrstuv", true, java.time.LocalDate.now(), "address");
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());
        when(refreshTokenService.hashToken("valid-refresh-token")).thenReturn("refresh-token-hash");
        doNothing().when(refreshTokenService).storeRefreshToken(anyString(), eq("trainee.user"), any());

        // Act - use a login request with matching username
        LoginRequestDto request = new LoginRequestDto("trainee.user", "password123");
        LoginResponseDto response = jwtAuthService.login(request, IP);

        // Assert
        assertNotNull(response);
        assertEquals(UserType.TRAINEE, response.userType());
        verify(loginAttemptService).recordSuccess("trainee.user", IP);
    }

    @Test
    public void refreshToken_shouldThrowException_whenInvalidRefreshTokenType() {
        // Arrange
        // Pass an access token instead of refresh token
        String accessToken = jwtService.generateToken(traineeUserDetails);
        RefreshTokenRequestDto request = new RefreshTokenRequestDto(accessToken);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            jwtAuthService.refreshToken(request);
        });
    }

    @Test
    public void refreshToken_shouldThrowException_whenTokenRevoked() {
        // Arrange
        String refreshToken = jwtService.generateRefreshToken(traineeUserDetails);
        RefreshTokenRequestDto request = new RefreshTokenRequestDto(refreshToken);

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
    public void refreshToken_shouldRejectTokenIssuedBeforeCutoff_withoutReuseDetection() {
        // Arrange: e.g. the token of a deleted account whose username now belongs to a new account
        String refreshToken = jwtService.generateRefreshToken(traineeUserDetails);
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "$2a$12$abcdefghijklmnopqrstuv", true, java.time.LocalDate.now(), "address")));
        when(accessTokenRevocationService.isRevoked(isNull(), eq("trainee.user"), eq(jwtService.extractIssuedAt(refreshToken))))
                .thenReturn(true);

        // Act
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> jwtAuthService.refreshToken(new RefreshTokenRequestDto(refreshToken)));

        // Assert: 400 with the usual message, and the current account's tokens are left alone
        assertEquals("Invalid refresh token: Refresh token revoked or reused - please login again", ex.getMessage());
        verify(refreshTokenService, never()).validateAndRotate(anyString(), anyString());
        verify(refreshTokenService, never()).revokeAllForUser(anyString());
    }

    @Test
    public void refreshToken_shouldReturnNewTokens_whenValidRefreshToken() {
        // Arrange
        String validRefreshToken = jwtService.generateRefreshToken(traineeUserDetails);
        RefreshTokenRequestDto request = new RefreshTokenRequestDto(validRefreshToken);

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
        assertNotNull(response.token());
        assertNotNull(response.refreshToken());
        assertEquals(UserType.TRAINEE, response.userType());
    }

    @Test
    public void refreshToken_shouldNotWrapUnexpectedErrorsAsBadRequest() {
        // Arrange: a valid, unrevoked refresh token, but storing the rotated token fails in the DB
        String validRefreshToken = jwtService.generateRefreshToken(traineeUserDetails);
        RefreshTokenRequestDto request = new RefreshTokenRequestDto(validRefreshToken);
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.of(
                new com.epam_final_project.domain.Trainee("John", "Smith", "trainee.user", "$2a$12$abcdefghijklmnopqrstuv", true, java.time.LocalDate.now(), "address")));
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());
        when(refreshTokenService.hashToken(anyString())).thenReturn("some-hash");
        when(refreshTokenService.validateAndRotate("some-hash", "trainee.user"))
                .thenReturn(Optional.of(new RefreshToken("some-hash", "trainee.user", LocalDateTime.now().plusDays(7))));
        doThrow(new org.springframework.dao.DataIntegrityViolationException("duplicate key value violates unique constraint"))
                .when(refreshTokenService).storeRefreshToken(anyString(), eq("trainee.user"), any());

        // Act + Assert: propagates unchanged (-> generic 500), not as a 400 echoing the SQL error
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jwtAuthService.refreshToken(request));
    }

    @Test
    public void refreshToken_shouldNotEchoLibraryMessages() {
        // Arrange: a validly signed refresh token for a user that no longer exists
        String refreshToken = jwtService.generateRefreshToken(traineeUserDetails);
        when(traineeDao.findByUsername("trainee.user")).thenReturn(Optional.empty());
        when(trainerDao.findByUsername("trainee.user")).thenReturn(Optional.empty());

        // Act
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> jwtAuthService.refreshToken(new RefreshTokenRequestDto(refreshToken)));

        // Assert: fixed text instead of "User not found: trainee.user"
        assertEquals("Invalid refresh token: Malformed, expired or unknown token", ex.getMessage());
    }

    @Test
    public void refreshToken_shouldRejectGarbage_withFixedMessage() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> jwtAuthService.refreshToken(new RefreshTokenRequestDto("not-a-jwt")));

        assertEquals("Invalid refresh token: Malformed, expired or not a refresh token", ex.getMessage());
    }

    @Test
    public void logout_shouldRevokeTokens_butNotClearFailedLoginCounters() {
        // Arrange
        doNothing().when(refreshTokenService).revokeAllForUser("testuser");

        // Act
        jwtAuthService.logout("testuser", "access-token");

        // Assert: a token proves no knowledge of the password, so it can't reset a guessing count
        verify(refreshTokenService).revokeAllForUser("testuser");
        verify(accessTokenRevocationService).revokeAll("testuser", "access-token");
        verifyNoInteractions(loginAttemptService);
    }
}