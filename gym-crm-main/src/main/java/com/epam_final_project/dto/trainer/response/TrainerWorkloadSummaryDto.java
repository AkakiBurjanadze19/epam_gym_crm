package com.epam_final_project.dto.trainer.response;

import java.util.List;

/** Trainer workload summary as returned by trainer-workload-service (minutes per month). */
public record TrainerWorkloadSummaryDto(
        String trainerUsername,
        String trainerFirstName,
        String trainerLastName,
        Boolean trainerStatus,
        List<YearSummary> yearlySummaries
) {
    public record YearSummary(Integer year, List<MonthSummary> monthlySummaries) {
    }

    public record MonthSummary(Integer month, Integer trainingSummaryDuration) {
    }
}
