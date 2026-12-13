package com.epam_final_project.service;

import com.epam_final_project.dao.TraineeDao;
import com.epam_final_project.dao.TrainerDao;
import com.epam_final_project.domain.Trainee;
import com.epam_final_project.domain.Trainer;
import com.epam_final_project.domain.Training;
import com.epam_final_project.domain.User;
import com.epam_final_project.dto.trainee.request.CreateTraineeRequest;
import com.epam_final_project.dto.trainee.response.TraineeProfileDto;
import com.epam_final_project.dto.training.response.TraineeTrainingResponseDto;
import com.epam_final_project.dto.trainee.request.UpdateTraineeProfileRequestDto;
import com.epam_final_project.mapper.TraineeMapper;
import com.epam_final_project.mapper.TrainerMapper;
import com.epam_final_project.mapper.TrainingMapper;
import com.epam_final_project.security.AccessTokenRevocationService;
import com.epam_final_project.security.LoginAttemptService;
import com.epam_final_project.service.impl.TraineeServiceImpl;
import com.epam_final_project.util.UsernameConflictChecker;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import jakarta.persistence.EntityNotFoundException;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
public class TraineeServiceImplTest {
    @Mock
    private TraineeDao traineeDao;
    @Mock
    private TrainerDao trainerDao;
    @Mock
    private TraineeMapper traineeMapper;
    @Mock
    private TrainingMapper trainingMapper;
    @Mock
    private TrainerMapper trainerMapper;
    @Mock
    private RefreshTokenService refreshTokenService;
    @Mock
    private AccessTokenRevocationService accessTokenRevocationService;
    @Mock
    private LoginAttemptService loginAttemptService;
    @Mock
    private TrainingService trainingService;
    @Mock
    private jakarta.persistence.EntityManager entityManager;

    private UsernameConflictChecker usernameConflictChecker;

    @InjectMocks
    private TraineeServiceImpl traineeServiceImpl;

    @BeforeEach
    public void setUp() {
        usernameConflictChecker = new UsernameConflictChecker(traineeDao, trainerDao);
        traineeServiceImpl.setUsernameConflictChecker(usernameConflictChecker);
    }

    @Test
    public void createTrainee_shouldCallDaoCreate() {
        // Arrange
        CreateTraineeRequest request = new CreateTraineeRequest("Bob", "Smith", LocalDate.of(2000, 1, 1), "Test Address");

        Trainee trainee = new Trainee();
        trainee.setFirstName("Bob");
        trainee.setLastName("Smith");
        trainee.setDateOfBirth(LocalDate.of(2000, 1, 1));
        trainee.setAddress("Test Address");

        when(traineeMapper.toEntity(request)).thenReturn(trainee);
        when(traineeDao.existsByUsername(anyString())).thenReturn(false);

        // Act
        traineeServiceImpl.createTrainee(request);

        // Assert
        verify(traineeDao).create(any(Trainee.class));
    }

    @Test
    public void createTrainee_shouldGenerateUsernameAndPasswordWhenTheyAreNotProvided() {
        // Arrange
        CreateTraineeRequest request = new CreateTraineeRequest("John", "Smith", LocalDate.of(2000, 1, 1), "Test Address");

        Trainee trainee = new Trainee();
        trainee.setFirstName("John");
        trainee.setLastName("Smith");
        trainee.setDateOfBirth(LocalDate.of(2000, 1, 1));
        trainee.setAddress("Test Address");

        when(traineeMapper.toEntity(request)).thenReturn(trainee);
        when(traineeDao.existsByUsername(anyString())).thenReturn(false);

        // Act
        traineeServiceImpl.createTrainee(request);

        // Assert
        verify(traineeDao).create(argThat(t ->
            "John.Smith".equals(t.getUsername()) && t.getPassword() != null
        ));
    }

