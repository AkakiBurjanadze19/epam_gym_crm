package com.epam_final_project.controller.auth;

import com.epam_final_project.dto.auth.request.ChangeLoginRequestDto;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.service.AuthService;
import io.micrometer.core.annotation.Timed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Authentication", description = "Authentication APIs")
@SecurityRequirement(name = "bearerAuth")
public class AuthController {
    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @Timed(value = "gym.api.request.latency", description = "Login latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Login with username and password",
            description = "Authenticates a trainee or trainer using username and password. Returns JWT token on success.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Authentication successful",
                    content = @Content(schema = @Schema(implementation = LoginResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Invalid username or password or account locked",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "400", description = "Username and password are required",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    public ResponseEntity<LoginResponseDto> login(@Valid @RequestBody LoginRequestDto request) {
        LoginResponseDto response = authService.login(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/refresh")
    @Timed(value = "gym.api.request.latency", description = "Token refresh latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Refresh access token",
            description = "Generates a new access token using a valid refresh token.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Token refreshed successfully",
                    content = @Content(schema = @Schema(implementation = LoginResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Invalid or expired refresh token",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "400", description = "Refresh token is required",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    public ResponseEntity<LoginResponseDto> refreshToken(@Valid @RequestBody RefreshTokenRequestDto request) {
        LoginResponseDto response = authService.refreshToken(request);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/logout")
    @Timed(value = "gym.api.request.latency", description = "Logout latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Logout",
            description = "Logs out the current user. For stateless JWT, this is primarily a client-side operation.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Logged out successfully"),
            @ApiResponse(responseCode = "401", description = "Not authenticated",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    public ResponseEntity<Void> logout(Authentication authentication) {
        if (authentication != null) {
            authService.logout(authentication.getName());
        }
        return ResponseEntity.ok().build();
    }

    @PutMapping("/password")
    @Timed(value = "gym.api.request.latency", description = "Change password latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Change password",
            description = "Changes the password for the authenticated trainee or trainer. Requires current password for verification.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Password changed successfully"),
            @ApiResponse(responseCode = "400", description = "Invalid request - missing parameters, validation failed, or invalid old password",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated or invalid old password",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "404", description = "User not found",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody ChangeLoginRequestDto request,
            Authentication authentication
    ) {
        String username = authentication.getName();
        authService.changeLogin(username, request.getOldPassword(), request.getNewPassword());
        return ResponseEntity.ok().build();
    }
}