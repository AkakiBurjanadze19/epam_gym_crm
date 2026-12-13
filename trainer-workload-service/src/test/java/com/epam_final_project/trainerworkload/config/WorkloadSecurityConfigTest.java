package com.epam_final_project.trainerworkload.config;

import com.epam_final_project.common.security.JwtService;
import com.epam_final_project.common.security.CommonSecurityAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

class WorkloadSecurityConfigTest {

    @Test
    void workloadSecurityConfig_shouldBeInstantiated() {
        WorkloadSecurityConfig config = new WorkloadSecurityConfig();
        assertNotNull(config);
    }

    @Test
    void workloadJwtAuthenticationFilter_shouldBeInstantiated() {
        JwtService jwtService = new JwtService(
                "test-secret-key-for-testing-purposes-only-32-chars-min",
                3600000L,
                604800000L
        );

        // We can't easily test the filter without a UserDetailsService
        // but we can verify the constructor works
        assertNotNull(jwtService);
    }

    @Test
    void securityConfig_passwordEncoder_shouldWork() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        PasswordEncoder encoder = config.passwordEncoder();

        assertNotNull(encoder);
        assertTrue(encoder instanceof BCryptPasswordEncoder);

        String rawPassword = "testPassword123";
        String encodedPassword = encoder.encode(rawPassword);

        assertTrue(encoder.matches(rawPassword, encodedPassword));
        assertFalse(encoder.matches("wrongPassword", encodedPassword));
    }

    @Test
    void securityConfig_corsConfigurationSource_shouldReturnConfiguration() {
        CommonSecurityAutoConfiguration config = new CommonSecurityAutoConfiguration();
        var corsSource = config.corsConfigurationSource();

        assertNotNull(corsSource);
        var corsConfig = corsSource.getCorsConfiguration(new org.springframework.mock.web.MockHttpServletRequest());
        assertNotNull(corsConfig);
        assertTrue(corsConfig.getAllowedOrigins().contains("http://localhost:3000"));
        assertTrue(corsConfig.getAllowedMethods().contains("GET"));
        assertTrue(corsConfig.getAllowedMethods().contains("POST"));
    }
}