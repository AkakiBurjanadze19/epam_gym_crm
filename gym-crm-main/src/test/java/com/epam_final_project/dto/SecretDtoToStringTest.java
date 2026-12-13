package com.epam_final_project.dto;

import com.epam_final_project.common.security.UserType;
import com.epam_final_project.dto.auth.request.ChangeLoginRequestDto;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.dto.trainee.response.TraineeRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.TrainerRegistrationResponseDto;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * DTOs carrying passwords or tokens mask them in toString(), so logging one by accident leaks nothing.
 */
class SecretDtoToStringTest {

    private static final String SECRET = "s3cr3t-Value";
    private static final String OTHER_SECRET = "an0ther-Value";

    @Test
    void loginRequest_shouldMaskPassword() {
        String text = new LoginRequestDto("John.Doe", SECRET).toString();

        assertEquals("LoginRequestDto[username=John.Doe, password=***]", text);
        assertFalse(text.contains(SECRET));
    }

    @Test
    void changeLoginRequest_shouldMaskBothPasswords() {
        String text = new ChangeLoginRequestDto(SECRET, OTHER_SECRET).toString();

        assertEquals("ChangeLoginRequestDto[oldPassword=***, newPassword=***]", text);
        assertFalse(text.contains(SECRET));
        assertFalse(text.contains(OTHER_SECRET));
    }

    @Test
    void refreshTokenRequest_shouldMaskToken() {
        String text = new RefreshTokenRequestDto(SECRET).toString();

        assertEquals("RefreshTokenRequestDto[refreshToken=***]", text);
        assertFalse(text.contains(SECRET));
    }

    @Test
    void loginResponse_shouldMaskBothTokens() {
        String text = new LoginResponseDto(SECRET, OTHER_SECRET, 3600L, UserType.TRAINEE).toString();

        assertEquals("LoginResponseDto[token=***, refreshToken=***, tokenType=Bearer, expiresIn=3600, userType=TRAINEE]",
                text);
        assertFalse(text.contains(SECRET));
        assertFalse(text.contains(OTHER_SECRET));
    }

    @Test
    void traineeRegistrationResponse_shouldMaskPassword() {
        String text = new TraineeRegistrationResponseDto("John.Doe", SECRET).toString();

        assertEquals("TraineeRegistrationResponseDto[username=John.Doe, password=***]", text);
        assertFalse(text.contains(SECRET));
    }

    @Test
    void trainerRegistrationResponse_shouldMaskPassword() {
        String text = new TrainerRegistrationResponseDto("Jane.Roe", SECRET).toString();

        assertEquals("TrainerRegistrationResponseDto[username=Jane.Roe, password=***]", text);
        assertFalse(text.contains(SECRET));
    }

    @Test
    void maskedToString_shouldNotChangeAccessorsOrEquality() {
        LoginRequestDto request = new LoginRequestDto("John.Doe", SECRET);

        assertEquals(SECRET, request.password());
        assertEquals(new LoginRequestDto("John.Doe", SECRET), request);
    }
}
