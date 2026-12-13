package com.epam_final_project.controller;

import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;
import com.epam_final_project.dto.training.response.TraineeTrainingResponseDto;
import com.epam_final_project.dto.training.response.TrainerTrainingResponseDto;
import com.epam_final_project.service.TrainingService;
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
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.persistence.EntityNotFoundException;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/trainings")
@Tag(name = "Training", description = "Training management APIs")
@SecurityRequirement(name = "bearerAuth")
public class TrainingController {
    private final TrainingService trainingService;
    private final TraineeService traineeService;
    private final TrainerService trainerService;

    public TrainingController(TrainingService trainingService, TraineeService traineeService, TrainerService trainerService) {
        this.trainingService = trainingService;
        this.traineeService = traineeService;
        this.trainerService = trainerService;
    }

    @PostMapping
    @Timed(value = "gym.api.request.latency", description = "Create training latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Add a new training",
            description = "Creates a new training session linking a trainee and an assigned trainer (see PUT /api/trainees/{username}/trainers). Training type is automatically set to the trainer's specialization. Name (at most 255 characters), date (2000-01-01 to one year ahead) and duration (1 to 600 minutes) are required; the limits are configurable. Requires authentication as either the trainee or the trainer.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Training created successfully"),
            @ApiResponse(responseCode = "400", description = "Validation failed (missing field, name too long, date or duration out of range), or the trainer is not assigned to the trainee"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - must be the trainee or trainer"),
            @ApiResponse(responseCode = "404", description = "Trainee or trainer not found")
    })
    @PreAuthorize("principal.username == #p0.traineeUsername or principal.username == #p0.trainerUsername")
    public ResponseEntity<Void> createTraining(
            @Valid @RequestBody CreateTrainingRequestDto request,
            Authentication authentication
    ) {
        trainingService.createTraining(request, authentication.getName());
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @DeleteMapping("/{trainingId}")
    @Timed(value = "gym.api.request.latency", description = "Delete training latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Delete a training",
            description = "Deletes a training session. Only the trainee or trainer who owns the training can delete it.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Training deleted successfully"),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - must be the trainee or trainer"),
            @ApiResponse(responseCode = "404", description = "Training not found")
    })
    @PreAuthorize("@trainingSecurityService.canAccessTraining(authentication, #p0)")
    public ResponseEntity<Void> deleteTraining(
            @Parameter(description = "Training ID", example = "1")
            @PathVariable("trainingId") Integer trainingId,
            Authentication authentication
    ) {
        trainingService.deleteTraining(trainingId, authentication.getName());
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @GetMapping("/trainee/{username}")
    @Timed(value = "gym.api.request.latency", description = "Get trainee trainings latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get trainee trainings with filters",
            description = "Retrieves all trainings for a trainee with optional filtering by date range, trainer name, and training type. Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainings retrieved successfully",
                    content = @Content(schema = @Schema(implementation = TraineeTrainingResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only access own trainings"),
            @ApiResponse(responseCode = "404", description = "Trainee not found")
    })
    @PreAuthorize("#p0 == principal.username")
    public ResponseEntity<List<TraineeTrainingResponseDto>> getTraineeTrainings(
            @Parameter(description = "Trainee username", example = "john.smith")
            @PathVariable("username") String username,
            @Parameter(description = "Filter trainings from this date (inclusive)", example = "2024-01-01")
            @RequestParam(value = "period_from", required = false) LocalDate periodFrom,
            @Parameter(description = "Filter trainings to this date (inclusive)", example = "2024-12-31")
            @RequestParam(value = "period_to", required = false) LocalDate periodTo,
            @Parameter(description = "Filter by trainer name (partial match)", example = "jane")
            @RequestParam(value = "trainer_name", required = false) String trainerName,
            @Parameter(description = "Filter by training type name", example = "Strength Training")
            @RequestParam(value = "training_type", required = false) String trainingType
    ) {
        traineeService.selectTraineeByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Trainee not found: " + username));
        List<TraineeTrainingResponseDto> response = traineeService.getTrainingsByUsernameAndCriteria(
                username, periodFrom, periodTo, trainerName, trainingType);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @GetMapping("/trainer/{username}")
    @Timed(value = "gym.api.request.latency", description = "Get trainer trainings latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get trainer trainings with filters",
            description = "Retrieves all trainings for a trainer with optional filtering by date range and trainee name. Requires authentication.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Trainings retrieved successfully",
                    content = @Content(schema = @Schema(implementation = TrainerTrainingResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied - can only access own trainings"),
            @ApiResponse(responseCode = "404", description = "Trainer not found")
    })
    @PreAuthorize("#p0 == principal.username")
    public ResponseEntity<List<TrainerTrainingResponseDto>> getTrainerTrainings(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username,
            @Parameter(description = "Filter trainings from this date (inclusive)", example = "2024-01-01")
            @RequestParam(value = "period_from", required = false) LocalDate periodFrom,
            @Parameter(description = "Filter trainings to this date (inclusive)", example = "2024-12-31")
            @RequestParam(value = "period_to", required = false) LocalDate periodTo,
            @Parameter(description = "Filter by trainee name (partial match)", example = "john")
            @RequestParam(value = "trainee_name", required = false) String traineeName
    ) {
        trainerService.selectTrainerByUsername(username)
                .orElseThrow(() -> new EntityNotFoundException("Trainer not found: " + username));
        List<TrainerTrainingResponseDto> response = trainerService.getTrainingsByUsernameAndCriteria(
                username, periodFrom, periodTo, traineeName);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }
}