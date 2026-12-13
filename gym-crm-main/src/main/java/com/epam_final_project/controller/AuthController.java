package com.epam_final_project.controller;

import com.epam_final_project.dto.auth.request.ChangeLoginRequestDto;
import com.epam_final_project.dto.auth.request.LoginRequestDto;
import com.epam_final_project.dto.auth.request.RefreshTokenRequestDto;
import com.epam_final_project.dto.auth.response.LoginResponseDto;
import com.epam_final_project.dto.auth.response.PasswordChangeResponseDto;
import com.epam_final_project.service.AuthService;
import io.micrometer.core.annotation.Timed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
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
            @ApiResponse(responseCode = "400", description = "Invalid username or password, or username/password missing",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "429", description = "Too many failed attempts for this username from this IP, "
                    + "or from this IP overall; or all sessions were revoked in this very second. See the Retry-After header",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    public ResponseEntity<LoginResponseDto> login(@Valid @RequestBody LoginRequestDto request,
                                                  HttpServletRequest httpRequest) {
        LoginResponseDto response = authService.login(request, clientIp(httpRequest));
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
            description = "Revokes all of the caller's refresh tokens and access tokens (all sessions). Without a valid token this is a no-op.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Logged out successfully"),
            @ApiResponse(responseCode = "401", description = "Not authenticated",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    public ResponseEntity<Void> logout(
            Authentication authentication,
            @RequestHeader(value = HttpHeaders.AUTHORIZATION, required = false) String authorization
    ) {
        if (authentication != null) {
            String accessToken = authorization != null && authorization.startsWith("Bearer ")
                    ? authorization.substring(7) : null;
            authService.logout(authentication.getName(), accessToken);
        }
        return ResponseEntity.ok().build();
    }

    @PutMapping("/password")
    @Timed(value = "gym.api.request.latency", description = "Change password latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Change password",
            description = "Changes the password for the authenticated trainee or trainer. Requires the current password. "
                    + "The new password needs 8 characters to 72 bytes (UTF-8) and must differ from the old one. "
                    + "On success every session of the user is signed out (all refresh tokens and every access token, "
                    + "including the one used here): log in again with the new password about two seconds later (429 before that).")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Password changed; all sessions signed out, log in again",
                    content = @Content(schema = @Schema(implementation = PasswordChangeResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Missing fields, new password breaks the policy (details.newPassword), "
                    + "or invalid old password (counts as a failed login attempt)",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "429", description = "Too many failed attempts (shared with login). See the Retry-After header",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<PasswordChangeResponseDto> changePassword(
            @Valid @RequestBody ChangeLoginRequestDto request,
            Authentication authentication,
            HttpServletRequest httpRequest
    ) {
        String username = authentication.getName();
        authService.changeLogin(username, request.oldPassword(), request.newPassword(), clientIp(httpRequest));
        return ResponseEntity.ok(PasswordChangeResponseDto.success());
    }

    /**
     * The TCP peer address. {@code X-Forwarded-For} is not trusted: there is no proxy in front of the app,
     * so any client could set it to dodge the lockout. Behind a reverse proxy, configure
     * {@code server.forward-headers-strategy} with the proxy's trusted addresses, and this returns the client.
     */
    private static String clientIp(HttpServletRequest httpRequest) {
        return httpRequest.getRemoteAddr();
    }
}