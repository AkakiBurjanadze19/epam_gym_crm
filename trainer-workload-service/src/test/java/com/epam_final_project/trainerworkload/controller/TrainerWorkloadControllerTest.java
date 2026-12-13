package com.epam_final_project.trainerworkload.controller;

import com.epam_final_project.trainerworkload.dto.request.TrainerWorkloadRequestDto;
import com.epam_final_project.trainerworkload.dto.response.MonthlySummaryDto;
import com.epam_final_project.trainerworkload.dto.response.TrainerMonthlySummaryResponseDto;
import com.epam_final_project.trainerworkload.dto.response.YearlySummaryDto;
import com.epam_final_project.trainerworkload.service.TrainerWorkloadService;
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
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.time.LocalDate;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
class TrainerWorkloadControllerTest {

    @Mock
    private TrainerWorkloadService trainerWorkloadService;

    @InjectMocks
    private TrainerWorkloadController trainerWorkloadController;

    private ObjectMapper objectMapper;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        mockMvc = MockMvcBuilders.standaloneSetup(trainerWorkloadController).build();
    }

    @Test
    void processWorkload_shouldReturn200_whenValidAddRequest() throws Exception {
        TrainerWorkloadRequestDto request = new TrainerWorkloadRequestDto(
                 1L,
                "jane.trainer",
                "Jane",
                "Trainer",
                true,
                LocalDate.of(2024, 1, 15),
                60,
                TrainerWorkloadRequestDto.ActionType.ADD
        );

        doNothing().when(trainerWorkloadService).processWorkload(any(TrainerWorkloadRequestDto.class));

        mockMvc.perform(post("/api/trainer-workload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    void processWorkload_shouldReturn200_whenValidDeleteRequest() throws Exception {
        TrainerWorkloadRequestDto request = new TrainerWorkloadRequestDto(
                 1L,
                "jane.trainer",
                "Jane",
                "Trainer",
                true,
                LocalDate.of(2024, 1, 15),
                60,
                TrainerWorkloadRequestDto.ActionType.DELETE
        );

        doNothing().when(trainerWorkloadService).processWorkload(any(TrainerWorkloadRequestDto.class));

        mockMvc.perform(post("/api/trainer-workload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    void processWorkload_shouldReturn400_whenMissingRequiredFields() throws Exception {
        TrainerWorkloadRequestDto request = new TrainerWorkloadRequestDto(
                 1L,
                "",
                "Jane",
                "Trainer",
                true,
                LocalDate.of(2024, 1, 15),
                60,
                TrainerWorkloadRequestDto.ActionType.ADD
        );

        mockMvc.perform(post("/api/trainer-workload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void processWorkload_shouldReturn400_whenTrainingDurationNotPositive() throws Exception {
        TrainerWorkloadRequestDto request = new TrainerWorkloadRequestDto(
                 1L,
                "jane.trainer",
                "Jane",
                "Trainer",
                true,
                LocalDate.of(2024, 1, 15),
                -10,
                TrainerWorkloadRequestDto.ActionType.ADD
        );

        mockMvc.perform(post("/api/trainer-workload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void processWorkload_shouldReturn400_whenActionTypeNull() throws Exception {
        TrainerWorkloadRequestDto request = new TrainerWorkloadRequestDto(
                 1L,
                "jane.trainer",
                "Jane",
                "Trainer",
                true,
                LocalDate.of(2024, 1, 15),
                60,
                null
        );

        mockMvc.perform(post("/api/trainer-workload")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void getTrainerMonthlySummary_shouldReturn200_whenDataExists() throws Exception {
        MonthlySummaryDto monthly1 = new MonthlySummaryDto(1, 120);
        MonthlySummaryDto monthly2 = new MonthlySummaryDto(2, 90);
        YearlySummaryDto yearly = new YearlySummaryDto(2024, List.of(monthly1, monthly2));

        TrainerMonthlySummaryResponseDto response = new TrainerMonthlySummaryResponseDto(
                "jane.trainer",
                "Jane",
                "Trainer",
                true,
                List.of(yearly)
        );

        when(trainerWorkloadService.getTrainerMonthlySummary(eq("jane.trainer")))
                .thenReturn(response);

        mockMvc.perform(get("/api/trainer-workload/summary/{username}", "jane.trainer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainerUsername").value("jane.trainer"))
                .andExpect(jsonPath("$.trainerFirstName").value("Jane"))
                .andExpect(jsonPath("$.trainerLastName").value("Trainer"))
                .andExpect(jsonPath("$.trainerStatus").value(true))
                .andExpect(jsonPath("$.yearlySummaries[0].year").value(2024))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].month").value(1))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].trainingSummaryDuration").value(120))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[1].month").value(2))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[1].trainingSummaryDuration").value(90));
    }

    @Test
    void getTrainerMonthlySummary_shouldReturn200_whenNoData() throws Exception {
        TrainerMonthlySummaryResponseDto response = new TrainerMonthlySummaryResponseDto(
                "jane.trainer",
                "",
                "",
                false,
                List.of()
        );

        when(trainerWorkloadService.getTrainerMonthlySummary(eq("jane.trainer")))
                .thenReturn(response);

        mockMvc.perform(get("/api/trainer-workload/summary/{username}", "jane.trainer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainerUsername").value("jane.trainer"))
                .andExpect(jsonPath("$.yearlySummaries").isArray())
                .andExpect(jsonPath("$.yearlySummaries").isEmpty());
    }

    @Test
    void getTrainerMonthlySummaryForYear_shouldReturn200_whenDataExists() throws Exception {
        MonthlySummaryDto monthly = new MonthlySummaryDto(1, 120);
        YearlySummaryDto yearly = new YearlySummaryDto(2024, List.of(monthly));

        TrainerMonthlySummaryResponseDto response = new TrainerMonthlySummaryResponseDto(
                "jane.trainer",
                "Jane",
                "Trainer",
                true,
                List.of(yearly)
        );

        when(trainerWorkloadService.getTrainerMonthlySummaryForYear(eq("jane.trainer"), eq(2024)))
                .thenReturn(response);

        mockMvc.perform(get("/api/trainer-workload/summary/{username}/{year}", "jane.trainer", 2024))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trainerUsername").value("jane.trainer"))
                .andExpect(jsonPath("$.trainerFirstName").value("Jane"))
                .andExpect(jsonPath("$.trainerLastName").value("Trainer"))
                .andExpect(jsonPath("$.trainerStatus").value(true))
                .andExpect(jsonPath("$.yearlySummaries[0].year").value(2024))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].month").value(1))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries[0].trainingSummaryDuration").value(120));
    }

    @Test
    void getTrainerMonthlySummaryForYear_shouldReturn200_whenNoDataForYear() throws Exception {
        TrainerMonthlySummaryResponseDto response = new TrainerMonthlySummaryResponseDto(
                "jane.trainer",
                "Jane",
                "Trainer",
                true,
                List.of(new YearlySummaryDto(2024, List.of()))
        );

        when(trainerWorkloadService.getTrainerMonthlySummaryForYear(eq("jane.trainer"), eq(2024)))
                .thenReturn(response);

        mockMvc.perform(get("/api/trainer-workload/summary/{username}/{year}", "jane.trainer", 2024))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.yearlySummaries[0].year").value(2024))
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries").isArray())
                .andExpect(jsonPath("$.yearlySummaries[0].monthlySummaries").isEmpty());
    }
}