    @Test
    public void updateTrainee_shouldCallDaoUpdate_whenTraineeExists() {
        // Arrange
        UpdateTraineeProfileRequestDto request = new UpdateTraineeProfileRequestDto(
                "John", "Smith", LocalDate.of(2000, 1, 1), "Test Address", true
        );

        Trainee trainee = new Trainee();
        setId(trainee, 1);
        trainee.setFirstName("John");
        trainee.setLastName("Smith");
        trainee.setDateOfBirth(LocalDate.of(2000, 1, 1));
        trainee.setAddress("Test Address");
        trainee.setUsername("john.smith");
        trainee.setTrainers(new ArrayList<>());

        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));

        // Act
        traineeServiceImpl.updateTrainee(request, "john.smith");

        // Assert
        verify(traineeDao).update(any(Trainee.class), any(Integer.class));
    }

    @Test
    public void updateTrainee_shouldThrowException_whenTraineeNotFound() {
        // Arrange
        UpdateTraineeProfileRequestDto request = new UpdateTraineeProfileRequestDto(
                "John", "Smith", null, null, null
        );

        when(traineeDao.findByUsername("nonexistent")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> {
            traineeServiceImpl.updateTrainee(request, "nonexistent");
        });

        verify(traineeDao, never()).update(any(Trainee.class), any(Integer.class));
    }

    @Test
    public void selectTraineeByUsername_shouldReturnDaoResult() {
        // Arrange
        Trainee trainee = getTrainee();

        TraineeProfileDto traineeProfileDto = new TraineeProfileDto(
                "John", "Smith", LocalDate.of(2005, 12, 3), "Rustaveli N12", true, List.of()
        );

        when(traineeDao.findByUsername(trainee.getUsername())).thenReturn(Optional.of(trainee));
        when(traineeMapper.toDto(trainee)).thenReturn(traineeProfileDto);

        // Act
        Optional<TraineeProfileDto> foundTrainee = traineeServiceImpl.selectTraineeByUsername(trainee.getUsername());

        // Assert
        assertFalse(foundTrainee.isEmpty());
        assertEquals("John", foundTrainee.get().firstName());
        assertEquals("Smith", foundTrainee.get().lastName());
    }

    @Test
    public void deleteTraineeByUsername_shouldUnlinkTrainersDeleteTrainingsThenTrainee() {
        // Arrange
        Trainee trainee = getTrainee();
        setId(trainee, 5);
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        trainer.addTrainee(trainee);
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));

        // Act
        traineeServiceImpl.deleteTraineeByUsername("john.smith");

        // Assert
        assertTrue(trainer.getTrainees().isEmpty());
        assertTrue(trainee.getTrainers().isEmpty());
        InOrder inOrder = inOrder(trainingService, traineeDao);
        inOrder.verify(trainingService).deleteAllTrainingsOf(trainee);
        inOrder.verify(traineeDao).delete(5);
    }

    @Test
    public void deleteTraineeByUsername_shouldRevokeAllRefreshAndAccessTokens() {
        // Arrange
        Trainee trainee = getTrainee();
        setId(trainee, 6);
        when(traineeDao.findByUsername("John.Smith")).thenReturn(Optional.of(trainee));

        // Act
        traineeServiceImpl.deleteTraineeByUsername("John.Smith");

        // Assert: deletion first, then both kinds of tokens (inclusive cutoff for access tokens)
        InOrder inOrder = inOrder(traineeDao, refreshTokenService, accessTokenRevocationService);
        inOrder.verify(traineeDao).delete(6);
        inOrder.verify(refreshTokenService).revokeAllForUser("John.Smith");
        inOrder.verify(accessTokenRevocationService).revokeAllIncludingCurrentSecond("John.Smith");
        verify(accessTokenRevocationService, never()).revokeAll(anyString(), any());
        // the next account with this username must not inherit failed-login counters or a lock
        verify(loginAttemptService).deleteAllFor("John.Smith");
    }

    @Test
    public void deleteTraineeByUsername_shouldNotRevokeTokens_whenTraineeNotFound() {
        // Arrange
        when(traineeDao.findByUsername("Ghost.User")).thenReturn(Optional.empty());

        // Act + Assert
        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                () -> traineeServiceImpl.deleteTraineeByUsername("Ghost.User"));
        assertEquals("Trainee not found: Ghost.User", ex.getMessage());
        verifyNoInteractions(refreshTokenService, accessTokenRevocationService, loginAttemptService, trainingService);
        verify(traineeDao, never()).delete(any());
    }

    @Test
    public void updateTraineeTrainers_shouldThrowNotFound_whenATrainerDoesNotExist() {
        // Arrange
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(getTrainee()));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(new Trainer()));
        when(trainerDao.findByUsername("No.Such")).thenReturn(Optional.empty());

        // Act + Assert
        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                () -> traineeServiceImpl.updateTraineeTrainers("john.smith", List.of("trainer.jane", "No.Such")));
        assertEquals("Trainer not found: No.Such", ex.getMessage());
        verify(traineeDao, never()).updateTrainers(any(), any());
    }

    @Test
    public void updateTraineeTrainers_shouldThrowNotFound_whenTraineeDoesNotExist() {
        when(traineeDao.findByUsername("ghost")).thenReturn(Optional.empty());

        EntityNotFoundException ex = assertThrows(EntityNotFoundException.class,
                () -> traineeServiceImpl.updateTraineeTrainers("ghost", List.of("trainer.jane")));
        assertEquals("Trainee not found: ghost", ex.getMessage());
    }

    @Test
    public void updateTraineeTrainers_shouldPassLoadedTrainersToDao() {
        // Arrange
        Trainee trainee = getTrainee();
        Trainer trainer = new Trainer();
        trainer.setUsername("trainer.jane");
        when(traineeDao.findByUsername("john.smith")).thenReturn(Optional.of(trainee));
        when(trainerDao.findByUsername("trainer.jane")).thenReturn(Optional.of(trainer));

        // Act (duplicates are ignored)
        traineeServiceImpl.updateTraineeTrainers("john.smith", List.of("trainer.jane", "trainer.jane"));

        // Assert
        verify(traineeDao).updateTrainers(trainee, List.of(trainer));
    }

    @Test
    public void createTrainee_shouldThrowExceptionWhenFirstNameIsNull() {
        // Arrange
        CreateTraineeRequest request = new CreateTraineeRequest(null, "Smith", LocalDate.of(2000, 1, 1), "Test Address");

        Trainee trainee = new Trainee();
        trainee.setFirstName(null);
        trainee.setLastName("Smith");
        trainee.setDateOfBirth(LocalDate.of(2000, 1, 1));
        trainee.setAddress("Test Address");

        when(traineeMapper.toEntity(request)).thenReturn(trainee);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            traineeServiceImpl.createTrainee(request);
        });
    }

    @Test
    public void createTrainee_shouldThrowExceptionWhenFirstNameIsEmpty() {
        // Arrange
        CreateTraineeRequest request = new CreateTraineeRequest("", "Smith", LocalDate.of(2000, 1, 1), "Test Address");

        Trainee trainee = new Trainee();
        trainee.setFirstName("");
        trainee.setLastName("Smith");
        trainee.setDateOfBirth(LocalDate.of(2000, 1, 1));
        trainee.setAddress("Test Address");

        when(traineeMapper.toEntity(request)).thenReturn(trainee);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            traineeServiceImpl.createTrainee(request);
        });
    }

    @Test
    public void createTrainee_shouldThrowExceptionWhenLastNameIsNull() {
        // Arrange
        CreateTraineeRequest request = new CreateTraineeRequest("John", null, LocalDate.of(2000, 1, 1), "Test Address");

        Trainee trainee = new Trainee();
        trainee.setFirstName("John");
        trainee.setLastName(null);
        trainee.setDateOfBirth(LocalDate.of(2000, 1, 1));
        trainee.setAddress("Test Address");

        when(traineeMapper.toEntity(request)).thenReturn(trainee);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            traineeServiceImpl.createTrainee(request);
        });
    }

    @Test
    public void createTrainee_shouldThrowExceptionWhenLastNameIsEmpty() {
        // Arrange
        CreateTraineeRequest request = new CreateTraineeRequest("John", "", LocalDate.of(2000, 1, 1), "Test Address");

        Trainee trainee = new Trainee();
        trainee.setFirstName("John");
        trainee.setLastName("");
        trainee.setDateOfBirth(LocalDate.of(2000, 1, 1));
        trainee.setAddress("Test Address");

        when(traineeMapper.toEntity(request)).thenReturn(trainee);

        // Act & Assert
        assertThrows(IllegalArgumentException.class, () -> {
            traineeServiceImpl.createTrainee(request);
        });
    }

    @Test
    public void getTrainingsByUsernameAndCriteria_shouldCallDaoMethod() {
        // Arrange
        String username = "john.smith";
        LocalDate fromDate = LocalDate.of(2026, 1, 1);
        LocalDate toDate = LocalDate.of(2026, 12, 31);
        String trainerName = "trainer";
        String trainingTypeName = "strength";

        List<Training> expectedTrainings = new ArrayList<>();
        when(traineeDao.findTrainingsByUsernameAndCriteria(
                username,
                fromDate,
                toDate,
                trainerName,
                trainingTypeName))
                .thenReturn(expectedTrainings);

        // Act
        List<TraineeTrainingResponseDto> result = traineeServiceImpl.getTrainingsByUsernameAndCriteria(
                username,
                fromDate,
                toDate,
                trainerName,
                trainingTypeName);

        // Assert
        assertEquals(expectedTrainings.size(), result.size());
        verify(traineeDao).findTrainingsByUsernameAndCriteria(
                username,
                fromDate,
                toDate,
                trainerName,
                trainingTypeName);
    }

    @Test
    public void activateDeactivateTrainee_shouldActivate() {
        // Arrange
        String username = "john.smith";
        Trainee trainee = getTrainee();
        trainee.setActive(false);

        when(traineeDao.findByUsername(username)).thenReturn(Optional.of(trainee));

        // Act
        traineeServiceImpl.activateDeactivateTrainee(username, true);

        // Assert
        assertTrue(trainee.isActive());
        verify(traineeDao).findByUsername(username);
    }

    @Test
    public void activateDeactivateTrainee_shouldDeactivate() {
        // Arrange
        String username = "john.smith";
        Trainee trainee = getTrainee();
        trainee.setActive(true);

        when(traineeDao.findByUsername(username)).thenReturn(Optional.of(trainee));

        // Act
        traineeServiceImpl.activateDeactivateTrainee(username, false);

        // Assert
        assertFalse(trainee.isActive());
        verify(traineeDao).findByUsername(username);
    }

    @Test
    public void activateDeactivateTrainee_shouldThrowException_whenNotFound() {
        // Arrange
        when(traineeDao.findByUsername("nonexistent")).thenReturn(Optional.empty());

        // Act & Assert
        assertThrows(jakarta.persistence.EntityNotFoundException.class, () -> {
            traineeServiceImpl.activateDeactivateTrainee("nonexistent", true);
        });
    }

    private Trainee getTrainee() {
        Trainee trainee = new Trainee();
        trainee.setFirstName("John");
        trainee.setLastName("Smith");
        trainee.setUsername("john.smith");
        trainee.setPassword("password123");
        trainee.setActive(true);
        trainee.setDateOfBirth(LocalDate.of(2005, 12, 3));
        trainee.setAddress("Rustaveli N12");
        return trainee;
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