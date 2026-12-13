package com.epam_final_project.dto.auth.request;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Applies {@link com.epam_final_project.security.PasswordPolicy} to a password change. Class-level,
 * because "must differ from the old password" needs both fields; violations are reported on the
 * {@code newPassword} field, so the 400 response carries {@code details.newPassword}.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = PasswordChangeValidator.class)
public @interface ValidPasswordChange {

    String message() default "Invalid new password";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
