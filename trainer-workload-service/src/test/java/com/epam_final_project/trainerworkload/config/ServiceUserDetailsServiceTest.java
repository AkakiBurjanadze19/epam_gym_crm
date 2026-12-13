package com.epam_final_project.trainerworkload.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;

class ServiceUserDetailsServiceTest {

    private ServiceUserDetailsService service;
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder(4); // Fast for tests
        service = new ServiceUserDetailsService(passwordEncoder);
        // Use reflection to set the service username/password
        setField(service, "serviceUsername", "test-service");
        setField(service, "servicePassword", "service-password");
        // Call init manually
        service.init();
    }

    @Test
    void loadUserByUsername_shouldReturnUserDetails_whenServiceUsername() {
        UserDetails userDetails = service.loadUserByUsername("test-service");

        assertNotNull(userDetails);
        assertEquals("test-service", userDetails.getUsername());
        assertTrue(passwordEncoder.matches("service-password", userDetails.getPassword()));
        assertEquals(1, userDetails.getAuthorities().size());
        assertEquals("ROLE_SERVICE", userDetails.getAuthorities().iterator().next().getAuthority());
    }

    @Test
    void loadUserByUsername_shouldThrowException_whenUnknownUsername() {
        assertThrows(UsernameNotFoundException.class, () -> {
            service.loadUserByUsername("unknown-service");
        });
    }

    @Test
    void loadUserByUsername_shouldBeCaseSensitive() {
        assertThrows(UsernameNotFoundException.class, () -> {
            service.loadUserByUsername("TEST-SERVICE");
        });
    }

    // Helper to set private fields via reflection
    private void setField(Object target, String fieldName, Object value) {
        try {
            java.lang.reflect.Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            field.set(target, value);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}