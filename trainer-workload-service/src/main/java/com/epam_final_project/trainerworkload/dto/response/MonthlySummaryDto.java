package com.epam_final_project.trainerworkload.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;

public record MonthlySummaryDto(
        @JsonProperty("month")
        Integer month,

        @JsonProperty("trainingSummaryDuration")
        Integer trainingSummaryDuration
) {
}