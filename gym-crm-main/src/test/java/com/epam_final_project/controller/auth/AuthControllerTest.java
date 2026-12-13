package com.epam_final_project.controller.auth;

import com.epam_final_project.controller.AuthController;
import com.epam_final_project.common.security.UserType;
import com.epam_final_project.dto.auth.request.ChangeLoginRequestDto;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.exception.GlobalExceptionHandler;
import com.epam_final_project.exception.TooManyRequestsException;
import com.epam_final_project.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
public class AuthControllerTest {
    @Mock
    private AuthService authService;

    @InjectMocks
    private AuthController authController;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

    /** MockMvc's default remote address */
    private static final String CLIENT_IP = "127.0.0.1";

    @BeforeEach
    public void setUp() {
        objectMapper = new ObjectMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(authController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    public void successfulLogin_shouldReturn200() throws Exception {
        String username = "Joel.Miller";
        String password = "secret";

        LoginRequestDto request = new LoginRequestDto(username, password);
        LoginResponseDto response = new LoginResponseDto("access-token", "refresh-token", "Bearer", 3600, UserType.TRAINEE);

        when(authService.login(request, CLIENT_IP)).thenReturn(response);

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    public void unsuccessfulLogin_shouldReturn401() throws Exception {
        String username = "Random.Random";
        String password = "wrong";

        LoginRequestDto request = new LoginRequestDto(username, password);

        when(authService.login(request, CLIENT_IP)).thenThrow(new org.springframework.security.authentication.BadCredentialsException("Invalid credentials"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    public void changePassword_shouldReturn200_whenValidRequest() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto("oldSecret", "newSecret");

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        doNothing().when(authService).changeLogin("john.smith", "oldSecret", "newSecret", CLIENT_IP);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reloginRequired").value(true))
                .andExpect(jsonPath("$.message").value(
                        "Password changed. All sessions were signed out; log in again with the new password."));
    }

    @Test
    public void changePassword_shouldReturn400_whenInvalidOldPassword() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto("wrongOldPassword", "newSecret");

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        doThrow(new IllegalArgumentException("Invalid old password"))
                .when(authService).changeLogin("john.smith", "wrongOldPassword", "newSecret", CLIENT_IP);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void changePassword_shouldReturn400_whenOldPasswordIsMissing() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto(null, "newSecret");

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void changePassword_shouldReturn400_whenNewPasswordIsMissing() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto("oldSecret", null);

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void login_shouldReturn429WithRetryAfter_whenLocked() throws Exception {
        LoginRequestDto request = new LoginRequestDto("Random.Random", "secret");
        when(authService.login(request, CLIENT_IP))
                .thenThrow(new TooManyRequestsException("Too many failed attempts. Try again later.", 299));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "299"))
                .andExpect(jsonPath("$.message").value("Too many failed attempts. Try again later."));
    }

    @Test
    public void login_shouldPassTheRemoteAddress_notXForwardedFor() throws Exception {
        LoginRequestDto request = new LoginRequestDto("Joel.Miller", "secret");
        when(authService.login(request, "10.1.2.3"))
                .thenReturn(new LoginResponseDto("a", "r", "Bearer", 3600, UserType.TRAINEE));

        mockMvc.perform(post("/api/auth/login")
                        .with(r -> { r.setRemoteAddr("10.1.2.3"); return r; })
                        .header("X-Forwarded-For", "203.0.113.9")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @CsvSource({
            "short, New password must be at least 8 characters",
            "oldSecret, New password must differ from the old password",
            "0123456789012345678901234567890123456789012345678901234567890123456789012, New password must be at most 72 bytes (UTF-8)",
            // 25 characters, but 75 bytes in UTF-8
            "€€€€€€€€€€€€€€€€€€€€€€€€€, New password must be at most 72 bytes (UTF-8)"
    })
    public void changePassword_shouldReturn400WithFieldError_whenNewPasswordBreaksPolicy(String newPassword, String message)
            throws Exception {
        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeLoginRequestDto("oldSecret", newPassword)))
                        .principal(authentication))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.newPassword").value(message));

        verifyNoInteractions(authService);
    }

    @Test
    public void changePassword_shouldReturn429WithRetryAfter_whenLocked() throws Exception {
        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);
        doThrow(new TooManyRequestsException("Too many failed attempts. Try again later.", 42))
                .when(authService).changeLogin("john.smith", "oldSecret", "newSecret", CLIENT_IP);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeLoginRequestDto("oldSecret", "newSecret")))
                        .principal(authentication))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "42"));
    }
}
