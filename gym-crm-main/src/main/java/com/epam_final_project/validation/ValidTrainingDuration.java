package com.epam_final_project.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Training duration within {@link TrainingLimits} (1..max minutes). {@code null} is valid: use {@code @NotNull}. */
@Documented
@Constraint(validatedBy = TrainingDurationValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidTrainingDuration {
    String message() default "Training duration is out of range";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
