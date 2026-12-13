package com.epam_final_project.trainerworkload.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record YearlySummaryDto(
        @JsonProperty("year")
        Integer year,

        @JsonProperty("monthlySummaries")
        List<MonthlySummaryDto> monthlySummaries
) {
}