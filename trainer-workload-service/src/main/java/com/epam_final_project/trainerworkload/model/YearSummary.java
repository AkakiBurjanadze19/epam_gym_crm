package com.epam_final_project.trainerworkload.model;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.List;

/** One year of a {@link TrainerTrainingSummary}: its months, sorted, each at most once. */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@ToString
public class YearSummary {

    @Min(value = 1, message = "Year must be between 1 and 9999")
    @Max(value = 9999, message = "Year must be between 1 and 9999")
    private int year;

    /** Never empty: a year without months is removed. */
    @NotEmpty(message = "A year must contain at least one month")
    private List<@NotNull @Valid MonthSummary> months = new ArrayList<>();
}
