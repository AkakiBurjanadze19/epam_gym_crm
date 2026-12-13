package com.epam_final_project.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Training date within {@link TrainingLimits} (2000-01-01 to today + max days ahead). {@code null} is valid:
 * use {@code @NotNull}.
 */
@Documented
@Constraint(validatedBy = TrainingDateValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.RECORD_COMPONENT})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidTrainingDate {
    String message() default "Training date is out of range";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
