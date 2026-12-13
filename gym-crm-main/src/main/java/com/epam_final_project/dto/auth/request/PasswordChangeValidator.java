package com.epam_final_project.dto.auth.request;

import com.epam_final_project.security.PasswordPolicy;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class PasswordChangeValidator implements ConstraintValidator<ValidPasswordChange, ChangeLoginRequestDto> {

    @Override
    public boolean isValid(ChangeLoginRequestDto request, ConstraintValidatorContext context) {
        // A missing or blank new password is reported by @NotBlank alone
        if (request == null || request.newPassword() == null || request.newPassword().isBlank()) {
            return true;
        }
        return PasswordPolicy.violation(request.newPassword(), request.oldPassword())
                .map(message -> {
                    context.disableDefaultConstraintViolation();
                    context.buildConstraintViolationWithTemplate(message)
                            .addPropertyNode("newPassword")
                            .addConstraintViolation();
                    return false;
                })
                .orElse(true);
    }
}
