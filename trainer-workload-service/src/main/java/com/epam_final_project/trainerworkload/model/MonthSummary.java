package com.epam_final_project.trainerworkload.model;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * One month of a {@link YearSummary}: the sum of the durations (minutes) of the trainer's trainings in that month.
 * A month whose sum drops to zero is removed, so every stored month has a positive duration.
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@ToString
public class MonthSummary {

    @Min(value = 1, message = "Month must be between 1 and 12")
    @Max(value = 12, message = "Month must be between 1 and 12")
    private int month;

    /** Trainings summary duration in minutes (a number: int32 in MongoDB). */
    @Positive(message = "Trainings summary duration must be positive")
    private int trainingsSummaryDuration;
}
