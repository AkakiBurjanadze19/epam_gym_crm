package com.epam_final_project.trainerworkload.dto.request;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;

/**
 * Workload notification published by the main app to the {@code app.jms.queues.workload} queue as JSON
 * (read by {@code WorkloadMessageReader}). Tolerant reader: unknown fields are ignored, so the main app can add a
 * field before this service is redeployed without every message being dead-lettered. The Bean Validation
 * constraints decide whether a message is valid; an invalid one goes to the dead letter queue.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TrainerWorkloadRequestDto(
        // ID of the training in the main app. Optional: when present, ADD/DELETE are matched by it and
        // repeated deliveries are idempotent; when absent, a DELETE matches by trainer, date and duration.
        @JsonProperty("trainingId")
        @Positive(message = "Training ID must be positive")
        Long trainingId,

        @JsonProperty("trainerUsername")
        @NotBlank(message = "Trainer username is required")
        String trainerUsername,

        @JsonProperty("trainerFirstName")
        @NotBlank(message = "Trainer first name is required")
        String trainerFirstName,

        @JsonProperty("trainerLastName")
        @NotBlank(message = "Trainer last name is required")
        String trainerLastName,

        @JsonProperty("isActive")
        @NotNull(message = "Active status is required")
        Boolean isActive,

        @JsonProperty("trainingDate")
        @NotNull(message = "Training date is required")
        LocalDate trainingDate,

        @JsonProperty("trainingDuration")
        @NotNull(message = "Training duration is required")
        @Positive(message = "Training duration must be positive")
        Integer trainingDuration,

        @JsonProperty("actionType")
        @NotNull(message = "Action type is required")
        ActionType actionType
) {
    public enum ActionType {
        ADD,
        DELETE
    }
}