package com.epam_final_project.service;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.dao.TrainingTypeDao;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.TrainingType;
import com.epam_final_project.domain.Training;
import com.epam_final_project.domain.User;
import com.epam_final_project.dto.trainer.request.UpdateTrainerProfileRequestDto;
import com.epam_final_project.dto.trainer.response.TrainerSummaryDto;
import com.epam_final_project.dto.training.response.TrainerTrainingResponseDto;
import com.epam_final_project.dto.trainer.request.CreateTrainerRequest;
import com.epam_final_project.mapper.TrainerMapper;
import com.epam_final_project.mapper.TrainingMapper;
import com.epam_final_project.mapper.TraineeMapper;
import com.epam_final_project.service.impl.TrainerServiceImpl;
import com.epam_final_project.util.UsernameConflictChecker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;

@ExtendWith(MockitoExtension.class)
public class TrainerServiceImplTest {
    @Mock
    private TrainerDao trainerDao;
    @Mock
    private TraineeDao traineeDao;
    @Mock
    private TrainingTypeDao trainingTypeDao;
    @Mock
    private TrainerMapper trainerMapper;
    @Mock
    private TrainingMapper trainingMapper;
    @Mock
    private TraineeMapper traineeMapper;
    @Mock
    private PasswordEncoder passwordEncoder;

    private UsernameConflictChecker usernameConflictChecker;

    @InjectMocks
    private TrainerServiceImpl trainerServiceImpl;

    @BeforeEach
    public void setUp() {
        usernameConflictChecker = new UsernameConflictChecker(traineeDao, trainerDao);
        trainerServiceImpl.setUsernameConflictChecker(usernameConflictChecker);
        trainerServiceImpl.setPasswordEncoder(passwordEncoder);
    }

    @Test
    public void createTrainer_shouldCallDaoCreate() {
        // Arrange
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName("Bob");
        request.setLastName("Smith");
        request.setSpecialization("Yoga");

        Trainer trainer = new Trainer();
        trainer.setFirstName("Bob");
        trainer.setLastName("Smith");

        TrainingType trainingType = new TrainingType();
        trainingType.setTrainingTypeName("Yoga");

        when(trainerMapper.toEntity(request)).thenReturn(trainer);
        when(trainingTypeDao.findByTrainingTypeName("Yoga")).thenReturn(Optional.of(trainingType));
        when(trainerDao.existsByUsername(anyString())).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("encodedPassword");

        // Act
        trainerServiceImpl.createTrainer(request);

        // Assert
        verify(trainerDao).create(any(Trainer.class));
    }

    @Test
    public void createTrainer_shouldGenerateUsernameAndPasswordWhenTheyAreNotProvided() {
        // Arrange
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName("Michael");
        request.setLastName("Desanta");
        request.setSpecialization("Strength");

        Trainer trainer = new Trainer();
        trainer.setFirstName("Michael");
        trainer.setLastName("Desanta");

        TrainingType trainingType = new TrainingType();
        trainingType.setTrainingTypeName("Strength");

        when(trainerMapper.toEntity(request)).thenReturn(trainer);
        when(trainingTypeDao.findByTrainingTypeName("Strength")).thenReturn(Optional.of(trainingType));
        when(trainerDao.existsByUsername(anyString())).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("encodedPassword");

        // Act
        trainerServiceImpl.createTrainer(request);

        // Assert
        verify(trainerDao).create(argThat(t ->
            "Michael.Desanta".equals(t.getUsername()) && t.getPassword() != null
        ));
    }

    @Test
    public void updateTrainer_shouldCallDaoUpdate_whenTrainerExists() {
        // Arrange
        UpdateTrainerProfileRequestDto request = new UpdateTrainerProfileRequestDto();
        request.setFirstName("Joel");
        request.setLastName("Miller");
        request.setIsActive(true);

        Trainer trainer = new Trainer();
        setId(trainer, 1);
        trainer.setFirstName("Joel");
        trainer.setLastName("Miller");
        trainer.setTrainees(new ArrayList<>());

        when(trainerDao.findByUsername("Joel.Miller")).thenReturn(Optional.of(trainer));

        // Act
        trainerServiceImpl.updateTrainer(request, "Joel.Miller");

        // Assert
        verify(trainerDao).update(any(Trainer.class), any(Integer.class));
    }

    @Test
    public void updateTrainer_shouldThrowException_whenTrainerNotFound() {
        // Arrange
        UpdateTrainerProfileRequestDto request = new UpdateTrainerProfileRequestDto();
        request.setFirstName("Joel");
        request.setLastName("Miller");
        request.setIsActive(true);

        when(trainerDao.findByUsername("nonexistent")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> {
            trainerServiceImpl.updateTrainer(request, "nonexistent");
        });

        verify(trainerDao, never()).update(any(Trainer.class), any(Integer.class));
    }

    @Test
    public void selectTrainerByUsername_shouldReturnDaoResult() {
        // Arrange
        Trainer trainer = new Trainer();
        trainer.setFirstName("Michael");
        trainer.setLastName("Desanta");
        trainer.setUsername("Michael.Desanta");
        trainer.setPassword("password123");

        com.epam_final_project.dto.trainer.response.TrainerProfileDto trainerProfileDto = new com.epam_final_project.dto.trainer.response.TrainerProfileDto();
        trainerProfileDto.setFirstName("Michael");
        trainerProfileDto.setLastName("Desanta");
        trainerProfileDto.setSpecialization("Yoga");
        trainerProfileDto.setActive(true);

        when(trainerDao.findByUsername(trainer.getUsername())).thenReturn(Optional.of(trainer));
        when(trainerMapper.toTrainerProfileDto(trainer)).thenReturn(trainerProfileDto);

        // Act
        Optional<com.epam_final_project.dto.trainer.response.TrainerProfileDto> foundTrainer = trainerServiceImpl.selectTrainerByUsername(trainer.getUsername());

        // Assert
        assertFalse(foundTrainer.isEmpty());
        assertEquals("Michael", foundTrainer.get().getFirstName());
        assertEquals("Desanta", foundTrainer.get().getLastName());
    }

