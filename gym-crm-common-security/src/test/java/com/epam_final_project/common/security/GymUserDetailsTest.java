package com.epam_final_project.common.security;

import org.junit.jupiter.api.Test;

import java.util.Collection;

import static org.junit.jupiter.api.Assertions.*;

class GymUserDetailsTest {

    @Test
    void constructor_shouldCreateUserDetails() {
        GymUserDetails userDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, true);

        assertEquals("testuser", userDetails.getUsername());
        assertEquals("password", userDetails.getPassword());
        assertEquals(UserType.TRAINEE, userDetails.getUserType());
        assertTrue(userDetails.isActive());
    }

    @Test
    void getAuthorities_shouldReturnRoleAuthority() {
        GymUserDetails trainee = new GymUserDetails("testuser", "password", UserType.TRAINEE, true);
        var authorities = trainee.getAuthorities();

        assertEquals(1, authorities.size());
        assertEquals("ROLE_TRAINEE", authorities.iterator().next().getAuthority());
    }

    @Test
    void getAuthorities_shouldReturnTrainerRole() {
        GymUserDetails trainer = new GymUserDetails("trainer", "password", UserType.TRAINER, true);
        var authorities = trainer.getAuthorities();

        assertEquals(1, authorities.size());
        assertEquals("ROLE_TRAINER", authorities.iterator().next().getAuthority());
    }

    @Test
    void getAuthorities_shouldReturnServiceRole() {
        GymUserDetails service = new GymUserDetails("service", "password", UserType.SERVICE, true);
        var authorities = service.getAuthorities();

        assertEquals(1, authorities.size());
        assertEquals("ROLE_SERVICE", authorities.iterator().next().getAuthority());
    }

    @Test
    void isAccountNonExpired_shouldReturnTrue() {
        GymUserDetails userDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, true);

        assertTrue(userDetails.isAccountNonExpired());
    }

    @Test
    void isAccountNonLocked_shouldReturnTrue_whenActive() {
        GymUserDetails userDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, true);

        assertTrue(userDetails.isAccountNonLocked());
    }

    @Test
    void isAccountNonLocked_shouldReturnFalse_whenInactive() {
        GymUserDetails userDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, false);

        assertFalse(userDetails.isAccountNonLocked());
    }

    @Test
    void isCredentialsNonExpired_shouldReturnTrue() {
        GymUserDetails userDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, true);

        assertTrue(userDetails.isCredentialsNonExpired());
    }

    @Test
    void isEnabled_shouldReturnTrue_whenActive() {
        GymUserDetails userDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, true);

        assertTrue(userDetails.isEnabled());
    }

    @Test
    void isEnabled_shouldReturnFalse_whenInactive() {
        GymUserDetails userDetails = new GymUserDetails("testuser", "password", UserType.TRAINEE, false);

        assertFalse(userDetails.isEnabled());
    }

    @Test
    void getUserType_shouldReturnCorrectType() {
        assertEquals(UserType.TRAINEE, new GymUserDetails("u", "p", UserType.TRAINEE, true).getUserType());
        assertEquals(UserType.TRAINER, new GymUserDetails("u", "p", UserType.TRAINER, true).getUserType());
        assertEquals(UserType.SERVICE, new GymUserDetails("u", "p", UserType.SERVICE, true).getUserType());
    }

    @Test
    void isActive_shouldReturnCorrectValue() {
        assertTrue(new GymUserDetails("u", "p", UserType.TRAINEE, true).isActive());
        assertFalse(new GymUserDetails("u", "p", UserType.TRAINEE, false).isActive());
    }
}