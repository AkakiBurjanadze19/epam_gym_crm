package com.epam_final_project.common.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class UserTypeTest {

    @Test
    void values_shouldContainExpectedTypes() {
        UserType[] values = UserType.values();

        assertEquals(3, values.length);
    }

    @Test
    void valueOf_shouldReturnCorrectEnum() {
        assertEquals(UserType.TRAINEE, UserType.valueOf("TRAINEE"));
        assertEquals(UserType.TRAINER, UserType.valueOf("TRAINER"));
        assertEquals(UserType.SERVICE, UserType.valueOf("SERVICE"));
    }

    @Test
    void name_shouldReturnCorrectName() {
        assertEquals("TRAINEE", UserType.TRAINEE.name());
        assertEquals("TRAINER", UserType.TRAINER.name());
        assertEquals("SERVICE", UserType.SERVICE.name());
    }

    @Test
    void ordinal_shouldReturnCorrectOrdinal() {
        assertEquals(0, UserType.TRAINEE.ordinal());
        assertEquals(1, UserType.TRAINER.ordinal());
        assertEquals(2, UserType.SERVICE.ordinal());
    }
}