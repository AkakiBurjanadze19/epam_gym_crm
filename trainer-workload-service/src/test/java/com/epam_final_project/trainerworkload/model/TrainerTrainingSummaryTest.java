package com.epam_final_project.trainerworkload.model;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TrainerTrainingSummaryTest {

    private static ValidatorFactory validatorFactory;
    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validatorFactory = Validation.buildDefaultValidatorFactory();
        validator = validatorFactory.getValidator();
    }

    @AfterAll
    static void closeValidator() {
        validatorFactory.close();
    }

    @Test
    void newFor_shouldStartEmpty() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor("jane.trainer");

        assertEquals("jane.trainer", summary.getTrainerUsername());
        assertTrue(summary.getYears().isEmpty());
        assertTrue(summary.getTrainings().isEmpty());
        assertEquals(0, summary.getVersion());
    }

    @Test
    void addDuration_shouldCreateYearsAndMonthsInSortedOrder_andSumWithinAMonth() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor("jane.trainer");

        assertEquals(30, summary.addDuration(2024, 5, 30));
        summary.addDuration(2023, 11, 20);
        summary.addDuration(2024, 2, 10);
        assertEquals(75, summary.addDuration(2024, 5, 45));

        assertEquals(List.of(2023, 2024), summary.getYears().stream().map(YearSummary::getYear).toList());
        assertEquals(List.of(new MonthSummary(2, 10), new MonthSummary(5, 75)), summary.getYears().get(1).getMonths());
        assertEquals(75, summary.durationOf(2024, 5));
        assertEquals(0, summary.durationOf(2024, 6));
        assertEquals(0, summary.durationOf(2022, 5));
    }

    @Test
    void subtractDuration_shouldReduce_thenRemoveTheEmptyMonth_thenTheEmptyYear() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor("jane.trainer");
        summary.addDuration(2024, 1, 60);
        summary.addDuration(2024, 2, 30);

        assertEquals(20, summary.subtractDuration(2024, 1, 40));
        assertEquals(0, summary.subtractDuration(2024, 1, 20));
        assertEquals(List.of(new MonthSummary(2, 30)), summary.getYears().get(0).getMonths());
        assertEquals(0, summary.subtractDuration(2024, 2, 50), "never below zero");
        assertTrue(summary.getYears().isEmpty());
    }

    @Test
    void subtractDuration_shouldDoNothing_forAMissingYearOrMonth() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor("jane.trainer");
        summary.addDuration(2024, 1, 60);

        assertEquals(0, summary.subtractDuration(2023, 1, 10));
        assertEquals(0, summary.subtractDuration(2024, 7, 10));
        assertEquals(60, summary.durationOf(2024, 1));
    }

    @Test
    void durations_mustBePositive() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor("jane.trainer");

        assertThrows(IllegalArgumentException.class, () -> summary.addDuration(2024, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> summary.subtractDuration(2024, 1, -5));
    }

    @Test
    void trainings_shouldBeRecordedByIdAsString() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor("jane.trainer");

        summary.recordTraining(42L, TrainingAction.ADD);
        summary.recordTraining(42L, TrainingAction.DELETE);

        assertEquals(TrainingAction.DELETE, summary.trainingAction(42L).orElseThrow());
        assertEquals(Set.of("42"), summary.getTrainings().keySet());
        assertTrue(summary.trainingAction(43L).isEmpty());
    }

    @Test
    void validation_shouldAcceptAValidDocument() {
        assertTrue(validator.validate(valid()).isEmpty());
    }

    @Test
    void validation_shouldRequireTheTrainerFields() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor(" ");
        summary.setYears(null);
        summary.setTrainings(null);
        summary.setVersion(-1);

        assertEquals(Set.of("trainerUsername", "trainerFirstName", "trainerLastName", "trainerStatus", "years",
                "trainings", "version"), paths(validator.validate(summary)));
    }

    @Test
    void validation_shouldCheckYearsMonthsAndDurations() {
        TrainerTrainingSummary summary = valid();
        summary.setYears(new ArrayList<>(List.of(
                new YearSummary(0, new ArrayList<>(List.of(new MonthSummary(13, 0)))),
                new YearSummary(2024, new ArrayList<>()))));

        assertEquals(Set.of("years[0].year", "years[0].months[0].month",
                        "years[0].months[0].trainingsSummaryDuration", "years[1].months"),
                paths(validator.validate(summary)));
    }

    @Test
    void validation_shouldRequireNumericTrainingIds() {
        TrainerTrainingSummary summary = valid();
        summary.getTrainings().put("abc", TrainingAction.ADD);

        Set<ConstraintViolation<TrainerTrainingSummary>> violations = validator.validate(summary);

        assertEquals(1, violations.size());
        assertEquals("Training ID keys must be numeric", violations.iterator().next().getMessage());
    }

    private static TrainerTrainingSummary valid() {
        TrainerTrainingSummary summary = TrainerTrainingSummary.newFor("jane.trainer");
        summary.updateTrainer("Jane", "Trainer", true);
        summary.addDuration(2024, 1, 60);
        summary.recordTraining(1L, TrainingAction.ADD);
        return summary;
    }

    private static Set<String> paths(Set<ConstraintViolation<TrainerTrainingSummary>> violations) {
        Set<String> paths = new TreeSet<>();
        violations.forEach(v -> paths.add(v.getPropertyPath().toString()));
        return paths;
    }
}
