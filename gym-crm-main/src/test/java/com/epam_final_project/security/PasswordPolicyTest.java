package com.epam_final_project.security;

import com.epam_final_project.dto.auth.request.ChangeLoginRequestDto;
import com.epam_final_project.util.UsernameAndPasswordGenerator;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUpValidator() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        factory.close();
    }

    @Test
    void lengthBounds() {
        assertEquals(Optional.of(PasswordPolicy.TOO_SHORT), PasswordPolicy.violation("seven77", "old"));
        assertEquals(Optional.empty(), PasswordPolicy.violation("eight888", "old"));
        assertEquals(Optional.empty(), PasswordPolicy.violation("a".repeat(72), "old"));
        assertEquals(Optional.of(PasswordPolicy.TOO_LONG), PasswordPolicy.violation("a".repeat(73), "old"));
    }

    @Test
    void lengthIsInCharacters_limitIsInUtf8Bytes() {
        // 8 characters of 4 bytes each (outside the BMP): long enough, 32 bytes
        assertEquals(Optional.empty(), PasswordPolicy.violation("😀".repeat(8), "old"));
        // 24 three-byte characters = 72 bytes: fine; 25 = 75 bytes: BCrypt would ignore the rest
        assertEquals(Optional.empty(), PasswordPolicy.violation("€".repeat(24), "old"));
        assertEquals(Optional.of(PasswordPolicy.TOO_LONG), PasswordPolicy.violation("€".repeat(25), "old"));
    }

    @Test
    void mustDifferFromOldPassword() {
        assertEquals(Optional.of(PasswordPolicy.UNCHANGED), PasswordPolicy.violation("sameSame1", "sameSame1"));
        assertEquals(Optional.empty(), PasswordPolicy.violation("sameSame1", null));
    }

    @Test
    void generatedRegistrationPasswords_shouldMeetThePolicy() {
        for (int i = 0; i < 200; i++) {
            String generated = UsernameAndPasswordGenerator.generatePassword();
            assertEquals(Optional.empty(), PasswordPolicy.violation(generated, null), generated);
        }
    }

    @Test
    void requestValidation_reportsTheRuleOnTheNewPasswordField() {
        Set<ConstraintViolation<ChangeLoginRequestDto>> violations =
                validator.validate(new ChangeLoginRequestDto("oldSecret1", "short"));

        assertEquals(1, violations.size());
        ConstraintViolation<ChangeLoginRequestDto> violation = violations.iterator().next();
        assertEquals("newPassword", violation.getPropertyPath().toString());
        assertEquals(PasswordPolicy.TOO_SHORT, violation.getMessage());
    }

    @Test
    void requestValidation_blankNewPassword_onlyReportsNotBlank() {
        Set<ConstraintViolation<ChangeLoginRequestDto>> violations =
                validator.validate(new ChangeLoginRequestDto("oldSecret1", " "));

        assertEquals(1, violations.size());
        assertEquals("New password is required", violations.iterator().next().getMessage());
    }

    @Test
    void requestValidation_acceptsAGoodChange() {
        assertTrue(validator.validate(new ChangeLoginRequestDto("oldSecret1", "newSecret1")).isEmpty());
    }
}