    @Test
    public void createTrainer_shouldThrowExceptionWhenFirstNameIsNull() {
        // Arrange
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName(null);
        request.setLastName("Smith");
        request.setSpecialization("Yoga");

        when(trainerDao.existsByUsername(anyString())).thenReturn(false);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainerServiceImpl.createTrainer(request);
        });
    }

    @Test
    public void createTrainer_shouldThrowExceptionWhenFirstNameIsEmpty() {
        // Arrange
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName("");
        request.setLastName("Smith");
        request.setSpecialization("Yoga");

        when(trainerDao.existsByUsername(anyString())).thenReturn(false);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainerServiceImpl.createTrainer(request);
        });
    }

    @Test
    public void createTrainer_shouldThrowExceptionWhenLastNameIsNull() {
        // Arrange
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName("John");
        request.setLastName(null);
        request.setSpecialization("Yoga");

        when(trainerDao.existsByUsername(anyString())).thenReturn(false);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainerServiceImpl.createTrainer(request);
        });
    }

    @Test
    public void createTrainer_shouldThrowExceptionWhenLastNameIsEmpty() {
        // Arrange
        CreateTrainerRequest request = new CreateTrainerRequest();
        request.setFirstName("John");
        request.setLastName("");
        request.setSpecialization("Yoga");

        when(trainerDao.existsByUsername(anyString())).thenReturn(false);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainerServiceImpl.createTrainer(request);
        });
    }

    @Test
    public void activateDeactivateTrainer_shouldActivate() {
        // Arrange
        String username = "john.smith";
        Trainer trainer = new Trainer();
        trainer.setFirstName("John");
        trainer.setLastName("Smith");
        trainer.setUsername("john.smith");
        trainer.setPassword("password");
        trainer.setActive(false);

        when(trainerDao.findByUsername(username)).thenReturn(Optional.of(trainer));

        // Act
        trainerServiceImpl.activateDeactivateTrainer(username, true);

        // Assert
        assertTrue(trainer.isActive());
        verify(trainerDao).findByUsername(username);
    }

    @Test
    public void activateDeactivateTrainer_shouldDeactivate() {
        // Arrange
        String username = "john.smith";
        Trainer trainer = new Trainer();
        trainer.setFirstName("John");
        trainer.setLastName("Smith");
        trainer.setUsername("john.smith");
        trainer.setPassword("password");
        trainer.setActive(true);

        when(trainerDao.findByUsername(username)).thenReturn(Optional.of(trainer));

        // Act
        trainerServiceImpl.activateDeactivateTrainer(username, false);

        // Assert
        assertFalse(trainer.isActive());
        verify(trainerDao).findByUsername(username);
    }

    @Test
    public void activateDeactivateTrainer_shouldThrowException_whenNotFound() {
        // Arrange
        when(trainerDao.findByUsername("nonexistent")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> {
            trainerServiceImpl.activateDeactivateTrainer("nonexistent", true);
        });
    }

    @Test
    public void getTrainingsByUsernameAndCriteria_shouldCallDaoMethod() {
        // Arrange
        String trainerUsername = "john.smith";
        LocalDate fromDate = LocalDate.of(2026, 1, 1);
        LocalDate toDate = LocalDate.of(2026, 12, 31);
        String traineeName = "trainee";

        List<Training> expectedTrainings = new ArrayList<>();
        when(trainerDao.findTrainingsByUsernameAndCriteria(
                trainerUsername,
                fromDate,
                toDate,
                traineeName))
                .thenReturn(expectedTrainings);

        // Act
        List<TrainerTrainingResponseDto> result = trainerServiceImpl.getTrainingsByUsernameAndCriteria(
                trainerUsername,
                fromDate,
                toDate,
                traineeName);

        // Assert
        assertEquals(expectedTrainings.size(), result.size());
        verify(trainerDao).findTrainingsByUsernameAndCriteria(
                trainerUsername,
                fromDate,
                toDate,
                traineeName);
    }

    @Test
    public void getTrainersNotAssignedOnTraineeByTraineeUsername_shouldCallDaoMethod() {
        // Arrange
        String username = "john.smith";
        List<Trainer> expectedTrainers = new ArrayList<>();
        expectedTrainers.add(new Trainer());

        TrainerSummaryDto trainerSummaryDto = new TrainerSummaryDto();
        trainerSummaryDto.setFirstName("Trainer");
        trainerSummaryDto.setLastName("One");

        when(trainerDao.findTrainersNotAssignedOnTraineeByTraineeUsername(username))
                .thenReturn(expectedTrainers);
        when(trainerMapper.toDto(any(Trainer.class))).thenReturn(trainerSummaryDto);

        // Act
        List<TrainerSummaryDto> result = trainerServiceImpl.getTrainersNotAssignedOnTraineeByTraineeUsername(username);

        // Assert
        assertEquals(expectedTrainers.size(), result.size());
        verify(trainerDao).findTrainersNotAssignedOnTraineeByTraineeUsername(username);
    }

    private void setId(User user, Integer id) {
        try {
            Field field = User.class.getDeclaredField("id");
            field.setAccessible(true);
            field.set(user, id);
        } catch (NoSuchFieldException | IllegalAccessException e) {
            throw new RuntimeException(e);
        }
    }
}