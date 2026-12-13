package com.epam_final_project.controller.trainer;

import com.epam_final_project.controller.TrainerController;
import com.epam_final_project.dto.common.TraineeSummaryDto;
import com.epam_final_project.dto.trainer.request.CreateTrainerRequest;
import com.epam_final_project.dto.trainer.request.UpdateTrainerProfileRequestDto;
import com.epam_final_project.dto.trainer.response.TrainerProfileDto;
import com.epam_final_project.dto.trainer.response.TrainerRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.UpdateTrainerProfileResponseDto;
import com.epam_final_project.service.TrainerService;
import com.epam_final_project.service.TraineeService;
import com.epam_final_project.service.WorkloadSummaryService;
import com.epam_final_project.dto.trainer.response.TrainerWorkloadSummaryDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
public class TrainerControllerTest {
    @Mock
    private TrainerService trainerService;

    @Mock
    private TraineeService traineeService;

    @Mock
    private WorkloadSummaryService workloadSummaryService;

    @InjectMocks
    private TrainerController trainerController;

    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp() {
        objectMapper = new ObjectMapper();
        mockMvc = MockMvcBuilders.standaloneSetup(trainerController).build();
    }

    @Test
    public void registerTrainer_shouldReturn201() throws Exception {
        CreateTrainerRequest request = new CreateTrainerRequest("Joel", "Miller", "Strength Training");

        TrainerRegistrationResponseDto response = new TrainerRegistrationResponseDto(
                "Joel.Miller",
                "secret"
        );

        when(trainerService.createTrainer(any(CreateTrainerRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/trainers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
    }

    @Test
    public void registerTrainer_shouldReturn201AndBody() throws Exception {
        CreateTrainerRequest request = new CreateTrainerRequest("Joel", "Miller", "Strength Training");

        TrainerRegistrationResponseDto response = new TrainerRegistrationResponseDto(
                "Joel.Miller",
                "secret"
        );

        when(trainerService.createTrainer(any(CreateTrainerRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/trainers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("Joel.Miller"))
                .andExpect(jsonPath("$.password").value("secret"));
    }

    @Test
    public void getTrainerProfile_returns200() throws Exception {
        String username = "Joel.Miller";

        TrainerProfileDto trainerProfileDto = new TrainerProfileDto(
                "Joel", "Miller", "Balance Training", true, List.of()
        );

        when(trainerService.selectTrainerByUsername(username)).thenReturn(Optional.of(trainerProfileDto));

        Authentication authentication = new UsernamePasswordAuthenticationToken(username, null);

        mockMvc.perform(get("/api/trainers/{username}", username)
                        .principal(authentication))
                .andExpect(status().isOk());
    }

    @Test
    public void updateTrainerProfile_returns200() throws Exception {
        String username = "Joel.Miller";

        UpdateTrainerProfileRequestDto request = new UpdateTrainerProfileRequestDto(
                "Joel", "Miller", true
        );

        TraineeSummaryDto traineeSummaryDto = new TraineeSummaryDto(
                "jane.trainee", "Jane", "Doe"
        );

        UpdateTrainerProfileResponseDto response =
                new UpdateTrainerProfileResponseDto(
                        username,
                        request.firstName(),
                        request.lastName(),
                        "Strength Training",
                        request.isActive(),
                        List.of(traineeSummaryDto)
                );

        when(trainerService.updateTrainer(
                any(UpdateTrainerProfileRequestDto.class),
                eq(username)
        )).thenReturn(response);

        Authentication authentication = new UsernamePasswordAuthenticationToken(username, null);

        mockMvc.perform(put("/api/trainers/{username}", username)
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.firstName").value("Joel"))
                .andExpect(jsonPath("$.lastName").value("Miller"))
                .andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    public void activateDeactivateTrainer_returns200() throws Exception {
        String username = "Joel.Miller";

        doNothing().when(trainerService).activateDeactivateTrainer(username, true);

        Authentication authentication = new UsernamePasswordAuthenticationToken(username, null);

        mockMvc.perform(patch("/api/trainers/{username}/status", username)
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\": true}"))
                .andExpect(status().isOk());
    }


    @Test
    public void getTrainerWorkload_shouldReturnSummaryForRequestedYear() throws Exception {
        var summary = new TrainerWorkloadSummaryDto("jane.trainer", "Jane", "Trainer", true, List.of(
                new TrainerWorkloadSummaryDto.YearSummary(2024, List.of(
                        new TrainerWorkloadSummaryDto.MonthSummary(1, 105)))));
        when(workloadSummaryService.getTrainerWorkload("jane.trainer", 2024)).thenReturn(summary);

        mockMvc.perform(get("/api/trainers/jane.trainer/workload").param("year", "2024"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainerUsername").value("jane.trainer"))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].trainingSummaryDuration").value(105));
    }

    @Test
    public void getTrainerWorkload_shouldPassNullYear_whenNotGiven() throws Exception {
        when(workloadSummaryService.getTrainerWorkload("jane.trainer", null))
                .thenReturn(new TrainerWorkloadSummaryDto("jane.trainer", "", "", false, List.of()));

        mockMvc.perform(get("/api/trainers/jane.trainer/workload"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yearlySummaries").isEmpty());
    }
}
