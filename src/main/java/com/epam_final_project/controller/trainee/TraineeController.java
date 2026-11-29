package com.epam_final_project.controller.trainee;

import com.epam_final_project.dto.trainee.request.CreateTraineeRequest;
import com.epam_final_project.dto.trainee.request.UpdateTraineeProfileRequestDto;
import com.epam_final_project.dto.trainee.response.TraineeProfileDto;
import com.epam_final_project.dto.trainee.response.UpdateTraineeProfileResponseDto;
import com.epam_final_project.dto.trainee.response.TraineeRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.TrainerSummaryDto;
import com.epam_final_project.dto.common.ActivateProfileRequestDto;
import com.epam_final_project.service.TraineeService;
import com.epam_final_project.service.TrainerService;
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
import java.util.List;

@RestController
@RequestMapping("/api/trainees")
@Tag(name = "Trainee", description = "Trainee management APIs")
@SecurityRequirement(name = "bearerAuth")
public class TraineeController {
    private final TraineeService traineeService;
    private final TrainerService trainerService;

    public TraineeController(TraineeService traineeService, TrainerService trainerService) {
        this.traineeService = traineeService;
        this.trainerService = trainerService;
    }

    @PostMapping
    @Timed(value = "gym.api.request.latency", description = "Trainee registration latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Register a new trainee",
            description = "Creates a new trainee profile. Username and password are auto-generated. First name and last name are required; date of birth and address are optional.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Trainee created successfully",
                    content = @Content(schema = @Schema(implementation = TraineeRegistrationResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation failed - missing required fields",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "409", description = "User with this name already exists as a trainer",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    public ResponseEntity<TraineeRegistrationResponseDto> registerTrainee(
            @Valid @RequestBody CreateTraineeRequest request
    ) {
        TraineeRegistrationResponseDto response = traineeService.createTrainee(request);
        return new ResponseEntity<>(response, HttpStatus.CREATED);
    }

    @GetMapping("/{username}")
    @Timed(value = "gym.api.request.latency", description = "Get trainee profile latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get trainee profile by username",
            description = "Retrieves the full trainee profile including associated trainers list. Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainee profile found",
                    content = @Content(schema = @Schema(implementation = TraineeProfileDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "403", description = "Access denied - can only access own profile",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "404", description = "Trainee not found",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    @PreAuthorize("#username == authentication.name")
    public ResponseEntity<TraineeProfileDto> getTraineeProfile(
            @Parameter(description = "Trainee username", example = "john.smith")
            @PathVariable("username") String username
    ) {
        TraineeProfileDto response = traineeService.selectTraineeByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Trainee not found: " + username));
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @PutMapping("/{username}")
    @Timed(value = "gym.api.request.latency", description = "Update trainee profile latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Update trainee profile",
            description = "Updates trainee profile. Requires authentication. First name, last name, and isActive are required; date of birth and address are optional.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainee profile updated successfully",
                    content = @Content(schema = @Schema(implementation = UpdateTraineeProfileResponseDto.class))),
            @ApiResponse(responseCode = "400", description = "Validation failed",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "403", description = "Access denied - can only update own profile",
                    content = @Content(schema = @Schema(implementation = Void.class))),
            @ApiResponse(responseCode = "404", description = "Trainee not found",
                    content = @Content(schema = @Schema(implementation = Void.class)))
    })
    @PreAuthorize("#username == authentication.name")
    public ResponseEntity<UpdateTraineeProfileResponseDto> updateTraineeProfile(
            @Parameter(description = "Trainee username", example = "john.smith")
            @PathVariable("username") String username,
            @Valid @RequestBody UpdateTraineeProfileRequestDto request
    ) {
        UpdateTraineeProfileResponseDto response = traineeService.updateTrainee(request, username);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @DeleteMapping("/{username}")
    @Timed(value = "gym.api.request.latency", description = "Delete trainee profile latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Delete trainee profile",
            description = "Permanently deletes a trainee profile and all associated trainings (cascade delete). Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainee deleted successfully"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only delete own profile"),
            @ApiResponse(responseCode = "404", description = "Trainee not found")
    })
    @PreAuthorize("#traineeUsername == authentication.name")
    public ResponseEntity<Void> deleteTraineeProfile(
            @Parameter(description = "Trainee username to delete", example = "john.smith")
            @PathVariable("username") String traineeUsername
    ) {
        traineeService.deleteTraineeByUsername(traineeUsername);
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @PutMapping("/{traineeUsername}/trainers")
    @Timed(value = "gym.api.request.latency", description = "Update trainee trainer list latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Update trainee's trainer list",
            description = "Replaces the entire list of trainers assigned to a trainee. Requires authentication. Provide a list of trainer usernames.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainer list updated successfully",
                    content = @Content(schema = @Schema(implementation = TrainerSummaryDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only update own trainer list"),
            @ApiResponse(responseCode = "404", description = "Trainee or one or more trainers not found"),
            @ApiResponse(responseCode = "400", description = "Trainer list cannot be empty")
    })
    @PreAuthorize("#traineeUsername == authentication.name")
    public ResponseEntity<List<TrainerSummaryDto>> updateTraineeTrainerList(
            @Parameter(description = "Trainee username", example = "john.smith")
            @PathVariable("traineeUsername") String traineeUsername,
            @Valid @RequestBody @Schema(description = "List of trainer usernames", example = "[\"jane.trainer\", \"bob.trainer\"]") List<@jakarta.validation.constraints.NotBlank String> request
    ) {
        List<TrainerSummaryDto> response = traineeService.updateTraineeTrainers(traineeUsername, request);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @PatchMapping("/{username}/status")
    @Timed(value = "gym.api.request.latency", description = "Activate/deactivate trainee latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Activate or deactivate trainee",
            description = "Activates or deactivates a trainee profile. This is not an idempotent operation. Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainee status updated successfully"),
            @ApiResponse(responseCode = "400", description = "isActive is required"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only update own status"),
            @ApiResponse(responseCode = "404", description = "Trainee not found")
    })
    @PreAuthorize("#username == authentication.name")
    public ResponseEntity<Void> activateDeactivateTrainee(
            @Parameter(description = "Trainee username", example = "john.smith")
            @PathVariable("username") String username,
            @Valid @RequestBody ActivateProfileRequestDto request
    ) {
        traineeService.activateDeactivateTrainee(username, request.getIsActive());
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @GetMapping("/{username}/unassigned-trainers")
    @Timed(value = "gym.api.request.latency", description = "Get unassigned trainers latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get active trainers not assigned to trainee",
            description = "Retrieves a list of active trainers who are not currently assigned to the specified trainee. Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainers retrieved successfully",
                    content = @Content(schema = @Schema(implementation = TrainerSummaryDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only access own unassigned trainers"),
            @ApiResponse(responseCode = "404", description = "Trainee not found")
    })
    @PreAuthorize("#username == authentication.name")
    public ResponseEntity<List<TrainerSummaryDto>> getUnassignedTrainers(
            @Parameter(description = "Trainee username", example = "john.smith")
            @PathVariable("username") String username
    ) {
        traineeService.selectTraineeByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Trainee not found: " + username));
        List<TrainerSummaryDto> response = trainerService.getTrainersNotAssignedOnTraineeByTraineeUsername(username);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }
}