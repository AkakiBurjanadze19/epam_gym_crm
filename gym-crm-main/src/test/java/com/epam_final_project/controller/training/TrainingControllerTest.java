package com.epam_final_project.controller.training;

import com.epam_final_project.controller.TrainingController;
import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;
import com.epam_final_project.dto.training.response.TraineeTrainingResponseDto;
import com.epam_final_project.dto.training.response.TrainerTrainingResponseDto;
import com.epam_final_project.dto.trainee.response.TraineeProfileDto;
import com.epam_final_project.dto.trainer.response.TrainerProfileDto;
import com.epam_final_project.exception.GlobalExceptionHandler;
import com.epam_final_project.service.TraineeService;
import com.epam_final_project.service.TrainerService;
import com.epam_final_project.service.TrainingService;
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

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
public class TrainingControllerTest {
    @Mock
    private TrainingService trainingService;

    @Mock
    private TraineeService traineeService;

    @Mock
    private TrainerService trainerService;

    @InjectMocks
    private TrainingController trainingController;

    private ObjectMapper objectMapper;

    private MockMvc mockMvc;

    @BeforeEach
    public void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new com.fasterxml.jackson.datatype.jsr310.JavaTimeModule());
        mockMvc = MockMvcBuilders.standaloneSetup(trainingController)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    public void createTraining_shouldReturn200() throws Exception {
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "jane.trainer", "Morning Cardio", LocalDate.of(2024, 1, 15), 60
        );

        doNothing().when(trainingService).createTraining(any(CreateTrainingRequestDto.class), eq("john.smith"));

        Authentication authentication = new UsernamePasswordAuthenticationToken("john.smith", null);

        mockMvc.perform(post("/api/trainings")
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk());
    }

    @Test
    public void createTraining_shouldReturn400WithFieldErrors_whenLimitsAreExceeded() throws Exception {
        String body = "{\"traineeUsername\":\"john.smith\",\"trainerUsername\":\"jane.trainer\","
                + "\"trainingName\":\"" + "x".repeat(256) + "\",\"trainingDate\":\"1999-12-31\","
                + "\"trainingDuration\":601}";

        mockMvc.perform(post("/api/trainings")
                        .principal(new UsernamePasswordAuthenticationToken("john.smith", null))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.trainingDuration")
                        .value("Training duration must be between 1 and 600 minutes"))
                .andExpect(jsonPath("$.details.trainingDate")
                        .value("Training date must be between 2000-01-01 and " + LocalDate.now().plusDays(365)))
                .andExpect(jsonPath("$.details.trainingName")
                        .value("Training name must be at most 255 characters"));

        verifyNoInteractions(trainingService);
    }

    @Test
    public void getTraineeTrainings_shouldReturn200() throws Exception {
        String username = "john.smith";

        TraineeTrainingResponseDto response1 = new TraineeTrainingResponseDto(
                "Morning Cardio",
                LocalDate.of(2024, 1, 15),
                "Cardio",
                60,
                "jane.trainer"
        );
        TraineeTrainingResponseDto response2 = new TraineeTrainingResponseDto(
                "Evening Strength",
                LocalDate.of(2024, 1, 16),
                "Strength",
                45,
                "bob.trainer"
        );

        TraineeProfileDto traineeProfileDto = new TraineeProfileDto(
                "John", "Smith", LocalDate.of(1998, 3, 24), "Tbilisi", true, List.of()
        );

        when(traineeService.selectTraineeByUsername(username)).thenReturn(Optional.of(traineeProfileDto));
        when(traineeService.getTrainingsByUsernameAndCriteria(
                eq(username), eq(null), eq(null), eq(null), eq(null)))
                .thenReturn(List.of(response1, response2));

        Authentication authentication = new UsernamePasswordAuthenticationToken(username, null);

        mockMvc.perform(get("/api/trainings/trainee/{username}", username)
                        .principal(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].trainingName").value("Morning Cardio"))
                .andExpect(jsonPath("$[0].trainerName").value("jane.trainer"))
                .andExpect(jsonPath("$[1].trainingName").value("Evening Strength"))
                .andExpect(jsonPath("$[1].trainerName").value("bob.trainer"));
    }

    @Test
    public void getTrainerTrainings_shouldReturn200() throws Exception {
        String username = "jane.trainer";

        TrainerTrainingResponseDto response1 = new TrainerTrainingResponseDto(
                "Morning Cardio",
                LocalDate.of(2024, 1, 15),
                "Cardio",
                60,
                "john.smith"
        );
        TrainerTrainingResponseDto response2 = new TrainerTrainingResponseDto(
                "Evening Strength",
                LocalDate.of(2024, 1, 16),
                "Strength",
                45,
                "mary.trainee"
        );

        TrainerProfileDto trainerProfileDto = new TrainerProfileDto(
                "Jane", "Doe", "Cardio", true, List.of()
        );

        when(trainerService.selectTrainerByUsername(username)).thenReturn(Optional.of(trainerProfileDto));
        when(trainerService.getTrainingsByUsernameAndCriteria(
                eq(username), eq(null), eq(null), eq(null)))
                .thenReturn(List.of(response1, response2));

        Authentication authentication = new UsernamePasswordAuthenticationToken(username, null);

        mockMvc.perform(get("/api/trainings/trainer/{username}", username)
                        .principal(authentication))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].trainingName").value("Morning Cardio"))
                .andExpect(jsonPath("$[0].traineeName").value("john.smith"))
                .andExpect(jsonPath("$[1].trainingName").value("Evening Strength"))
                .andExpect(jsonPath("$[1].traineeName").value("mary.trainee"));
    }
}