package com.epam_final_project.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import com.epam_final_project.dto.training.workload.TrainerWorkloadRequestDto;
import com.epam_final_project.outbox.WorkloadOutbox;
import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.dao.TrainingDao;
import com.epam_final_project.domain.Training;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.dto.training.request.CreateTrainingRequestDto;
import com.epam_final_project.mapper.TrainingMapper;
import com.epam_final_project.service.impl.TrainingServiceImpl;
import com.epam_final_project.validation.TrainingLimits;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.any;

@ExtendWith(MockitoExtension.class)
public class TrainingServiceImplTest {
    @Mock
    private TrainingDao trainingDao;
    @Mock
    private TraineeDao traineeDao;
    @Mock
    private TrainerDao trainerDao;
    @Mock
    private TrainingMapper trainingMapper;
    @Mock
    private WorkloadOutbox workloadOutbox;

    @InjectMocks
    private TrainingServiceImpl trainingServiceImpl;

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    @BeforeEach
    void setUpLimits() {
        Clock clock = Clock.fixed(TODAY.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC);
        trainingServiceImpl.setTrainingLimits(new TrainingLimits(600, 365, clock));
    }

    @Test
    public void createTraining_shouldCallDaoCreate() {
        // Arrange
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "Practicing Strength", LocalDate.of(2026, 11, 5), 1
        );

        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);

        Training training = new Training();
        training.setName("Practicing Strength");
        training.setDate(LocalDate.of(2026, 11, 5));
        training.setDuration(1);

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(training);

        // Act
        trainingServiceImpl.createTraining(request, "john.smith");

        // Assert
        verify(trainingDao).create(any(Training.class));
    }

    @Test
    public void createTraining_shouldThrowExceptionWhenNameIsNull() {
        // Arrange
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", null, LocalDate.of(2026, 11, 5), 1
        );

        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(new Training());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainingServiceImpl.createTraining(request, "john.smith");
        });
    }

    @Test
    public void createTraining_shouldThrowExceptionWhenNameIsEmpty() {
        // Arrange
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "", LocalDate.of(2026, 11, 5), 1
        );

        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(new Training());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainingServiceImpl.createTraining(request, "john.smith");
        });
    }

    @Test
    public void createTraining_shouldThrowExceptionWhenDateIsNull() {
        // Arrange
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "Valid Training", null, 1
        );

        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(new Training());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainingServiceImpl.createTraining(request, "john.smith");
        });
    }

    @Test
    public void createTraining_shouldThrowExceptionWhenDurationIsZero() {
        // Arrange
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "Valid Training", LocalDate.of(2026, 11, 5), 0
        );

        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(new Training());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainingServiceImpl.createTraining(request, "john.smith");
        });
    }

    @Test
    public void createTraining_shouldThrowExceptionWhenDurationIsNegative() {
        // Arrange
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "Valid Training", LocalDate.of(2026, 11, 5), -1
        );

        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(new Training());

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            trainingServiceImpl.createTraining(request, "john.smith");
        });
    }

    @Test
    public void createTraining_shouldThrowException_whenUnauthorized() {
        // Arrange
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "Valid Training", LocalDate.of(2026, 11, 5), 1
        );

        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        // No need to stub trainingMapper.toEntity as the authorization check happens first

        // Act & Assert - authUsername is neither trainee nor trainer
        assertThrows(SecurityException.class, () -> {
            trainingServiceImpl.createTraining(request, "unauthorized.user");
        });
    }

    @Test
    public void createTraining_shouldQueueAddNotificationAfterSavingTraining() {
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "Morning", LocalDate.of(2026, 11, 5), 45);
        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);
        Training training = new Training();
        training.setId(77);
        training.setName("Morning");
        training.setDate(LocalDate.of(2026, 11, 5));
        training.setDuration(45);
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(training);

        trainingServiceImpl.createTraining(request, "john.smith");

        var order = inOrder(trainingDao, workloadOutbox);
        order.verify(trainingDao).create(training);
        order.verify(workloadOutbox).enqueue(training, TrainerWorkloadRequestDto.ActionType.ADD);
    }

    @Test
    public void createTraining_shouldNotQueueNotification_whenValidationFails() {
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "", LocalDate.of(2026, 11, 5), 45);
        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(request)).thenReturn(new Training());

        assertThrows(IllegalArgumentException.class, () -> trainingServiceImpl.createTraining(request, "john.smith"));

        verifyNoInteractions(workloadOutbox);
    }

    @Test
    public void createTraining_shouldReject_whenTrainerIsNotAssignedToTrainee() {
        CreateTrainingRequestDto request = new CreateTrainingRequestDto(
                "john.smith", "trainer.jane", "Morning", LocalDate.of(2026, 11, 5), 45);
        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        Trainee otherTrainee = new Trainee();
        otherTrainee.setUsername("other.trainee");
        trainer.addTrainee(otherTrainee);
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> trainingServiceImpl.createTraining(request, "trainer.jane"));

        assertEquals("Trainer trainer.jane is not assigned to trainee john.smith", ex.getMessage());
        verify(trainingDao, never()).create(any());
        verifyNoInteractions(workloadOutbox, trainingMapper);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 600})
    public void createTraining_shouldAcceptDurationBoundaries(int duration) {
        Training training = stubAssignedPair(LocalDate.of(2026, 11, 5), duration);

        trainingServiceImpl.createTraining(requestFor(LocalDate.of(2026, 11, 5), duration), "john.smith");

        verify(trainingDao).create(training);
    }

    @Test
    public void createTraining_shouldRejectDurationAboveMaximum() {
        stubAssignedPair(LocalDate.of(2026, 11, 5), 601);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                trainingServiceImpl.createTraining(requestFor(LocalDate.of(2026, 11, 5), 601), "john.smith"));

        assertEquals("Training duration must be between 1 and 600 minutes", ex.getMessage());
        verify(trainingDao, never()).create(any());
        verifyNoInteractions(workloadOutbox);
    }

    @ParameterizedTest
    @ValueSource(strings = {"2000-01-01", "2027-06-15"})
    public void createTraining_shouldAcceptDateBoundaries(String date) {
        Training training = stubAssignedPair(LocalDate.parse(date), 30);

        trainingServiceImpl.createTraining(requestFor(LocalDate.parse(date), 30), "john.smith");

        verify(trainingDao).create(training);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1999-12-31", "2027-06-16"})
    public void createTraining_shouldRejectDateOutsideBounds(String date) {
        stubAssignedPair(LocalDate.parse(date), 30);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                trainingServiceImpl.createTraining(requestFor(LocalDate.parse(date), 30), "john.smith"));

        assertEquals("Training date must be between 2000-01-01 and 2027-06-15", ex.getMessage());
        verifyNoInteractions(workloadOutbox);
    }

    @Test
    public void createTraining_shouldRejectNameLongerThanColumn() {
        Training training = stubAssignedPair(LocalDate.of(2026, 11, 5), 30);
        training.setName("x".repeat(256));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                trainingServiceImpl.createTraining(requestFor(LocalDate.of(2026, 11, 5), 30), "john.smith"));

        assertEquals("Training name must be at most 255 characters", ex.getMessage());
    }

    private static CreateTrainingRequestDto requestFor(LocalDate date, int duration) {
        return new CreateTrainingRequestDto("john.smith", "trainer.jane", "Session", date, duration);
    }

    /** Stubs an assigned trainee/trainer pair and the mapping of {@link #requestFor}; returns the mapped training. */
    private Training stubAssignedPair(LocalDate date, int duration) {
        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.setSpecialization(new com.epam_final_project.domain.TrainingType());
        trainer.addTrainee(trainee);
        Training training = new Training();
        training.setName("Session");
        training.setDate(date);
        training.setDuration(duration);
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));
        when(trainingMapper.toEntity(requestFor(date, duration))).thenReturn(training);
        return training;
    }

    @Test
    public void deleteTraining_shouldQueueDeleteNotificationAndDelete() {
        Training training = training(78);
        when(trainingDao.findById(78)).thenReturn(Optional.of(training));

        trainingServiceImpl.deleteTraining(78, "trainer.jane");

        verify(workloadOutbox).enqueue(training, TrainerWorkloadRequestDto.ActionType.DELETE);
        verify(trainingDao).delete(78);
    }

    @Test
    public void deleteTraining_shouldNotQueueNotification_whenCallerIsNotAParticipant() {
        Training training = training(79);
        when(trainingDao.findById(79)).thenReturn(Optional.of(training));

        assertThrows(SecurityException.class, () -> trainingServiceImpl.deleteTraining(79, "someone.else"));

        verifyNoInteractions(workloadOutbox);
        verify(trainingDao, never()).delete(any());
    }

    @Test
    public void deleteAllTrainingsOf_shouldQueueOneDeleteNotificationPerTraining() {
        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        Training first = training(80, trainee);
        Training second = training(81, trainee);
        trainee.setTrainings(new ArrayList<>(List.of(first, second)));

        trainingServiceImpl.deleteAllTrainingsOf(trainee);

        verify(workloadOutbox).enqueue(first, TrainerWorkloadRequestDto.ActionType.DELETE);
        verify(workloadOutbox).enqueue(second, TrainerWorkloadRequestDto.ActionType.DELETE);
        verify(trainingDao).delete(80);
        verify(trainingDao).delete(81);
        assertEquals(0, trainee.getTrainings().size());
    }

    private static Training training(int id) {
        Trainee trainee = new Trainee();
        trainee.setUsername("john.smith");
        return training(id, trainee);
    }

    private static Training training(int id, Trainee trainee) {
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        Training training = new Training();
        training.setId(id);
        training.setTrainee(trainee);
        training.setTrainer(trainer);
        training.setDate(LocalDate.of(2026, 11, 5));
        training.setDuration(30);
        return training;
    }
}
