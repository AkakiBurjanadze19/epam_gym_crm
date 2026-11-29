package com.epam_final_project.controller.trainer;

import com.epam_final_project.dto.common.TraineeSummaryDto;
import com.epam_final_project.dto.trainer.request.CreateTrainerRequest;
import com.epam_final_project.dto.trainer.request.UpdateTrainerProfileRequestDto;
import com.epam_final_project.dto.trainer.response.TrainerProfileDto;
import com.epam_final_project.dto.trainer.response.TrainerRegistrationResponseDto;
import com.epam_final_project.dto.trainer.response.TrainerSummaryDto;
import com.epam_final_project.dto.trainer.response.UpdateTrainerProfileResponseDto;
import com.epam_final_project.service.TrainerService;
import com.epam_final_project.service.TraineeService;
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
import static org.mockito.Mockito.when;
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
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName("Joel");
        request.setLastName("Miller");
        request.setSpecialization("Strength Training");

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
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName("Joel");
        request.setLastName("Miller");
        request.setSpecialization("Strength Training");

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

        TrainerProfileDto trainerProfileDto = new TrainerProfileDto();
        trainerProfileDto.setFirstName("Joel");
        trainerProfileDto.setLastName("Miller");
        trainerProfileDto.setSpecialization("Balance Training");
        trainerProfileDto.setActive(true);

        when(trainerService.selectTrainerByUsername(username)).thenReturn(Optional.of(trainerProfileDto));

        Authentication authentication = new UsernamePasswordAuthenticationToken(username, null);

        mockMvc.perform(get("/api/trainers/{username}", username)
                        .principal(authentication))
                .andExpect(status().isOk());
    }

    @Test
    public void updateTrainerProfile_returns200() throws Exception {
        String username = "Joel.Miller";

        UpdateTrainerProfileRequestDto request = new UpdateTrainerProfileRequestDto();
        request.setFirstName("Joel");
        request.setLastName("Miller");
        request.setIsActive(true);

        TraineeSummaryDto traineeSummaryDto = new TraineeSummaryDto();
        traineeSummaryDto.setUsername("jane.trainee");
        traineeSummaryDto.setFirstName("Jane");
        traineeSummaryDto.setLastName("Doe");

        UpdateTrainerProfileResponseDto response =
                new UpdateTrainerProfileResponseDto(
                        username,
                        request.getFirstName(),
                        request.getLastName(),
                        "Strength Training",
                        request.getIsActive(),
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

        Authentication authentication = new UsernamePasswordAuthenticationToken(username, null);

        mockMvc.perform(patch("/api/trainers/{username}/status", username)
                        .principal(authentication)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\": true}"))
                .andExpect(status().isOk());
    }
}