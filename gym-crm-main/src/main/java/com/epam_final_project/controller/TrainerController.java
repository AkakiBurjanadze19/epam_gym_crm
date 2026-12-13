package com.epam_final_project.controller;

import com.epam_final_project.dto.common.ActivateProfileRequestDto;
import com.epam_final_project.dto.trainer.request.UpdateTrainerProfileRequestDto;
import com.epam_final_project.dto.trainer.response.TrainerProfileDto;
import com.epam_final_project.dto.trainer.request.CreateTrainerRequest;
import com.epam_final_project.dto.trainer.response.TrainerRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.TrainerWorkloadSummaryDto;
import com.epam_final_project.dto.trainer.response.UpdateTrainerProfileResponseDto;
import com.epam_final_project.service.TraineeService;
import com.epam_final_project.service.TrainerService;
import com.epam_final_project.service.WorkloadSummaryService;
import io.micrometer.core.annotation.Timed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import jakarta.persistence.EntityNotFoundException;

@RestController
@RequestMapping("/api/trainers")
@Tag(name = "Trainer", description = "Trainer management APIs")
@SecurityRequirement(name = "bearerAuth")
public class TrainerController {
    private final TrainerService trainerService;
    private final TraineeService traineeService;
    private final WorkloadSummaryService workloadSummaryService;

    public TrainerController(TrainerService trainerService, TraineeService traineeService,
                             WorkloadSummaryService workloadSummaryService) {
        this.trainerService = trainerService;
        this.traineeService = traineeService;
        this.workloadSummaryService = workloadSummaryService;
    }

    @PostMapping
    @Timed(value = "gym.api.request.latency", description = "Trainer registration latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Register a new trainer",
            description = "Creates a new trainer profile. Username and password are auto-generated. First name, last name, and specialization are required.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Trainer created successfully",
                    content = @Content(schema = @Schema(implementation = TrainerRegistrationResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation failed - missing required fields",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "409", description = "User with this name already exists as a trainee or invalid specialization",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    public ResponseEntity<TrainerRegistrationResponseDto> registerTrainer(
            @Valid @RequestBody CreateTrainerRequest request
    ) {
        TrainerRegistrationResponseDto response = trainerService.createTrainer(request);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @GetMapping("/{username}")
    @Timed(value = "gym.api.request.latency", description = "Get trainer profile latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get trainer profile by username",
            description = "Retrieves the full trainer profile including associated trainees list. Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainer profile found",
                    content = @Content(schema = @Schema(implementation = TrainerProfileDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only access own profile"),
            @ApiResponse(responseCode = "404", description = "Trainer not found")
    })
    @PreAuthorize("#p0 == principal.username")
    public ResponseEntity<TrainerProfileDto> getTrainerProfile(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username
    ) {
        TrainerProfileDto response = trainerService.selectTrainerByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Trainer not found: " + username));
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @PutMapping("/{username}")
    @Timed(value = "gym.api.request.latency", description = "Update trainer profile latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Update trainer profile",
            description = "Updates trainer profile. Requires authentication. First name, last name, and isActive are required; specialization is read-only and cannot be changed.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainer profile updated successfully",
                    content = @Content(schema = @Schema(implementation = UpdateTrainerProfileResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation failed"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only update own profile"),
            @ApiResponse(responseCode = "404", description = "Trainer not found")
    })
    @PreAuthorize("#p0 == principal.username")
    public ResponseEntity<UpdateTrainerProfileResponseDto> updateTrainerProfile(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username,
            @Valid @RequestBody UpdateTrainerProfileRequestDto request
    ) {
        UpdateTrainerProfileResponseDto response = trainerService.updateTrainer(request, username);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @PatchMapping("/{username}/status")
    @Timed(value = "gym.api.request.latency", description = "Activate/deactivate trainer latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Activate or deactivate trainer",
            description = "Activates or deactivates a trainer profile. This is not an idempotent operation. Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainer status updated successfully"),
            @ApiResponse(responseCode = "400", description = "isActive is required"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only update own status"),
            @ApiResponse(responseCode = "404", description = "Trainer not found")
    })
    @PreAuthorize("#p0 == principal.username")
    public ResponseEntity<Void> activateDeactivateTrainer(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username,
            @Valid @RequestBody ActivateProfileRequestDto request
    ) {
        trainerService.activateDeactivateTrainer(username, request.isActive());
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @GetMapping("/{username}/workload")
    @Timed(value = "gym.api.request.latency", description = "Get trainer workload latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get own workload summary",
            description = "Training minutes per month, read from trainer-workload-service. Trainers only, own data only.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Workload summary",
                    content = @Content(schema = @Schema(implementation = TrainerWorkloadSummaryDto.class))),
            @ApiResponse(responseCode = "400", description = "Year is not a 4-digit number"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Not a trainer, or not the caller's own username"),
            @ApiResponse(responseCode = "404", description = "Trainer not found"),
            @ApiResponse(responseCode = "503", description = "Workload service unavailable")
    })
    @PreAuthorize("#p0 == principal.username and hasRole('TRAINER')")
    public ResponseEntity<TrainerWorkloadSummaryDto> getTrainerWorkload(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username,
            @Parameter(description = "Optional 4-digit year; omit for all years", example = "2024")
            @RequestParam(value = "year", required = false) Integer year
    ) {
        return ResponseEntity.ok(workloadSummaryService.getTrainerWorkload(username, year));
    }
}
