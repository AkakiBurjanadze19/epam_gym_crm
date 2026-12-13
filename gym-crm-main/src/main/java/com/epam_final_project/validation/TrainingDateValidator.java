package com.epam_final_project.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;

/**
 * Spring creates it with the configured {@link TrainingLimits}; a plain Bean Validation provider (no Spring)
 * uses the no-arg constructor and the default limits.
 */
public class TrainingDateValidator implements ConstraintValidator<ValidTrainingDate, LocalDate> {

    private final TrainingLimits limits;

    public TrainingDateValidator() {
        this(TrainingLimits.defaults());
    }

    @Autowired
    public TrainingDateValidator(TrainingLimits limits) {
        this.limits = limits;
    }

    @Override
    public boolean isValid(LocalDate date, ConstraintValidatorContext context) {
        if (date == null || limits.isDateAllowed(date)) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(limits.dateMessage()).addConstraintViolation();
        return false;
    }
}
