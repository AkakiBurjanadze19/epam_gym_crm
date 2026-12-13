package com.epam_final_project.validation;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Spring creates it with the configured {@link TrainingLimits}; a plain Bean Validation provider (no Spring)
 * uses the no-arg constructor and the default limits.
 */
public class TrainingDurationValidator implements ConstraintValidator<ValidTrainingDuration, Integer> {

    private final TrainingLimits limits;

    public TrainingDurationValidator() {
        this(TrainingLimits.defaults());
    }

    @Autowired
    public TrainingDurationValidator(TrainingLimits limits) {
        this.limits = limits;
    }

    @Override
    public boolean isValid(Integer duration, ConstraintValidatorContext context) {
        if (duration == null || limits.isDurationAllowed(duration)) {
            return true;
        }
        context.disableDefaultConstraintViolation();
        context.buildConstraintViolationWithTemplate(limits.durationMessage()).addConstraintViolation();
        return false;
    }
}
