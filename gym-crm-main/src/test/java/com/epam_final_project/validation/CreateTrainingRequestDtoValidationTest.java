package com.epam_final_project.validation;

import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Bean Validation of the request without Spring: the validators fall back to the default limits. */
class CreateTrainingRequestDtoValidationTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void setUp() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void tearDown() {
        factory.close();
    }

    @Test
    void validRequest_shouldHaveNoViolations() {
        assertTrue(violations(request("Session", LocalDate.now(), 60)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 600})
    void durationBoundaries_shouldBeValid(int duration) {
        assertTrue(violations(request("Session", LocalDate.now(), duration)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {Integer.MIN_VALUE, -1, 0, 601, Integer.MAX_VALUE})
    void durationOutOfRange_shouldBeRejected(int duration) {
        assertEquals(Map.of("trainingDuration", "Training duration must be between 1 and 600 minutes"),
                violations(request("Session", LocalDate.now(), duration)));
    }

    @Test
    void dateBoundaries_shouldBeValid() {
        assertTrue(violations(request("Session", LocalDate.of(2000, 1, 1), 60)).isEmpty());
        assertTrue(violations(request("Session", LocalDate.now().plusDays(365), 60)).isEmpty());
    }

    @Test
    void dateOutOfRange_shouldBeRejected() {
        String message = "Training date must be between 2000-01-01 and " + LocalDate.now().plusDays(365);
        for (LocalDate date : new LocalDate[]{LocalDate.of(1999, 12, 31), LocalDate.now().plusDays(366),
                LocalDate.of(1, 1, 1), LocalDate.of(9999, 12, 31)}) {
            assertEquals(Map.of("trainingDate", message), violations(request("Session", date, 60)), date.toString());
        }
    }

    @Test
    void name_shouldBeNotBlankAndFitTheColumn() {
        assertTrue(violations(request("x".repeat(255), LocalDate.now(), 60)).isEmpty());
        assertEquals(Map.of("trainingName", "Training name must be at most 255 characters"),
                violations(request("x".repeat(256), LocalDate.now(), 60)));
        assertEquals(Map.of("trainingName", "Training name is required"),
                violations(request("   ", LocalDate.now(), 60)));
    }

    @Test
    void missingDateAndDuration_shouldBeRequired() {
        assertEquals(Map.of("trainingDate", "Training date is required",
                        "trainingDuration", "Training duration is required"),
                violations(new CreateTrainingRequestDto("john.smith", "jane.trainer", "Session", null, null)));
    }

    private static CreateTrainingRequestDto request(String name, LocalDate date, Integer duration) {
        return new CreateTrainingRequestDto("john.smith", "jane.trainer", name, date, duration);
    }

    private static Map<String, String> violations(CreateTrainingRequestDto request) {
        Set<ConstraintViolation<CreateTrainingRequestDto>> violations = validator.validate(request);
        return violations.stream().collect(Collectors.toMap(
                v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage));
    }
}
