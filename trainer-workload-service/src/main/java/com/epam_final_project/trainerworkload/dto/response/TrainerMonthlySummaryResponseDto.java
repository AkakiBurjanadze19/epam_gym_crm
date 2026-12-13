package com.epam_final_project.trainerworkload.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record TrainerMonthlySummaryResponseDto(
        @JsonProperty("trainerUsername")
        String trainerUsername,

        @JsonProperty("trainerFirstName")
        String trainerFirstName,

        @JsonProperty("trainerLastName")
        String trainerLastName,

        @JsonProperty("trainerStatus")
        Boolean trainerStatus,

        @JsonProperty("yearlySummaries")
        List<YearlySummaryDto> yearlySummaries
) {
}