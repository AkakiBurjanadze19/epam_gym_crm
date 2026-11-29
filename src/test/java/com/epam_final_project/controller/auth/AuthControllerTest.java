package com.epam_final_project.controller.auth;

import com.epam_final_project.dto.auth.request.ChangeLoginRequestDto;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.exception.GlobalExceptionHandler;
import com.epam_final_project.service.AuthService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
public class AuthControllerTest {
    @Mock
    private AuthService authService;

    @InjectMocks
    private AuthController authController;

    private MockMvc mockMvc;
    private ObjectMapper objectMapper;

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
        LoginResponseDto response = new LoginResponseDto("access-token", "refresh-token", "Bearer", 3600, com.epam_final_project.security.UserType.TRAINEE);

        when(authService.login(request)).thenReturn(response);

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

        when(authService.login(request)).thenThrow(new org.springframework.security.authentication.BadCredentialsException("Invalid credentials"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    public void changePassword_shouldReturn200_whenValidRequest() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto();
        request.setOldPassword("oldSecret");
        request.setNewPassword("newSecret");

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        doNothing().when(authService).changeLogin("john.smith", "oldSecret", "newSecret");

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isOk());
    }

    @Test
    public void changePassword_shouldReturn400_whenInvalidOldPassword() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto();
        request.setOldPassword("wrongOldPassword");
        request.setNewPassword("newSecret");

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        doThrow(new IllegalArgumentException("Invalid old password"))
                .when(authService).changeLogin("john.smith", "wrongOldPassword", "newSecret");

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void changePassword_shouldReturn400_whenOldPasswordIsMissing() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto();
        request.setNewPassword("newSecret");

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isBadRequest());
    }

    @Test
    public void changePassword_shouldReturn400_whenNewPasswordIsMissing() throws Exception {
        ChangeLoginRequestDto request = new ChangeLoginRequestDto();
        request.setOldPassword("oldSecret");

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        mockMvc.perform(put("/api/auth/password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request))
                        .principal(authentication))
                .andExpect(status().isBadRequest());
    }
}