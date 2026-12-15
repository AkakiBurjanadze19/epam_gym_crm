package com.epam_final_project.trainerworkload.controller;

import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;
import com.epam_final_project.trainerworkload.service.TrainerWorkloadService;
import io.micrometer.core.annotation.Timed;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/trainer-workload")
@Tag(name = "Trainer Workload", description = "Trainer workload summaries (read-only; updates arrive over ActiveMQ)")
@SecurityRequirement(name = "bearerAuth")
// Internal, read-only API: every endpoint needs a service token. Trainers read their summary through the
// main app (GET /api/trainers/{username}/workload), which checks ownership. Workload updates (ADD/DELETE) are
// not accepted over HTTP: they arrive as messages on the workload queue (WorkloadMessageListener).
@PreAuthorize("hasRole('SERVICE')")
public class TrainerWorkloadController {
    private final TrainerWorkloadService trainerWorkloadService;

    public TrainerWorkloadController(TrainerWorkloadService trainerWorkloadService) {
        this.trainerWorkloadService = trainerWorkloadService;
    }

    @GetMapping("/summary/{username}")
    @Timed(value = "trainer.workload.summary.latency", description = "Get trainer monthly summary latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get trainer monthly summary",
            description = "Retrieves the monthly training summary for a trainer across all years.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Summary retrieved successfully",
                    content = @Content(schema = @Schema(implementation = TrainerMonthlySummaryResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied"),
            @ApiResponse(responseCode = "404", description = "Trainer not found")
    })
    public ResponseEntity<TrainerMonthlySummaryResponseDto> getTrainerMonthlySummary(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username) {
        TrainerMonthlySummaryResponseDto response = trainerWorkloadService.getTrainerMonthlySummary(username);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @GetMapping("/summary/{username}/yearly")
    @Timed(value = "trainer.workload.summary.latency", description = "Get trainer yearly summary latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get trainer yearly summary",
            description = "Retrieves the yearly training summary for a trainer.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Summary retrieved successfully",
                    content = @Content(schema = @Schema(implementation = TrainerMonthlySummaryResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied"),
            @ApiResponse(responseCode = "404", description = "Trainer not found")
    })
    public ResponseEntity<TrainerMonthlySummaryResponseDto> getTrainerYearlySummary(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username) {
        TrainerMonthlySummaryResponseDto response = trainerWorkloadService.getTrainerYearlySummary(username);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }

    @GetMapping("/summary/{username}/{year:\\d{4}}")
    @Timed(value = "trainer.workload.summary.latency", description = "Get trainer monthly summary for year latency", percentiles = {0.5, 0.95, 0.99})
    @Operation(summary = "Get trainer monthly summary for a year",
            description = "Retrieves the monthly training summary for a trainer for a specific year.")
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Summary retrieved successfully",
                    content = @Content(schema = @Schema(implementation = TrainerMonthlySummaryResponseDto.class))),
            @ApiResponse(responseCode = "401", description = "Not authenticated"),
            @ApiResponse(responseCode = "403", description = "Access denied")
    })
    public ResponseEntity<TrainerMonthlySummaryResponseDto> getTrainerMonthlySummaryForYear(
            @Parameter(description = "Trainer username", example = "jane.trainer")
            @PathVariable("username") String username,
            @Parameter(description = "Year", example = "2024")
            @PathVariable("year") Integer year) {
        TrainerMonthlySummaryResponseDto response = trainerWorkloadService.getTrainerMonthlySummaryForYear(username, year);
        return new ResponseEntity<>(response, HttpStatus.OK);
    }
}