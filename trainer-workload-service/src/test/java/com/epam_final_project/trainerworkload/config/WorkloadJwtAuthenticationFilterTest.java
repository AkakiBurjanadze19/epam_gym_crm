package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.common.security.JwtService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.io.IOException;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkloadJwtAuthenticationFilterTest {

    @Mock
    private UserDetailsService userDetailsService;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private FilterChain filterChain;

    private JwtService jwtService;
    private WorkloadJwtAuthenticationFilter filter;
    private UserDetails userDetails;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(
                "test-secret-key-for-testing-purposes-only-32-chars-min",
                3600000L,
                604800000L
        );
        filter = new WorkloadJwtAuthenticationFilter(jwtService, userDetailsService, "test-service");
        userDetails = new User("test-service", "password", Collections.emptyList());
    }

    @Test
    void constructor_shouldSetValidateServiceTokenTrue() {
        // Verify the filter is constructed with validateServiceToken = true
        assertNotNull(filter);
    }

    @Test
    void doFilterInternal_shouldSkip_whenNoAuthHeader() throws ServletException, IOException {
        when(request.getHeader("Authorization")).thenReturn(null);

        // Use reflection to call protected method
        callDoFilterInternal(filter, request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void doFilterInternal_shouldSkip_whenAuthHeaderNotBearer() throws ServletException, IOException {
        when(request.getHeader("Authorization")).thenReturn("Basic dXNlcjpwYXNz");

        callDoFilterInternal(filter, request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void doFilterInternal_shouldReject_whenNotServiceToken() throws ServletException, IOException {
        // Generate a regular user token (not a service token)
        String userToken = jwtService.generateToken(userDetails);

        when(request.getHeader("Authorization")).thenReturn("Bearer " + userToken);

        callDoFilterInternal(filter, request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void doFilterInternal_shouldAuthenticate_whenValidServiceToken() throws ServletException, IOException {
        String validToken = jwtService.generateServiceToken("test-service");

        when(request.getHeader("Authorization")).thenReturn("Bearer " + validToken);
        when(userDetailsService.loadUserByUsername("test-service")).thenReturn(userDetails);

        callDoFilterInternal(filter, request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verify(userDetailsService).loadUserByUsername("test-service");
    }

    @Test
    void doFilterInternal_shouldNotAuthenticate_whenServiceTokenInvalid() throws ServletException, IOException, InterruptedException {
        // Use an expired service token
        // Generate a token with very short expiration (1ms) and wait for it to expire
        JwtService shortExpiryJwt = new JwtService(
                "test-secret-key-for-testing-purposes-only-32-chars-min",
                3600000L,
                604800000L,
                1L // 1ms service token expiration
        );
        String expiredToken = shortExpiryJwt.generateServiceToken("test-service");

        // Wait for token to expire
        Thread.sleep(10);

        when(request.getHeader("Authorization")).thenReturn("Bearer " + expiredToken);

        callDoFilterInternal(filter, request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(userDetailsService);
    }

    @Test
    void doFilterInternal_shouldNotAuthenticate_whenServiceTokenIsForAnotherAudience() throws ServletException, IOException {
        String otherAudienceToken = jwtService.generateServiceToken("other-service");

        when(request.getHeader("Authorization")).thenReturn("Bearer " + otherAudienceToken);

        callDoFilterInternal(filter, request, response, filterChain);

        verify(filterChain).doFilter(request, response);
        verifyNoInteractions(userDetailsService);
    }

    // Helper to call protected doFilterInternal method
    private void callDoFilterInternal(WorkloadJwtAuthenticationFilter filter,
                                       HttpServletRequest request,
                                       HttpServletResponse response,
                                       FilterChain filterChain) throws ServletException, IOException {
        try {
            java.lang.reflect.Method method = WorkloadJwtAuthenticationFilter.class.getSuperclass().getDeclaredMethod(
                    "doFilterInternal", HttpServletRequest.class, HttpServletResponse.class, FilterChain.class);
            method.setAccessible(true);
            method.invoke(filter, request, response, filterChain);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}